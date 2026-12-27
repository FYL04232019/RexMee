package com.rexmee.app.core.extensions

import com.rexmee.app.storage.ExtensionPackageStore
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class ExtensionMediaEngineM6101CTest {
    private val rules = """
        {
          "schemaVersion": 1,
          "entries": [
            {"field":"resolution","value":"2160p","aliases":["2160p","4K"]},
            {"field":"source","value":"WEB-DL","aliases":["WEB-DL","WEB DL"]},
            {"field":"videoCodec","value":"H.265","aliases":["H265","x265","H.265"]},
            {"field":"audio","value":"DDP5.1","aliases":["DDP5.1"]},
            {"field":"spatialAudio","value":"Atmos","aliases":["Atmos"]},
            {"field":"edition","value":"DirectorsCut","aliases":["DirectorsCut"]}
          ],
          "naming":{"separator":".","normalizeKnown":true}
        }
    """.trimIndent()

    private fun parse(name: String, spec: String = rules, action: String = ExtensionMediaEngine.PARSE) =
        ExtensionMediaEngine.run(name, spec, "org.rexmee.media", "1.1.0", action)

    @Test fun parsesStructuredLabelsAndKeepsExactSourceSuffix() {
        val filename = "Avatar.2009.2160p.WEB-DL.H265.DDP5.1.Atmos-NTb.mkv"
        val result = parse(filename)
        assertEquals("Avatar", result.title)
        assertEquals(2009, result.year)
        assertEquals(".2160p.WEB-DL.H265.DDP5.1.Atmos-NTb", result.originalSuffix)
        assertEquals("mkv", result.extension)
        assertEquals("2160p", result.fields()["resolution"])
        assertEquals("WEB-DL", result.fields()["source"])
        assertEquals("H.265", result.fields()["videoCodec"])
        assertEquals("DDP5.1", result.fields()["audio"])
        assertEquals("NTb", result.fields()["releaseGroup"])
        assertEquals("filename", result.evidence)
        assertTrue(result.tags.any { it.original == "H265" &&
            filename.substring(it.start, it.endExclusive) == "H265" })
        assertEquals(ExtensionMediaEngine.PARSE, result.capability)
        assertEquals(filename, result.originalName)
    }

    @Test fun parsingPreservesKnownOriginalLabelsAndUnknownSuffixByteForByte() {
        val raw = "The.Matrix.1999.2160p.WEB-DL.H265.UNSEEN.audioXYZ-NTb.mkv"
        val result = parse(raw)
        assertEquals(".2160p.WEB-DL.H265.UNSEEN.audioXYZ-NTb", result.originalSuffix)
        assertTrue(result.unknownTokens.any { it.original == "UNSEEN" })
        assertTrue(result.unknownTokens.any { it.original == "audioXYZ" })
        assertEquals(raw, result.originalName)
        assertTrue(result.tags.any { it.original == "H265" && it.canonical == "H.265" })
        assertThrows(IllegalArgumentException::class.java) { parse(raw, action = "media.naming.suggest") }
    }

    @Test fun unknownYearReturnsSafeOriginalFilenameWithoutFakeIdentity() {
        val original = "Unknown.Movie.2160p.WEB-DL.H265.mkv"
        val result = parse(original)
        assertNull(result.year)
        assertEquals(original, result.originalName)
        assertTrue(result.fields().isEmpty())
        assertEquals("", result.originalSuffix)
    }

    @Test fun noMatchingRuleDoesNotDiscardUnfamiliarTokens() {
        val filename = "Film.2024.WEIRD.XYZ.AV1.AAC2.0.mp4"
        val result = parse(filename)
        assertEquals(".WEIRD.XYZ.AV1.AAC2.0", result.originalSuffix)
        assertTrue(result.unknownTokens.any { it.original == "WEIRD" })
        assertTrue(result.unknownTokens.any { it.original == "AV1" })
        assertEquals(filename, result.originalName)
    }

    @Test fun legacyTokensRulesStillExecuteAndNewRulesChangeResult() {
        val v1 = """{"tokens":{"WEB-DL":"WEB-DL"}}"""
        val v11 = """{"tokens":{"WEB-DL":"WEB-DL","H265":"H.265","2160p":"2160p"}}"""
        val filename = "Avatar.2009.2160p.WEB-DL.H265.mkv"
        val first = parse(filename, v1)
        val second = parse(filename, v11)
        assertNull(first.fields()["videoCodec"])
        assertTrue(second.fields().isEmpty())
        assertEquals(listOf("2160p","WEB-DL","H.265"),second.tags.map { it.canonical })
        assertEquals("H265",second.tags.last().original)
        assertTrue(second.tags.all { it.field == "tag" })
        assertTrue(first.unknownTokens.any { it.original == "H265" })
        assertFalse(second.unknownTokens.any { it.original == "H265" })
    }

    @Test fun rejectsMalformedOrUnboundedRuleDataWithoutEvaluatingScripts() {
        val invalid = """{"schemaVersion":1,"entries":[
          {"field":"videoCodec","value":"H.265","aliases":["a/b"]}]}"""
        try {
            parse("Avatar.2009.H265.mkv", invalid)
            fail("should reject path-like alias")
        } catch (_: IllegalArgumentException) { }
        try {
            parse("foo/bar.mkv")
            fail("should reject path-like filename")
        } catch (_: IllegalArgumentException) { }
        val token = """{"tokens":{"x265":"H.265"}}"""
        assertEquals(FilenameTag("tag","H.265","x265",11,15),
            parse("Movie.2020.x265.mkv", token).tags.single())
    }

    @Test fun signedPluginIsActuallyInvokedAndUpgradeRollbackChangesOutputWithoutApkUpdate() {
        val dir = Files.createTempDirectory("rexmee-m6-101c").toFile()
        try {
            val storage = ExtensionPackageStore(dir)
            fun fixture(version: String): ByteArray {
                val stream = javaClass.getResourceAsStream(
                    "/extensions/MediaIntelligence-" + version + ".rxp")
                requireNotNull(stream) { "missing signed test fixture " + version }
                return stream!!.use { it.readBytes() }
            }
            val id = "org.rexmee.media-intelligence"
            val first = storage.preview(ByteArrayInputStream(fixture("1.0.0")))
            storage.install(first, approvePublisher = true)
            try {
                storage.runMediaCapability(id, ExtensionMediaEngine.PARSE,
                    "Avatar.2009.H265.mkv")
                fail("disabled extensions must not execute")
            } catch (_: IllegalArgumentException) { }
            storage.setEnabled(id, true)
            val v1 = storage.runMediaCapability(id, ExtensionMediaEngine.PARSE,
                "Avatar.2009.H265.mkv")
            assertEquals("1.0.0", v1.pluginVersion)
            assertNull(v1.fields()["videoCodec"])
            try {
                storage.runMediaCapability(id, "media.naming.suggest", "Avatar.2009.mkv")
                fail("v1 must not invoke undeclared capability")
            } catch (_: IllegalArgumentException) { }

            val update = storage.preview(ByteArrayInputStream(fixture("1.1.0")))
            storage.install(update, approvePublisher = false)
            val v11 = storage.runMediaCapability(id, ExtensionMediaEngine.PARSE,
                "Avatar.2009.H265.mkv")
            assertEquals("1.1.0", v11.pluginVersion)
            assertEquals("H.265", v11.fields()["videoCodec"])
            assertThrows(IllegalArgumentException::class.java) {
                storage.runMediaCapability(id, "media.naming.suggest", "Avatar.2009.H265.mkv")
            }

            assertTrue(runCatching { storage.preview(ByteArrayInputStream(fixture("1.0.0"))) }.isFailure)
            assertEquals("1.1.0", storage.find(id)!!.manifest.version)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun realMediaIntelligenceSignedPluginTracksRuleChangesAndUnknownTagsAcrossUpgrade() {
        val dir = Files.createTempDirectory("rexmee-m6-101c-media").toFile()
        try {
            val store = ExtensionPackageStore(dir)
            fun load(version: String): ByteArray =
                requireNotNull(javaClass.getResourceAsStream(
                    "/extensions/MediaIntelligence-" + version + ".rxp")).use { it.readBytes() }
            val id = "org.rexmee.media-intelligence"
            val first = store.preview(ByteArrayInputStream(load("1.0.0")))
            assertEquals(1, first.inspected.manifest.capabilities.size)
            store.install(first, approvePublisher = true)
            store.setEnabled(id, true)
            val name = "Avatar.2009.2160p.WEB-DL.H265.DDP5.1.Atmos.WEIRD-NTb.mkv"
            val firstResult = store.runMediaCapability(id, ExtensionMediaEngine.PARSE, name)
            assertEquals("1.0.0", firstResult.pluginVersion)
            assertNull(firstResult.fields()["videoCodec"])
            assertEquals("WEB-DL", firstResult.fields()["source"])
            assertTrue(firstResult.unknownTokens.any { it.original == "H265" })
            assertEquals(".2160p.WEB-DL.H265.DDP5.1.Atmos.WEIRD-NTb",
                firstResult.originalSuffix)

            val update = store.preview(ByteArrayInputStream(load("1.1.0")))
            assertEquals(setOf("media.naming.suggest"), update.newCapabilities)
            val next = store.install(update, approvePublisher = false)
            assertEquals(listOf(next.packageHash + ".rxp"),
                dir.resolve(next.manifest.id + "/objects").list().orEmpty().filter { it.endsWith(".rxp") })
            assertEquals(2, next.manifest.capabilities.size)
            val parsed = store.runMediaCapability(id, ExtensionMediaEngine.PARSE, name)
            assertEquals("1.1.0", parsed.pluginVersion)
            assertEquals("H.265", parsed.fields()["videoCodec"])
            assertEquals("DDP5.1", parsed.fields()["audio"])
            assertEquals("Atmos", parsed.fields()["spatialAudio"])
            assertEquals("NTb", parsed.fields()["releaseGroup"])
            assertTrue(parsed.unknownTokens.any { it.original == "WEIRD" })

            assertThrows(IllegalArgumentException::class.java) {
                store.runMediaCapability(id, "media.naming.suggest", name)
            }
            assertTrue(parsed.originalSuffix.contains("WEIRD-NTb"))
            assertEquals(name, parsed.originalName)

            assertEquals(next.packageHash, store.find(id)!!.packageHash)
        } finally {
            dir.deleteRecursively()
        }
    }

}
