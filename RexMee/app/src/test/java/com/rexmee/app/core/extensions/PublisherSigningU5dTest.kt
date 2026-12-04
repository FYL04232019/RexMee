package com.rexmee.app.core.extensions

import com.rexmee.app.storage.ExtensionInstallOrigin
import com.rexmee.app.storage.ExtensionPackageStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Exercise the actual publisher tool, then the production Android verifier and store. */
class PublisherSigningU5dTest {
    private lateinit var root: File
    private lateinit var key: KeyPair
    private lateinit var keyFile: File
    private val signer by lazy {
        generateSequence(File(System.getProperty("user.dir")).canonicalFile) { it.parentFile }
            .map { File(it, "RexMee/tools/sign-extension-package.py") }
            .first { it.isFile }
    }
    private val id = "org.rexmee.publisher-test"

    private fun pair(curve: String = "secp256r1"): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec(curve)) }.generateKeyPair()

    private fun keyFile(pair: KeyPair, name: String): File = File(root, name).apply {
        val encoded = Base64.getMimeEncoder(64, byteArrayOf(10)).encodeToString(pair.private.encoded)
        writeText("-----BEGIN PRIVATE KEY-----\n" + encoded + "\n-----END PRIVATE KEY-----\n")
    }

    private fun fingerprint(pair: KeyPair) = ExtensionPackageInspector.sha256(pair.public.encoded)

    @Before fun prepare() {
        root = Files.createTempDirectory("rexmee-publisher-u5d").toFile()
        key = pair()
        keyFile = keyFile(key, "test-key.pem")
    }

    @After fun cleanup() { root.deleteRecursively() }

    @Test fun officialTmdbRecoveryRequiresConsentAndPreservesRollback() {
        val repo = signer.parentFile.parentFile.parentFile
        val candidate = File(repo, "plugins/metadata/TMDB.rxp").readBytes()
        val recovered = ExtensionPackageInspector.inspect(ByteArrayInputStream(candidate))
        assertTrue(recovered.publisherSignatureVerified)
        assertEquals("1.2.0", recovered.manifest.version)
        val tmdbId = "org.rexmee.tmdb"
        for (version in listOf("1.0.0", "1.1.0")) {
            val store = ExtensionPackageStore(File(root, version))
            val previous = requireNotNull(javaClass.getResourceAsStream("/extensions/TMDB-$version.rxp"))
                .use { it.readBytes() }
            val origin = ExtensionInstallOrigin.OFFICIAL_CATALOG
            val priorOrigin = if (version == "1.0.0") ExtensionInstallOrigin.BUNDLED_APK else origin
            val prior = store.install(store.preview(ByteArrayInputStream(previous), priorOrigin),
                approvePublisher = true)
            store.setEnabled(tmdbId, true)
            val proposal = store.preview(ByteArrayInputStream(candidate), origin)
            assertEquals(prior.publisherFingerprint, proposal.publisherChange?.oldFingerprint)
            assertEquals(recovered.publisherFingerprint, proposal.publisherChange?.newFingerprint)
            assertTrue(proposal.newCapabilities.isEmpty())
            assertThrows(IllegalArgumentException::class.java) {
                store.install(proposal, approvePublisher = true, approveSourceChange = true)
            }
            if (priorOrigin != origin) {
                assertEquals(priorOrigin, proposal.sourceChange?.oldOrigin)
                assertThrows(IllegalArgumentException::class.java) {
                    store.install(proposal, approvePublisher = true, approvePublisherChange = true)
                }
            }
            assertEquals(prior.packageHash, store.find(tmdbId)?.packageHash)
            val migrated = store.install(proposal, approvePublisher = true,
                approvePublisherChange = true, approveSourceChange = true)
            assertEquals(recovered.packageSha256, migrated.packageHash)
            assertEquals(version, migrated.rollbackVersion)
            assertTrue(migrated.enabled)
            val restored = store.rollback(tmdbId)
            assertEquals(prior.packageHash, restored.packageHash)
            assertEquals(prior.publisherFingerprint, restored.publisherFingerprint)
            assertEquals(priorOrigin, restored.installOrigin)
            assertTrue(restored.enabled)
        }
    }

    private fun source(
        name: String, version: String = "1.0.0", publisher: String = fingerprint(key),
        extra: String? = null, wasm: Boolean = false, cloudWrite: Boolean = false
    ): File {
        val manifest = JSONObject()
            .put("packageType", "rexmee.extension").put("formatVersion", 1)
            .put("id", id).put("name", "Publisher Test").put("version", version)
            .put("hostApi", JSONObject().put("min", 1).put("max", 1))
            .put("publisherKeyId", publisher)
            .put("runtime", if (wasm) JSONObject().put("type", "wasm").put("modulePath", "modules/main.wasm")
                else JSONObject().put("type", "declarative").put("rulesPath", "rules/main.json"))
            .put("capabilities", JSONArray().put(JSONObject().put("id", if (wasm) "compute.i32.binary" else "media.filename.parse")
                .put("version", 1).put("entry", if (wasm) "add" else "parseFilename")))
            .put("permissions", JSONObject().put("networkDomains", JSONArray())
                .put("mediaBytes", false).put("cloudWrite", cloudWrite))
        return File(root, name).apply {
            ZipOutputStream(outputStream()).use { zip ->
                fun add(path: String, bytes: ByteArray) {
                    zip.putNextEntry(ZipEntry(path)); zip.write(bytes); zip.closeEntry()
                }
                add("manifest.json", manifest.toString().toByteArray(Charsets.UTF_8))
                if (wasm) {
                    val module = "0061736d0100000001070160027f7f017f030201000707010361646400000a09010700200020016a0b"
                        .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                    add("modules/main.wasm", module)
                } else add("rules/main.json", "{\"tag\":\"WEB-DL\"}".toByteArray(Charsets.UTF_8))
                if (extra != null) add(extra, byteArrayOf(1, 2, 3))
            }
        }
    }

    private fun runSign(input: File, output: File, signingKey: File = keyFile,
                        expected: String = fingerprint(key)): Pair<Int, String> {
        val builder = ProcessBuilder("python3", signer.absolutePath, "--input", input.absolutePath,
            "--key", signingKey.absolutePath, "--expected-publisher", expected,
            "--output", output.absolutePath).redirectErrorStream(true)
        builder.environment().remove("REXMEE_PLUGIN_KEY_PASSPHRASE")
        val process = builder.start()
        val report = process.inputStream.bufferedReader().use { it.readText() }
        return process.waitFor() to report
    }

    @Test fun realPublisherPackageInteroperatesWithHostAndSameKeyUpgrade() {
        val firstInput = source("unsigned.zip")
        val first = File(root, "PublisherTest.rxp")
        val result = runSign(firstInput, first)
        assertEquals(result.second, 0, result.first)
        val inspected = first.inputStream().use { ExtensionPackageInspector.inspect(it) }
        assertTrue(inspected.publisherSignatureVerified)
        assertEquals(fingerprint(key), inspected.publisherFingerprint)
        assertEquals(id, inspected.manifest.id)
        assertEquals(inspected.packageSha256, JSONObject(result.second).getString("packageSha256"))
        assertEquals(setOf("manifest.json", "rules/main.json", "checksums.json",
            "signatures/publisher.spki", "signatures/package.ecdsa"), inspected.entryNames)
        assertEquals("{\"tag\":\"WEB-DL\"}", ExtensionPackageInspector.ruleJson(first.readBytes(), inspected))
        val store = ExtensionPackageStore(File(root, "store"))
        val installed = store.install(first.inputStream().use { store.preview(it) }, approvePublisher = true)
        assertFalse(installed.enabled)
        store.setEnabled(id, true)

        val secondDir = File(root, "next").apply { mkdir() }
        val second = File(secondDir, "PublisherTest.rxp")
        val updated = runSign(source("unsigned-next.zip", version = "1.1.0"), second)
        assertEquals(updated.second, 0, updated.first)
        val active = store.install(second.inputStream().use { store.preview(it) }, approvePublisher = false)
        assertEquals("1.1.0", active.manifest.version)
        assertTrue(active.enabled)
        assertEquals("1.0.0", store.rollback(id).manifest.version)
    }

    @Test fun rejectsWrongIdentityWrongCurvePreSignedPayloadAndExistingOutput() {
        val input = source("unsigned.zip")
        val output = File(root, "PublisherTest.rxp")
        fun rejected(result: Pair<Int, String>) {
            assertNotEquals(result.second, 0, result.first)
            assertFalse(output.exists())
        }
        rejected(runSign(input, output, keyFile(pair(), "different.pem")))
        rejected(runSign(input, output, expected = "0".repeat(64)))
        val wrongCurve = pair("secp384r1")
        rejected(runSign(source("wrong-curve.zip", publisher = fingerprint(wrongCurve)), output,
            keyFile(wrongCurve, "wrong-curve.pem"), fingerprint(wrongCurve)))
        rejected(runSign(source("signed-input.zip", extra = "signatures/package.ecdsa"), output))
        rejected(runSign(source("traversal.zip", extra = "../key.pem"), output))
        rejected(runSign(source("extra.zip", extra = "classes.dex"), output))
        rejected(runSign(source("permission.zip", cloudWrite = true), output))
        val result = runSign(input, output)
        assertEquals(result.second, 0, result.first)
        val original = output.readBytes()
        assertNotEquals(0, runSign(input, output).first)
        assertArrayEquals(original, output.readBytes())
    }

    @Test fun wasmPackageVerifiesUsingTheSamePublisherContract() {
        val output = File(root, "WasmPublisherTest.rxp")
        val result = runSign(source("wasm.zip", wasm = true), output)
        assertEquals(result.second, 0, result.first)
        val inspected = output.inputStream().use { ExtensionPackageInspector.inspect(it) }
        assertTrue(inspected.publisherSignatureVerified)
        assertEquals("wasm", inspected.manifest.runtimeType)
        assertTrue(ExtensionPackageInspector.wasmBytes(output.readBytes(), inspected).size > 8)
    }

    @Test fun alteredSignedPayloadIsRejectedByProductionInspector() {
        val output = File(root, "PublisherTest.rxp")
        val result = runSign(source("unsigned.zip"), output)
        assertEquals(result.second, 0, result.first)
        val tampered = File(root, "tampered.zip")
        ZipOutputStream(tampered.outputStream()).use { target ->
            ZipInputStream(output.inputStream()).use { original ->
                while (true) {
                    val entry = original.nextEntry ?: break
                    val bytes = original.readBytes()
                    target.putNextEntry(ZipEntry(entry.name))
                    target.write(if (entry.name == "rules/main.json") "{}".toByteArray() else bytes)
                    target.closeEntry()
                    original.closeEntry()
                }
            }
        }
        try {
            ExtensionPackageInspector.inspect(ByteArrayInputStream(tampered.readBytes()))
            fail("Altered payload was accepted")
        } catch (_: IllegalArgumentException) {
            // Exact signed hash inventory must reject it.
        }
    }

    @Test fun releasePreparationRejectsStaleTamperedAndConflictingInputs() {
        val test = File(signer.parentFile.parentFile, "tests/test-u5f-release-preparation.py")
        val process = ProcessBuilder("python3", "-B", test.absolutePath)
            .redirectErrorStream(true).start()
        val report = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(report, 0, process.waitFor())
    }

    @Test fun stagesOfficialSamePublisherUpdateAgainstReviewedCatalog() {
        val checkout = File(root, "checkout")
        val pluginDir = File(checkout, "plugins/metadata").apply { mkdirs() }
        val published = File(pluginDir, "PublisherTest.rxp")
        val first = runSign(source("first.zip"), published)
        assertEquals(first.second, 0, first.first)
        val original = published.readBytes()
        val inspected = published.inputStream().use { ExtensionPackageInspector.inspect(it) }
        val catalog = File(checkout, "plugins/catalog-v1.json")
        val entry = JSONObject().put("id", id).put("family", "extension")
            .put("category", "metadata").put("path", "plugins/metadata/PublisherTest.rxp")
            .put("name", "Publisher Test").put("version", "1.0.0")
            .put("size", original.size).put("sha256", inspected.packageSha256)
            .put("publisherFingerprint", fingerprint(key))
            .put("hostApi", JSONObject().put("min", 1).put("max", 1))
            .put("capabilities", JSONArray().put(JSONObject().put("id", "media.filename.parse").put("apiVersion", 1)))
            .put("declaredPermissions", JSONObject().put("networkDomains", JSONArray())
                .put("mediaBytes", false).put("cloudWrite", false))
        val catalogBody = JSONObject().put("schemaVersion", 1).put("origin", "FYL04232019/RexMee")
            .put("entries", JSONArray().put(entry))
        catalog.writeText(catalogBody.toString())
        val catalogOriginal = catalog.readBytes()
        val staging = File(root, "staging").apply { mkdir() }
        val output = File(staging, published.name)
        fun runStage(input: File, directory: File = staging, signingKey: File = keyFile,
                     pluginId: String = id): Pair<Int, String> {
            val tool = File(signer.parentFile, "stage-extension-update.py")
            val builder = ProcessBuilder("python3", tool.absolutePath,
                "--catalog", catalog.absolutePath, "--plugin-id", pluginId,
                "--input", input.absolutePath, "--key", signingKey.absolutePath,
                "--output-dir", directory.absolutePath).redirectErrorStream(true)
            builder.environment().remove("REXMEE_PLUGIN_KEY_PASSPHRASE")
            val process = builder.start()
            val report = process.inputStream.bufferedReader().use { it.readText() }
            return process.waitFor() to report
        }
        fun rejected(result: Pair<Int, String>) {
            assertNotEquals(result.second, 0, result.first)
            assertFalse(output.exists())
        }
        val next = source("next.zip", version = "1.1.0")
        rejected(runStage(source("same.zip")))
        rejected(runStage(source("older.zip", version = "0.9.9")))
        rejected(runStage(source("other-publisher.zip", version = "1.1.0", publisher = fingerprint(pair()))))
        rejected(runStage(next, signingKey = keyFile(pair(), "stage-other.pem")))
        rejected(runStage(next, directory = pluginDir))
        rejected(runStage(next, pluginId = "org.rexmee.missing"))
        published.writeBytes(original + byteArrayOf(0))
        rejected(runStage(next))
        published.writeBytes(original)
        entry.put("version", "0.9.9")
        catalog.writeText(catalogBody.toString())
        rejected(runStage(next))
        catalog.writeBytes(catalogOriginal)

        val result = runStage(next)
        assertEquals(result.second, 0, result.first)
        val report = JSONObject(result.second)
        assertEquals("STAGED_NOT_PUBLISHED", report.getString("status"))
        assertEquals("plugins/metadata/PublisherTest.rxp", report.getString("targetPath"))
        assertEquals("1.0.0", report.getString("previousVersion"))
        assertEquals(inspected.packageSha256, report.getString("previousPackageSha256"))
        assertEquals(ExtensionPackageInspector.sha256(catalogOriginal), report.getString("catalogSha256"))
        assertFalse(report.getBoolean("capabilitiesChanged"))
        val staged = output.inputStream().use { ExtensionPackageInspector.inspect(it) }
        assertTrue(staged.publisherSignatureVerified)
        assertEquals("1.1.0", staged.manifest.version)
        assertEquals(inspected.publisherFingerprint, staged.publisherFingerprint)
        assertEquals(staged.packageSha256, report.getString("packageSha256"))
        val store = ExtensionPackageStore(File(root, "staged-store"))
        store.install(published.inputStream().use { store.preview(it) }, approvePublisher = true)
        store.setEnabled(id, true)
        assertTrue(store.install(output.inputStream().use { store.preview(it) }, approvePublisher = false).enabled)
        assertEquals("1.0.0", store.rollback(id).manifest.version)
        val stagedBytes = output.readBytes()
        assertNotEquals(0, runStage(next).first)
        assertArrayEquals(stagedBytes, output.readBytes())
        assertArrayEquals(original, published.readBytes())
        assertArrayEquals(catalogOriginal, catalog.readBytes())

        // Prepare the already signed output for the existing catalog/feed pipeline.
        listOf("RexMee/app/src/main/assets/plugin_catalog/catalog-v1.json",
            "RexMee/app/src/test/resources/plugin_catalog/catalog-v1.json").forEach { path ->
            File(checkout, path).apply { parentFile.mkdirs(); writeBytes(catalogOriginal) }
        }
        File(checkout, "plugins/feed-channel.json").writeText(
            "{\"channel\":\"rexmee-plugin-feed-v1\",\"sequence\":7}")
        File(checkout, "RexMee/tests/fixtures/plugins/PUBLISHED-ORIGINAL-SHA256SUMS.txt").apply {
            parentFile.mkdirs(); writeText("")
        }
        val bundle = File(root, "release.zip")
        val process = ProcessBuilder("python3", "-B",
            File(signer.parentFile, "prepare-extension-release.py").absolutePath,
            "--repo", checkout.absolutePath, "--package", output.absolutePath,
            "--expected-package-sha256", staged.packageSha256,
            "--expected-catalog-sha256", ExtensionPackageInspector.sha256(catalogOriginal),
            "--expected-sequence", "7", "--output", bundle.absolutePath)
            .redirectErrorStream(true).start()
        val preparationReport = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(preparationReport, 0, process.waitFor())
        assertEquals("PREPARED_NOT_PUBLISHED", JSONObject(preparationReport).getString("status"))
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(bundle.inputStream()).use { zip ->
            while (true) {
                val member = zip.nextEntry ?: break
                files[member.name] = zip.readBytes()
            }
        }
        val releasePackage = files.getValue("plugins/metadata/PublisherTest.rxp")
        val releaseCatalog = JSONObject(String(files.getValue("plugins/catalog-v1.json"), Charsets.UTF_8))
        val releasedEntry = releaseCatalog.getJSONArray("entries").getJSONObject(0)
        assertEquals("1.1.0", releasedEntry.getString("version"))
        assertEquals(ExtensionPackageInspector.sha256(releasePackage), releasedEntry.getString("sha256"))
        assertEquals(8, JSONObject(String(files.getValue("plugins/feed-channel.json"), Charsets.UTF_8))
            .getInt("sequence"))
        assertArrayEquals(original, files.getValue(
            "RexMee/tests/fixtures/plugins/PublisherTest/1.0.0/PublisherTest.rxp"))
        val deliveryStore = ExtensionPackageStore(File(root, "delivery-store"))
        deliveryStore.install(deliveryStore.preview(ByteArrayInputStream(original)), approvePublisher = true)
        deliveryStore.setEnabled(id, true)
        val delivered = deliveryStore.install(deliveryStore.preview(ByteArrayInputStream(releasePackage)),
            approvePublisher = false)
        assertEquals("1.1.0", delivered.manifest.version)
        assertTrue(delivered.enabled)
        assertEquals("1.0.0", deliveryStore.rollback(id).manifest.version)
        assertArrayEquals(original, published.readBytes())
        assertArrayEquals(catalogOriginal, catalog.readBytes())
    }

}

