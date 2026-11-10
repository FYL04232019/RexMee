package com.rexmee.app.core.extensions

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExtensionPlatformM6101ATest {
    private val sample = """
        {
          "packageType":"rexmee.extension",
          "formatVersion":1,
          "id":"org.rexmee.media-intelligence",
          "name":"Media Intelligence",
          "version":"1.0.0",
          "hostApi":{"min":1,"max":1},
          "publisherKeyId":"first-party-media-key",
          "runtime":{"type":"declarative","rulesPath":"rules/filename.json"},
          "capabilities":[
            {"id":"media.filename.parse","version":1,"entry":"parseFilename"},
            {"id":"media.naming.suggest","version":1,"entry":"suggestName"}
          ],
          "permissions":{"networkDomains":[],"mediaBytes":false,"cloudWrite":false}
        }
    """.trimIndent()
    private val rules = """{"tokens":{"WEB-DL":"WEB-DL","H265":"H.265"}}"""

    private fun archive(items: List<Pair<String, String>>): ByteArray {
        val target = ByteArrayOutputStream()
        ZipOutputStream(target).use { zip ->
            for ((name, text) in items) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return target.toByteArray()
    }

    private fun packageBytes(json: String = sample): ByteArray =
        archive(listOf("manifest.json" to json, "rules/filename.json" to rules))

    private fun inspect(bytes: ByteArray = packageBytes()) =
        ExtensionPackageInspector.inspect(ByteArrayInputStream(bytes))

    private inline fun <reified E : Throwable> expectFailure(noinline test: () -> Unit) {
        try {
            test()
            fail("expected " + E::class.java.simpleName)
        } catch (e: Throwable) {
            if (e !is E) throw e
        }
    }

    @Test fun loadsIndependentTwoCapabilityPackageWithoutExecutingIt() {
        val result = inspect()
        assertEquals("org.rexmee.media-intelligence", result.manifest.id)
        assertEquals(2, result.manifest.capabilities.size)
        assertFalse(result.publisherSignatureVerified)
        assertEquals(setOf("manifest.json", "rules/filename.json"), result.entryNames)
        assertTrue(result.packageSha256.matches(Regex("[a-f0-9]{64}")))
    }

    @Test fun handlesSingleCapabilityProvider() {
        val oneObject = org.json.JSONObject(sample)
        val first = oneObject.getJSONArray("capabilities").getJSONObject(0)
        oneObject.put("capabilities", org.json.JSONArray().put(first))
        val one = oneObject.toString()
        val parsed = inspect(packageBytes(one)).manifest
        assertEquals(listOf("media.filename.parse"), parsed.capabilities.map { it.id })
        val index = ExtensionCapabilityIndex(listOf(parsed))
        assertEquals("org.rexmee.media-intelligence",
            index.resolve("media.filename.parse", 1)?.pluginId)
        assertNull(index.resolve("media.naming.suggest", 1))
    }

    @Test fun multipleProvidersCoexistButAmbiguityHasNoImplicitWinner() {
        val a = inspect().manifest
        val b = inspect(packageBytes(sample.replace(
            "org.rexmee.media-intelligence", "org.rexmee.alternative-media"))).manifest
        val index = ExtensionCapabilityIndex(listOf(a, b))
        assertEquals(2, index.providersFor("media.filename.parse", 1).size)
        assertNull(index.resolve("media.filename.parse", 1))
        assertEquals(b.id, index.resolve("media.filename.parse", 1, b.id)?.pluginId)
        assertNull(index.resolve("media.filename.parse", 2, b.id))
        expectFailure<IllegalArgumentException> {
            ExtensionCapabilityIndex(listOf(a, a))
        }
    }

    @Test fun rejectsOldSiteManifestWithoutChangingItsLegacyPath() {
        val old = """{"schemaVersion":6,"id":"legacy","name":"Legacy","version":"1.0.0"}"""
        expectFailure<IllegalArgumentException> { inspect(packageBytes(old)) }
    }

    @Test fun rejectsUnsupportedRuntimeAndHostVersion() {
        val wasm = sample.replace(""""type":"declarative","rulesPath":"rules/filename.json"""",
            """"type":"wasm","modulePath":"module/extension.wasm"""")
        expectFailure<IllegalArgumentException> { inspect(packageBytes(wasm)) }
        val future = sample.replace(""""min":1,"max":1""", """"min":2,"max":3""")
        expectFailure<IllegalArgumentException> { inspect(packageBytes(future)) }
    }

    @Test fun rejectsUnknownFieldsAndDuplicatedCapabilities() {
        val unknown = sample.replace(""""formatVersion":1""",
            """"formatVersion":1,"secretOption":"x"""")
        expectFailure<IllegalArgumentException> { inspect(packageBytes(unknown)) }
        val duplicate = sample.replace("media.naming.suggest", "media.filename.parse")
        expectFailure<IllegalArgumentException> { inspect(packageBytes(duplicate)) }
    }

    @Test fun rejectsPrivilegeEscalationInReadOnlyFirstPhase() {
        expectFailure<IllegalArgumentException> {
            inspect(packageBytes(sample.replace(""""cloudWrite":false""", """"cloudWrite":true""")))
        }
        expectFailure<IllegalArgumentException> {
            inspect(packageBytes(sample.replace(""""mediaBytes":false""", """"mediaBytes":true""")))
        }
        expectFailure<IllegalArgumentException> {
            inspect(packageBytes(sample.replace(""""networkDomains":[]""",
                """"networkDomains":["example.org"]""")))
        }
    }

    @Test fun rejectsZipSlipDuplicateEntriesAndMissingRules() {
        expectFailure<IllegalArgumentException> {
            inspect(archive(listOf("manifest.json" to sample,
                "../rules/filename.json" to rules)))
        }
        expectFailure<IllegalArgumentException> {
            inspect(archive(listOf("manifest.json" to sample,
                "Manifest.json" to sample, "rules/filename.json" to rules)))
        }
        expectFailure<IllegalArgumentException> {
            inspect(archive(listOf("manifest.json" to sample)))
        }
        expectFailure<IllegalArgumentException> {
            inspect(archive(listOf("manifest.json" to sample,
                "rules/filename.json" to rules, "module/code.dex" to "bad")))
        }
    }

    @Test fun verifiesOptionalChecksumsAndDoesNotTreatThemAsPublisherSignature() {
        val sha = MessageDigest.getInstance("SHA-256")
        fun digest(text: String): String =
            sha.digest(text.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
        val checksums = """{"manifest.json":"__MANIFEST__","rules/filename.json":"__RULES__"}"""
            .replace("__MANIFEST__", digest(sample))
            .replace("__RULES__", digest(rules))
        val valid = archive(listOf("manifest.json" to sample,
            "rules/filename.json" to rules, "checksums.json" to checksums))
        assertFalse(inspect(valid).publisherSignatureVerified)
        val bad = checksums.replace(digest(rules), "0".repeat(64))
        expectFailure<IllegalArgumentException> {
            inspect(archive(listOf("manifest.json" to sample,
                "rules/filename.json" to rules, "checksums.json" to bad)))
        }
    }

    @Test fun rejectsOversizedArchiveAndMalformedManifest() {
        expectFailure<IllegalArgumentException> {
            inspect(ByteArray(1024 * 1024 + 1) { 0 })
        }
        expectFailure<Exception> { inspect(packageBytes("{broken")) }
    }

    @Test fun inspectsActualSingleAndMultiCapabilityRxpFixtures() {
        val names = listOf("single-capability", "multi-capability")
        val counts = listOf(1, 2)
        names.forEachIndexed { index, name ->
            val input = javaClass.getResourceAsStream("/extensions/" + name + ".rxp")
            assertNotNull("missing test fixture: " + name, input)
            val packageResult = input!!.use { ExtensionPackageInspector.inspect(it) }
            assertEquals(counts[index], packageResult.manifest.capabilities.size)
            assertEquals(setOf("manifest.json", "rules/filename.json", "checksums.json"),
                packageResult.entryNames)
            assertFalse(packageResult.publisherSignatureVerified)
        }
    }
}
