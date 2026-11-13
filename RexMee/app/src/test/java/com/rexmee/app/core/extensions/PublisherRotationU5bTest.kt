package com.rexmee.app.core.extensions

import com.rexmee.app.storage.ExtensionPackageStore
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
class PublisherRotationU5bTest {
    private lateinit var root: File
    private lateinit var previous: KeyPair
    private lateinit var next: KeyPair
    private lateinit var unrelated: KeyPair
    private val pluginId = "org.rexmee.rotation-test"

    private fun pair(): KeyPair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    @Before fun setup() {
        root = Files.createTempDirectory("rexmee-rotation-u5b").toFile()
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
        claimedId: String = pluginId,
        claimedVersion: String = version,
        claimedNextFingerprint: String = sha(publisher.public.encoded)
    ): ByteArray {
        val manifest = JSONObject()
            .put("packageType", "rexmee.extension")
            .put("formatVersion", 1)
            .put("id", pluginId)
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

    @Test fun legitimateOldKeySignatureRequiresConsentThenPreservesRollbackAndUpgrade() {
        val store = ExtensionPackageStore(root)
        val old = store.preview(ByteArrayInputStream(pack()))
        store.install(old, approvePublisher = true)
        store.setEnabled(pluginId, true)
        val priorFingerprint = sha(previous.public.encoded)
        val newFingerprint = sha(next.public.encoded)
        val rotatedBytes = pack(next, "1.1.0", previous)
        val inspected = ExtensionPackageInspector.inspect(ByteArrayInputStream(rotatedBytes))
        assertTrue(inspected.publisherSignatureVerified)
        assertEquals(priorFingerprint, inspected.publisherRotation?.previousPublisherFingerprint)
        assertEquals(newFingerprint, inspected.publisherRotation?.nextPublisherFingerprint)

        val preview = store.preview(ByteArrayInputStream(rotatedBytes))
        assertEquals(priorFingerprint, preview.publisherChange?.oldFingerprint)
        assertEquals(newFingerprint, preview.publisherChange?.newFingerprint)
        fails<IllegalArgumentException> {
            store.install(preview, approvePublisher = true, approvePublisherChange = false)
        }
        assertEquals(priorFingerprint, store.find(pluginId)?.publisherFingerprint)
        val upgraded = store.install(preview, approvePublisher = true,
            approvePublisherChange = true)
        assertEquals("1.1.0", upgraded.manifest.version)
        assertEquals(newFingerprint, upgraded.publisherFingerprint)
        assertTrue(upgraded.enabled)
        assertEquals("1.0.0", upgraded.rollbackVersion)

        val restarted = ExtensionPackageStore(root)
        assertEquals(newFingerprint, restarted.find(pluginId)?.publisherFingerprint)
        val rollback = restarted.rollback(pluginId)
        assertEquals(priorFingerprint, rollback.publisherFingerprint)
        assertEquals("1.0.0", rollback.manifest.version)
        assertTrue(rollback.enabled)
        assertEquals(newFingerprint, restarted.rollback(pluginId).publisherFingerprint)

        val sameKeyUpdate = restarted.preview(ByteArrayInputStream(pack(next, "1.2.0")))
        assertNull(sameKeyUpdate.publisherChange)
        assertEquals("1.2.0",
            restarted.install(sameKeyUpdate, approvePublisher = false).manifest.version)
    }

    @Test fun unrelatedPriorSigningKeyDoesNotHaveInstalledPublisherAuthority() {
        val store = ExtensionPackageStore(root)
        store.install(store.preview(ByteArrayInputStream(pack())), approvePublisher = true)
        // Cryptographically valid statement from an unrelated signer is still
        // NOT a proof from the already installed publisher.
        val forgedAuthority = pack(next, "1.1.0", unrelated)
        assertTrue(ExtensionPackageInspector.inspect(
            ByteArrayInputStream(forgedAuthority)).publisherRotation != null)
        fails<IllegalArgumentException> {
            store.preview(ByteArrayInputStream(forgedAuthority))
        }
        assertEquals("1.0.0", store.find(pluginId)?.manifest?.version)
    }

    @Test fun malformedSignatureClaimsAndIncompleteProofsFailClosed() {
        val good = pack(next, "1.1.0", previous)
        assertNotNull(ExtensionPackageInspector.inspect(
            ByteArrayInputStream(good)).publisherRotation)
        fails<IllegalArgumentException> {
            ExtensionPackageInspector.inspect(ByteArrayInputStream(
                pack(next, "1.1.0", previous, signingOldProofWith = unrelated)))
        }
        fails<IllegalArgumentException> {
            ExtensionPackageInspector.inspect(ByteArrayInputStream(
                pack(next, "1.1.0", previous, claimedId = "org.rexmee.impostor")))
        }
        fails<IllegalArgumentException> {
            ExtensionPackageInspector.inspect(ByteArrayInputStream(
                pack(next, "1.1.0", previous, claimedVersion = "1.2.0")))
        }
        fails<IllegalArgumentException> {
            ExtensionPackageInspector.inspect(ByteArrayInputStream(
                pack(next, "1.1.0", previous,
                    claimedNextFingerprint = sha(unrelated.public.encoded))))
        }
        // Removing one proof file breaks checksums and the all-or-none contract.
        val missing = zip(unpack(good).filter { it.first != PublisherRotationProof.SIGNATURE_PATH })
        fails<IllegalArgumentException> {
            ExtensionPackageInspector.inspect(ByteArrayInputStream(missing))
        }
        // A new signer cannot silently change the old-signed statement bytes.
        val changed = zip(unpack(good).map { (name, bytes) ->
            if (name == PublisherRotationProof.STATEMENT_PATH)
                name to (bytes + byteArrayOf(32)) else name to bytes
        })
        fails<IllegalArgumentException> {
            ExtensionPackageInspector.inspect(ByteArrayInputStream(changed))
        }
    }

    @Test fun crossSignatureDoesNotAuthorizeSameVersionReplacementOrSkipFirstInstall() {
        val newBytes = pack(next, "1.0.0", previous)
        val noOldInstalled = ExtensionPackageStore(File(root, "fresh"))
        val first = noOldInstalled.preview(ByteArrayInputStream(newBytes))
        assertNull(first.publisherChange)
        fails<IllegalArgumentException> {
            noOldInstalled.install(first, approvePublisher = false)
        }
        val installed = ExtensionPackageStore(File(root, "existing"))
        installed.install(installed.preview(ByteArrayInputStream(pack())),
            approvePublisher = true)
        fails<IllegalArgumentException> {
            installed.preview(ByteArrayInputStream(newBytes))
        }
        assertEquals(sha(previous.public.encoded),
            installed.find(pluginId)?.publisherFingerprint)
    }
}
