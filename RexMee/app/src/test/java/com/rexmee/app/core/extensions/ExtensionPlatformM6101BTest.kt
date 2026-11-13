package com.rexmee.app.core.extensions

import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.storage.ExtensionPublisherChange
import com.rexmee.app.storage.TrustedPublisherRecoveryAnchor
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
import java.util.zip.ZipOutputStream

class ExtensionPlatformM6101BTest {
    private lateinit var folder: File
    private lateinit var publisher: KeyPair
    private val pluginId = "org.rexmee.media-intelligence"

    @Before fun setup() {
        folder = Files.createTempDirectory("rexmee-extension-b").toFile()
        val keygen = KeyPairGenerator.getInstance("EC")
        keygen.initialize(ECGenParameterSpec("secp256r1"))
        publisher = keygen.generateKeyPair()
    }

    @After fun cleanup() {
        folder.deleteRecursively()
    }

    private fun pack(
        key: KeyPair = publisher,
        version: String = "1.0.0",
        id: String = pluginId,
        twoCapabilities: Boolean = true,
        rule: String = """{"tag":"WEB-DL"}"""
    ): ByteArray {
        val keyHash = ExtensionPackageInspector.sha256(key.public.encoded)
        val caps = JSONArray().put(JSONObject().put("id", "media.filename.parse")
            .put("version", 1).put("entry", "parseFilename"))
        if (twoCapabilities) caps.put(JSONObject().put("id", "media.naming.suggest")
            .put("version", 1).put("entry", "suggestName"))
        val manifest = JSONObject()
            .put("packageType", "rexmee.extension")
            .put("formatVersion", 1)
            .put("id", id)
            .put("name", "Media Intelligence")
            .put("version", version)
            .put("hostApi", JSONObject().put("min", 1).put("max", 1))
            .put("publisherKeyId", keyHash)
            .put("runtime", JSONObject().put("type", "declarative")
                .put("rulesPath", "rules/filename.json"))
            .put("capabilities", caps)
            .put("permissions", JSONObject().put("networkDomains", JSONArray())
                .put("mediaBytes", false).put("cloudWrite", false))
            .toString().toByteArray(Charsets.UTF_8)
        val rules = rule.toByteArray(Charsets.UTF_8)
        val checksumBytes = JSONObject()
            .put("manifest.json", ExtensionPackageInspector.sha256(manifest))
            .put("rules/filename.json", ExtensionPackageInspector.sha256(rules))
            .toString().toByteArray(Charsets.UTF_8)
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(key.private)
        signer.update(checksumBytes)
        return zip(listOf(
            "manifest.json" to manifest,
            "rules/filename.json" to rules,
            "checksums.json" to checksumBytes,
            "signatures/publisher.spki" to key.public.encoded,
            "signatures/package.ecdsa" to signer.sign()
        ))
    }

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun store() = ExtensionPackageStore(folder)
    private fun preview(store: ExtensionPackageStore, bytes: ByteArray) =
        store.preview(ByteArrayInputStream(bytes))

    private inline fun <reified E : Throwable> failWith(noinline task: () -> Unit) {
        try {
            task()
            fail("Expected " + E::class.java.simpleName)
        } catch (e: Throwable) {
            if (e !is E) throw e
        }
    }

    @Test fun verifiesRealP256SignatureAndPublisherFingerprint() {
        val result = ExtensionPackageInspector.inspect(ByteArrayInputStream(pack()))
        assertTrue(result.publisherSignatureVerified)
        assertEquals(ExtensionPackageInspector.sha256(publisher.public.encoded),
            result.publisherFingerprint)
        assertEquals(pluginId, result.manifest.id)
        assertEquals(2, result.manifest.capabilities.size)
    }

    @Test fun installsDisablesByDefaultEnablesUpgradesRollsBackAndRemoves() {
        val storage = store()
        val first = preview(storage, pack(version = "1.0.0", twoCapabilities = false))
        failWith<IllegalArgumentException> { storage.install(first, approvePublisher = false) }
        assertTrue(storage.all().isEmpty())
        val v1 = storage.install(first, approvePublisher = true)
        assertEquals("1.0.0", v1.manifest.version)
        assertFalse(v1.enabled)
        assertNull(v1.rollbackVersion)
        assertEquals(1, v1.manifest.capabilities.size)

        storage.setEnabled(pluginId, true)
        assertTrue(storage.find(pluginId)!!.enabled)
        assertEquals(1, storage.capabilityIndex().providersFor("media.filename.parse", 1).size)

        val upgraded = preview(storage, pack(version = "1.1.0"))
        assertEquals(setOf("media.naming.suggest"), upgraded.newCapabilities)
        val v11 = storage.install(upgraded, approvePublisher = false)
        assertTrue(v11.enabled)
        assertEquals("1.1.0", v11.manifest.version)
        assertEquals("1.0.0", v11.rollbackVersion)
        assertEquals(2, v11.manifest.capabilities.size)
        assertEquals(1, storage.capabilityIndex().providersFor("media.naming.suggest", 1).size)

        val restored = store() // process/restart reloads active state from disk
        assertEquals("1.1.0", restored.find(pluginId)?.manifest?.version)
        val rolledBack = restored.rollback(pluginId)
        assertEquals("1.0.0", rolledBack.manifest.version)
        assertEquals("1.1.0", rolledBack.rollbackVersion)
        assertTrue(rolledBack.enabled)
        restored.setEnabled(pluginId, false)
        assertTrue(restored.capabilityIndex().providersFor("media.filename.parse", 1).isEmpty())
        restored.uninstall(pluginId)
        assertNull(store().find(pluginId))
    }

    @Test fun rejectsUnsignedInvalidAndTamperedSignatures() {
        val storage = store()
        val oldUnsigned = javaClass.getResourceAsStream("/extensions/multi-capability.rxp")!!
        failWith<IllegalArgumentException> { oldUnsigned.use { storage.preview(it) } }

        val good = pack()
        val tampered = good.clone()
        // ZIP bytes changed; a trusted signer must not be silently impersonated.
        val source = java.util.zip.ZipInputStream(ByteArrayInputStream(good))
        val extracted = mutableListOf<Pair<String, ByteArray>>()
        source.use { zip ->
            while (true) {
                val next = zip.nextEntry ?: break
                extracted += next.name to zip.readBytes()
                zip.closeEntry()
            }
        }
        val altered = zip(extracted.map { (name, bytes) ->
            if (name == "rules/filename.json") name to """{"tag":"untrusted"}""".toByteArray()
            else name to bytes
        })
        failWith<IllegalArgumentException> { preview(storage, altered) }
        assertEquals(good.size, tampered.size)
    }

    @Test fun updatesRequireSameSigningKeyAndVersionMonotonicity() {
        val storage = store()
        storage.install(preview(storage, pack()), approvePublisher = true)
        val newKey = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        failWith<IllegalArgumentException> {
            preview(storage, pack(key = newKey, version = "1.1.0"))
        }
        failWith<IllegalArgumentException> { preview(storage, pack(version = "0.9.0")) }
        // Fresh P-256 signatures can vary even when the data is unchanged:
        // same-version re-signed archives are not quietly substituted.
        failWith<IllegalArgumentException> { preview(storage, pack(version = "1.0.0")) }
        assertEquals("1.0.0", storage.find(pluginId)!!.manifest.version)
    }

    @Test fun officialPublisherRecoveryNeedsExactPinnedBytesAndSeparateApproval() {
        val keygen = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }
        val newPublisher = keygen.generateKeyPair()
        val firstBytes = pack(version = "1.0.0")
        val nextBytes = pack(key = newPublisher, version = "1.1.0")
        val nextHash = ExtensionPackageInspector.sha256(nextBytes)
        val incomingFingerprint = ExtensionPackageInspector.sha256(newPublisher.public.encoded)
        val approvedAnchor = TrustedPublisherRecoveryAnchor(
            pluginId, "1.1.0", incomingFingerprint, nextHash
        )
        val inspectedNext = ExtensionPackageInspector.inspect(ByteArrayInputStream(nextBytes))
        assertTrue(approvedAnchor.matches(inspectedNext))
        assertFalse(approvedAnchor.copy(id = "org.rexmee.other-plugin").matches(inspectedNext))
        assertFalse(approvedAnchor.copy(version = "1.2.0").matches(inspectedNext))
        assertFalse(approvedAnchor.copy(publisherFingerprint = "0".repeat(64)).matches(inspectedNext))
        assertFalse(approvedAnchor.copy(packageSha256 = "0".repeat(64)).matches(inspectedNext))
        val storage = ExtensionPackageStore(folder, setOf(approvedAnchor))
        storage.install(preview(storage, firstBytes), approvePublisher = true)
        storage.setEnabled(pluginId, true)
        val originalFingerprint = requireNotNull(storage.find(pluginId)).publisherFingerprint
        // A wrong, otherwise well-formed recovery record cannot authorize a signer rebind.
        val badAnchorStore = ExtensionPackageStore(File(folder, "wrong-anchor"),
            setOf(approvedAnchor.copy(publisherFingerprint = "0".repeat(64))))
        badAnchorStore.install(preview(badAnchorStore, firstBytes), approvePublisher = true)
        failWith<IllegalArgumentException> { preview(badAnchorStore, nextBytes) }

        val unpinned = pack(key = newPublisher, version = "1.2.0")
        failWith<IllegalArgumentException> { preview(storage, unpinned) }
        val sameVersion = pack(key = newPublisher, version = "1.0.0")
        val sameVersionFolder = File(folder, "same-version-recovery")
        val sameVersionAnchor = TrustedPublisherRecoveryAnchor(
            pluginId, "1.0.0", incomingFingerprint,
            ExtensionPackageInspector.sha256(sameVersion)
        )
        val pinnedSameVersion = ExtensionPackageStore(sameVersionFolder,
            setOf(sameVersionAnchor))
        pinnedSameVersion.install(preview(pinnedSameVersion, firstBytes), approvePublisher = true)
        pinnedSameVersion.setEnabled(pluginId, true)
        val sameProposal = preview(pinnedSameVersion, sameVersion)
        assertEquals("1.0.0", sameProposal.previousVersion)
        assertEquals(ExtensionPublisherChange(originalFingerprint, incomingFingerprint),
            sameProposal.publisherChange)
        failWith<IllegalArgumentException> {
            pinnedSameVersion.install(sameProposal, approvePublisher = true)
        }
        assertEquals(originalFingerprint, pinnedSameVersion.find(pluginId)?.publisherFingerprint)
        val migratedSameVersion = pinnedSameVersion.install(sameProposal, approvePublisher = true,
            approvePublisherChange = true)
        assertEquals("1.0.0", migratedSameVersion.manifest.version)
        assertEquals("1.0.0", migratedSameVersion.rollbackVersion)
        assertEquals(incomingFingerprint, migratedSameVersion.publisherFingerprint)
        assertTrue(migratedSameVersion.enabled)
        val sameVersionRestart = ExtensionPackageStore(sameVersionFolder,
            setOf(sameVersionAnchor))
        assertEquals(originalFingerprint, sameVersionRestart.rollback(pluginId).publisherFingerprint)
        assertEquals("1.0.0", sameVersionRestart.find(pluginId)?.rollbackVersion)
        assertEquals(incomingFingerprint, sameVersionRestart.rollback(pluginId).publisherFingerprint)
        assertEquals("1.0.0", sameVersionRestart.find(pluginId)?.rollbackVersion)
        // Exact replay is idempotent, not a replacement; another signature over
        // the same-version manifest, even by the new publisher, is still denied.
        val identical = preview(sameVersionRestart, sameVersion)
        assertNull(identical.publisherChange)
        assertEquals(migratedSameVersion.packageHash,
            sameVersionRestart.install(identical, approvePublisher = false).packageHash)
        failWith<IllegalArgumentException> {
            preview(sameVersionRestart, pack(key = newPublisher, version = "1.0.0",
                rule = """{"tag":"HDTV"}"""))
        }

        val proposal = preview(storage, nextBytes)
        assertEquals(ExtensionPublisherChange(originalFingerprint, incomingFingerprint),
            proposal.publisherChange)
        failWith<IllegalArgumentException> {
            storage.install(proposal, approvePublisher = true)
        }
        assertEquals("1.0.0", storage.find(pluginId)?.manifest?.version)
        assertEquals(originalFingerprint, storage.find(pluginId)?.publisherFingerprint)

        val upgraded = storage.install(proposal, approvePublisher = true,
            approvePublisherChange = true)
        assertEquals("1.1.0", upgraded.manifest.version)
        assertEquals(incomingFingerprint, upgraded.publisherFingerprint)
        assertEquals("1.0.0", upgraded.rollbackVersion)
        assertTrue(upgraded.enabled)

        val restarted = ExtensionPackageStore(folder, setOf(approvedAnchor))
        val back = restarted.rollback(pluginId)
        assertEquals("1.0.0", back.manifest.version)
        assertEquals(originalFingerprint, back.publisherFingerprint)
        assertEquals("1.1.0", back.rollbackVersion)
        assertTrue(back.enabled)
        val forward = restarted.rollback(pluginId)
        assertEquals("1.1.0", forward.manifest.version)
        assertEquals(incomingFingerprint, forward.publisherFingerprint)
        assertEquals("1.0.0", forward.rollbackVersion)
        assertTrue(forward.enabled)

        // Subsequent normal same-publisher upgrades do not need recovery consent.
        val nextNormal = preview(restarted, pack(key = newPublisher, version = "1.2.0"))
        assertNull(nextNormal.publisherChange)
        val normal = restarted.install(nextNormal, approvePublisher = false)
        assertEquals("1.2.0", normal.manifest.version)
        assertEquals("1.1.0", normal.rollbackVersion)
        assertEquals(incomingFingerprint, normal.publisherFingerprint)
    }

    @Test fun interruptedStagingDoesNotPromoteUncommittedPlugin() {
        val storage = store()
        val first = storage.install(preview(storage, pack()), true)
        val pluginFolder = File(folder, pluginId)
        val pending = File(pluginFolder, "state.pending")
        pending.writeText("""{"active":"invalid"}""")
        // A leftover uncommitted file cannot replace the active state.
        assertEquals(first.packageHash, store().find(pluginId)?.packageHash)
        assertEquals("1.0.0", store().find(pluginId)?.manifest?.version)
    }

    @Test fun retainedVersionsStayScopedToEachPlugin() {
        val storage = store()
        storage.install(preview(storage, pack()), true)
        storage.install(preview(storage, pack(version = "1.1.0")), false)
        storage.install(preview(storage, pack(version = "1.2.0")), false)
        val secondId = "org.rexmee.other-plugin"
        storage.install(preview(storage, pack(id = secondId)), true)
        assertEquals("1.2.0", storage.find(pluginId)?.manifest?.version)
        assertEquals("1.1.0", storage.find(pluginId)?.rollbackVersion)
        assertEquals("1.0.0", storage.find(secondId)?.manifest?.version)
        assertEquals(2, storage.all().size)
        val objects = File(File(folder, pluginId), "objects").listFiles().orEmpty()
            .filter { it.extension == "rxp" }
        assertEquals("only active + previous packages are retained", 2, objects.size)
        storage.uninstall(pluginId)
        assertNotNull(storage.find(secondId))
    }
}
