package com.rexmee.app.core.extensions

import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.storage.ExtensionInstallOrigin
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Actual independent P-256 keypairs, signatures, state transitions and rollback. */
class PublisherTrustU5cTest {
    private lateinit var root: File
    private lateinit var previous: KeyPair
    private lateinit var next: KeyPair
    private lateinit var unrelated: KeyPair
    private val pluginId = "org.rexmee.trust-test"

    private fun pair(): KeyPair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    @Before fun setup() {
        root = Files.createTempDirectory("rexmee-trust-u5c").toFile()
        previous = pair()
        next = pair()
        unrelated = pair()
    }

    @After fun cleanup() { root.deleteRecursively() }

    private fun sha(bytes: ByteArray) = ExtensionPackageInspector.sha256(bytes)

    private fun sign(key: KeyPair, bytes: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run {
            initSign(key.private)
            update(bytes)
            sign()
        }

    private fun zip(files: List<Pair<String, ByteArray>>): ByteArray =
        ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { stream ->
                files.forEach { (path, bytes) ->
                    stream.putNextEntry(ZipEntry(path))
                    stream.write(bytes)
                    stream.closeEntry()
                }
            }
        }.toByteArray()

    private fun unpack(bytes: ByteArray): List<Pair<String, ByteArray>> {
        val parts = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { stream ->
            while (true) {
                val entry = stream.nextEntry ?: break
                parts += entry.name to stream.readBytes()
                stream.closeEntry()
            }
        }
        return parts
    }

    /**
     * In production the previous publisher must provide the old private-key
     * signature. Tests generate ephemeral keys, never export them to plugins/.
     */
    private fun pack(
        publisher: KeyPair = previous,
        version: String = "1.0.0",
        rotationFrom: KeyPair? = null,
        signingOldProofWith: KeyPair? = null,
        packageId: String = pluginId,
        claimedId: String = packageId,
        claimedVersion: String = version,
        claimedNextFingerprint: String = sha(publisher.public.encoded)
    ): ByteArray {
        val manifest = JSONObject()
            .put("packageType", "rexmee.extension")
            .put("formatVersion", 1)
            .put("id", packageId)
            .put("name", "Rotation Test")
            .put("version", version)
            .put("hostApi", JSONObject().put("min", 1).put("max", 1))
            .put("publisherKeyId", sha(publisher.public.encoded))
            .put("runtime", JSONObject().put("type", "declarative")
                .put("rulesPath", "rules/main.json"))
            .put("capabilities", JSONArray().put(JSONObject()
                .put("id", "media.filename.parse").put("version", 1)
                .put("entry", "parseFilename")))
            .put("permissions", JSONObject().put("networkDomains", JSONArray())
                .put("mediaBytes", false).put("cloudWrite", false))
            .toString().toByteArray(Charsets.UTF_8)
        val rules = """{"tag":"WEB-DL"}""".toByteArray(Charsets.UTF_8)
        val contents = mutableListOf(
            "manifest.json" to manifest,
            "rules/main.json" to rules
        )
        if (rotationFrom != null) {
            val statement = JSONObject()
                .put("protocol", PublisherRotationProof.PROTOCOL)
                .put("pluginId", claimedId)
                .put("targetVersion", claimedVersion)
                .put("previousPublisherFingerprint", sha(rotationFrom.public.encoded))
                .put("nextPublisherFingerprint", claimedNextFingerprint)
                .put("manifestSha256", sha(manifest))
                .toString().toByteArray(Charsets.UTF_8)
            contents += PublisherRotationProof.STATEMENT_PATH to statement
            contents += PublisherRotationProof.SIGNATURE_PATH to
                sign(signingOldProofWith ?: rotationFrom, statement)
            contents += PublisherRotationProof.PREVIOUS_KEY_PATH to
                rotationFrom.public.encoded
        }
        val checksums = JSONObject()
        contents.forEach { (name, bytes) -> checksums.put(name, sha(bytes)) }
        val checksumBytes = checksums.toString().toByteArray(Charsets.UTF_8)
        contents += "checksums.json" to checksumBytes
        contents += "signatures/publisher.spki" to publisher.public.encoded
        contents += "signatures/package.ecdsa" to sign(publisher, checksumBytes)
        return zip(contents)
    }

    private inline fun <reified E : Throwable> fails(noinline attempt: () -> Unit) {
        try {
            attempt()
            fail("Expected " + E::class.java.simpleName)
        } catch (e: Throwable) {
            if (e !is E) throw e
        }
    }


    @Test fun revokeIsPerPluginPersistsAcrossRestartUpgradeAndNeverReenablesSilently() {
        val store = ExtensionPackageStore(root)
        val initial = store.preview(ByteArrayInputStream(pack()))
        assertEquals(ExtensionInstallOrigin.LOCAL_IMPORT, initial.installOrigin)
        val installed = store.install(initial, approvePublisher = true)
        assertTrue(installed.publisherTrusted)
        assertFalse(installed.enabled)
        store.setEnabled(pluginId, true)
        assertEquals(1, store.capabilityIndex().providersFor("media.filename.parse", 1).size)

        fails<IllegalArgumentException> {
            store.revokePublisherTrust(pluginId, "0".repeat(64), installed.packageHash)
        }
        val revoked = store.revokePublisherTrust(pluginId,
            installed.publisherFingerprint, installed.packageHash)
        assertFalse(revoked.publisherTrusted)
        assertFalse(revoked.enabled)
        assertEquals("1.0.0", revoked.manifest.version)
        assertTrue(store.capabilityIndex().providersFor("media.filename.parse", 1).isEmpty())
        fails<IllegalArgumentException> { store.setEnabled(pluginId, true) }
        fails<IllegalArgumentException> {
            store.runMediaCapability(pluginId, "media.filename.parse", "Movie.2024.mkv")
        }

        val restarted = ExtensionPackageStore(root)
        assertFalse(restarted.find(pluginId)!!.publisherTrusted)
        assertFalse(restarted.find(pluginId)!!.enabled)
        val nextPreview = restarted.preview(ByteArrayInputStream(pack(version = "1.1.0")))
        val next = restarted.install(nextPreview, approvePublisher = false)
        assertFalse(next.publisherTrusted)
        assertFalse(next.enabled)
        assertEquals(listOf(next.packageHash + ".rxp"),
                root.resolve(next.manifest.id + "/objects").list().orEmpty().filter { it.endsWith(".rxp") })
        fails<IllegalArgumentException> {
            restarted.reauthorizePublisher(pluginId, next.publisherFingerprint,
                next.packageHash, approved = false)
        }
        fails<IllegalArgumentException> {
            restarted.reauthorizePublisher(pluginId, next.publisherFingerprint,
                installed.packageHash, approved = true)
        }
        fails<IllegalArgumentException> {
            restarted.reauthorizePublisher(pluginId, "f".repeat(64),
                next.packageHash, approved = true)
        }
        val newlyTrusted = restarted.reauthorizePublisher(pluginId,
            next.publisherFingerprint, next.packageHash, approved = true)
        assertTrue(newlyTrusted.publisherTrusted)
        assertFalse(newlyTrusted.enabled) // Reauthorization never auto-enables.
        restarted.setEnabled(pluginId, true)
        assertTrue(restarted.find(pluginId)!!.enabled)
        assertEquals(next.packageHash, restarted.find(pluginId)!!.packageHash)
        assertTrue(restarted.find(pluginId)!!.publisherTrusted)
    }

    @Test fun officialCatalogAndLocalImportRequireSeparateSourceChangeConsent() {
        val store = ExtensionPackageStore(root)
        val originalBytes = pack()
        val official = store.preview(ByteArrayInputStream(originalBytes),
            ExtensionInstallOrigin.OFFICIAL_CATALOG)
        val saved = store.install(official, approvePublisher = true)
        assertEquals(ExtensionInstallOrigin.OFFICIAL_CATALOG, saved.installOrigin)
        val sameArchiveFromLocal = store.preview(ByteArrayInputStream(originalBytes),
            ExtensionInstallOrigin.LOCAL_IMPORT)
        assertNull(sameArchiveFromLocal.sourceChange) // Reimport is not a provenance rewrite.
        assertEquals(ExtensionInstallOrigin.OFFICIAL_CATALOG,
            store.install(sameArchiveFromLocal, approvePublisher = false).installOrigin)

        val local = store.preview(ByteArrayInputStream(pack(version = "1.1.0")),
            ExtensionInstallOrigin.LOCAL_IMPORT)
        assertEquals(ExtensionInstallOrigin.OFFICIAL_CATALOG,
            local.sourceChange?.oldOrigin)
        assertEquals(ExtensionInstallOrigin.LOCAL_IMPORT,
            local.sourceChange?.newOrigin)
        assertNull(local.publisherChange) // Same signed publisher is not source authority.
        fails<IllegalArgumentException> {
            store.install(local, approvePublisher = true, approveSourceChange = false)
        }
        assertEquals("1.0.0", store.find(pluginId)?.manifest?.version)
        val accepted = store.install(local, approvePublisher = false, approveSourceChange = true)
        assertEquals(ExtensionInstallOrigin.LOCAL_IMPORT, accepted.installOrigin)
        assertEquals(listOf(accepted.packageHash + ".rxp"),
                root.resolve(accepted.manifest.id + "/objects").list().orEmpty().filter { it.endsWith(".rxp") })
        assertEquals(accepted.installOrigin, ExtensionPackageStore(root).find(pluginId)!!.installOrigin)
    }

    @Test fun oldStateFilesRemainReadableButProvenanceIsNotInvented() {
        val store = ExtensionPackageStore(root)
        val installed = store.install(store.preview(ByteArrayInputStream(pack())),
            approvePublisher = true)
        val file = File(root, "$pluginId/state.json")
        val state = JSONObject(file.readText())
        state.remove("origin")
        state.remove("previousOrigin")
        state.remove("publisherTrusted")
        state.remove("trustPin")
        file.writeText(state.toString())
        val legacy = ExtensionPackageStore(root)
        assertEquals(ExtensionInstallOrigin.LEGACY_UNKNOWN,
            legacy.find(pluginId)?.installOrigin)
        assertTrue(legacy.find(pluginId)!!.publisherTrusted)
        val upgrade = legacy.preview(ByteArrayInputStream(pack(version = "1.1.0")))
        assertEquals(ExtensionInstallOrigin.LEGACY_UNKNOWN,
            upgrade.sourceChange?.oldOrigin)
        fails<IllegalArgumentException> {
            legacy.install(upgrade, approvePublisher = false)
        }
        val upgraded = legacy.install(upgrade, approvePublisher = false,
            approveSourceChange = true)
        assertEquals(ExtensionInstallOrigin.LOCAL_IMPORT, upgraded.installOrigin)
        assertEquals(upgraded.installOrigin, ExtensionPackageStore(root).find(pluginId)!!.installOrigin)
        assertEquals(installed.publisherFingerprint, upgraded.publisherFingerprint)
    }

    @Test fun oldStateMigratesWithoutRetainingHistory() {
        val store = ExtensionPackageStore(root)
        val bytes = pack()
        val old = store.install(store.preview(ByteArrayInputStream(bytes)), approvePublisher = true)
        store.install(store.preview(ByteArrayInputStream(pack(version = "1.1.0"))),
            approvePublisher = false)
        val file = File(root, "$pluginId/state.json")
        val backup = File(root, "$pluginId/objects/${old.packageHash}.rxp")
        backup.writeBytes(bytes)
        val state = JSONObject(file.readText()).put("previous", old.packageHash)
        for (field in listOf("origin", "publisherTrusted", "previousOrigin", "trustPin"))
            state.remove(field)
        file.writeText(state.toString())
        val oldStore = ExtensionPackageStore(root)
        assertEquals(ExtensionInstallOrigin.LEGACY_UNKNOWN,
            oldStore.find(pluginId)!!.installOrigin)
        assertEquals(listOf(oldStore.find(pluginId)!!.packageHash + ".rxp"),
                root.resolve(oldStore.find(pluginId)!!.manifest.id + "/objects").list().orEmpty().filter { it.endsWith(".rxp") })
        assertFalse(backup.exists())
        assertTrue(JSONObject(file.readText()).isNull("previous"))
        oldStore.setEnabled(pluginId, true) // Creates new-format JSON safely.
        val restarted = ExtensionPackageStore(root)
        assertEquals(listOf(restarted.find(pluginId)!!.packageHash + ".rxp"),
                root.resolve(restarted.find(pluginId)!!.manifest.id + "/objects").list().orEmpty().filter { it.endsWith(".rxp") })
        val v11 = restarted.find(pluginId)!!
        restarted.revokePublisherTrust(pluginId, v11.publisherFingerprint, v11.packageHash)
        assertFalse(ExtensionPackageStore(root).find(pluginId)!!.publisherTrusted)
    }

    @Test fun revokedTrustSurvivesPublisherRotationAndRollback() {
        val store = ExtensionPackageStore(root)
        val first = store.install(store.preview(ByteArrayInputStream(pack())),
            approvePublisher = true)
        store.setEnabled(pluginId, true)
        store.revokePublisherTrust(pluginId, first.publisherFingerprint, first.packageHash)
        val rotated = store.preview(ByteArrayInputStream(pack(next,
            "1.1.0", rotationFrom = previous)))
        fails<IllegalArgumentException> {
            store.install(rotated, approvePublisher = true,
                approvePublisherChange = false)
        }
        val accepted = store.install(rotated, approvePublisher = true,
            approvePublisherChange = true)
        assertFalse(accepted.publisherTrusted)
        assertFalse(accepted.enabled)
        assertEquals(sha(next.public.encoded), accepted.publisherFingerprint)
        val restarted = ExtensionPackageStore(root)
        val backToNew = restarted.find(pluginId)!!
        assertFalse(backToNew.publisherTrusted)
        val reauthorizedNew = restarted.reauthorizePublisher(pluginId,
            backToNew.publisherFingerprint, backToNew.packageHash, approved = true)
        assertTrue(reauthorizedNew.publisherTrusted)
        assertFalse(reauthorizedNew.enabled)
        assertEquals(accepted.publisherFingerprint, restarted.find(pluginId)!!.publisherFingerprint)
    }

    @Test fun revokingOnePluginDoesNotRevokeOtherPluginWithSameSigner() {
        val store = ExtensionPackageStore(root)
        val a = store.install(store.preview(ByteArrayInputStream(pack())),
            approvePublisher = true)
        val secondId = "org.rexmee.second-test"
        val b = store.install(store.preview(ByteArrayInputStream(
            pack(packageId = secondId))), approvePublisher = true)
        assertEquals(a.publisherFingerprint, b.publisherFingerprint)
        store.setEnabled(pluginId, true)
        store.setEnabled(secondId, true)
        store.revokePublisherTrust(pluginId, a.publisherFingerprint, a.packageHash)
        assertFalse(store.find(pluginId)!!.publisherTrusted)
        assertTrue(store.find(secondId)!!.publisherTrusted)
        assertTrue(store.find(secondId)!!.enabled)
        assertEquals(1, store.capabilityIndex().providersFor("media.filename.parse", 1).size)
    }

    @Test fun invalidPersistedTrustStatusFailsClosed() {
        val store = ExtensionPackageStore(root)
        val installed = store.install(store.preview(ByteArrayInputStream(pack())),
            approvePublisher = true)
        val file = File(root, "$pluginId/state.json")
        val original = file.readText()
        val malformed = JSONObject(original)
        malformed.put("publisherTrusted", false).put("enabled", true)
        file.writeText(malformed.toString())
        fails<IllegalArgumentException> { store.find(pluginId) }
        file.writeText(original)
        assertEquals(installed.publisherFingerprint, store.find(pluginId)?.publisherFingerprint)
        val badOrigin = JSONObject(original).put("origin", "NOT_VERIFIED")
        file.writeText(badOrigin.toString())
        fails<IllegalArgumentException> { store.find(pluginId) }
    }
}
