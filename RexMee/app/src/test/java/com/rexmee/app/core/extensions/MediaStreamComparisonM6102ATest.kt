package com.rexmee.app.core.extensions

import com.rexmee.app.storage.ExtensionPackageStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MediaStreamComparisonM6102ATest {
    private val rules = """
        {
          "schemaVersion":1,
          "entries":[
            {"field":"resolution","value":"2160p","aliases":["2160p","4K"]},
            {"field":"resolution","value":"1080p","aliases":["1080p"]},
            {"field":"videoCodec","value":"H.265","aliases":["H265","x265"]},
            {"field":"videoCodec","value":"H.264","aliases":["H264","x264"]},
            {"field":"audio","value":"E-AC-3","aliases":["DDP5.1","EAC3"]},
            {"field":"audio","value":"AAC","aliases":["AAC2.0","AAC"]},
            {"field":"source","value":"WEB-DL","aliases":["WEB-DL","WEBDL"]}
          ],
          "naming":{"separator":".","normalizeKnown":true},
          "streamMappings":{
            "videoCodec":{"video/avc":"H.264","video/hevc":"H.265"},
            "audio":{"audio/mp4a-latm":"AAC","audio/eac3":"E-AC-3"}
          }
        }
    """.trimIndent()

    private val filename = "Avatar.2009.2160p.WEB-DL.H265.DDP5.1.UNKNOWN-NTb.mkv"

    private fun facts(
        videoMime: String = "video/avc", height: Int = 1080,
        audioMime: String = "audio/mp4a-latm"
    ) = MediaStreamFacts(filename, listOf(
        MediaTrackFacts(0, videoMime, width = 1920, height = height, frameRate = 24),
        MediaTrackFacts(1, audioMime, channels = 2, sampleRate = 48000, language = "en"),
        MediaTrackFacts(2, "application/x-subrip", language = "zh")
    ))

    @Test fun realHeadersContradictFilenameAndUnknownTokensSurviveSuggestion() {
        val report = MediaStreamComparisonEngine.inspect(facts(), rules,
            "org.rexmee.stream-intelligence", "1.0.0", "a".repeat(64))
        assertEquals(listOf("不一致", "不一致", "不一致"),
            report.comparisons.map { it.status })
        assertEquals("video/avc", report.comparisons[1].streamMime)
        assertEquals("H.264", report.comparisons[1].streamValue)
        assertEquals("AAC", report.comparisons[2].streamValue)
        assertEquals("Avatar.2009.1080p.WEB-DL.H.264.AAC.UNKNOWN-NTb.mkv",
            report.suggestedFilename)
        assertEquals(3, report.facts.tracks.size)
        assertEquals("subtitle", report.facts.tracks[2].kind)
        assertEquals(2, report.facts.tracks[1].channels)
    }

    @Test fun matchingEvidenceYieldsNoRenameAndUnmappedCodecIsNotFalselyCalledWrong() {
        val matching = MediaStreamComparisonEngine.inspect(
            facts(videoMime = "video/hevc", height = 2160, audioMime = "audio/eac3"),
            rules, "org.rexmee.stream-intelligence", "1.0.0", "a".repeat(64))
        assertEquals(listOf("一致", "一致", "一致"),
            matching.comparisons.map { it.status })
        assertNull(matching.suggestedFilename)
        val missing = MediaStreamComparisonEngine.inspect(
            facts(videoMime = "video/unknown", height = 2160, audioMime = "audio/eac3"),
            rules, "org.rexmee.stream-intelligence", "1.0.0", "a".repeat(64))
        assertEquals("插件没有该 MIME 映射", missing.comparisons[1].status)
        assertEquals("video/unknown", missing.comparisons[1].streamMime)
        assertNull(missing.suggestedFilename)
    }

    @Test fun signedRulesOwnCodecMappingNotHardCodedIntoTheHost() {
        val otherRules = JSONObject(rules)
        otherRules.getJSONObject("streamMappings").getJSONObject("videoCodec")
            .put("video/avc", "H.265")
        val mapped = MediaStreamComparisonEngine.inspect(
            facts(), otherRules.toString(), "org.rexmee.stream-intelligence",
            "1.1.0", "b".repeat(64))
        assertEquals("一致", mapped.comparisons[1].status)
        assertEquals("video/avc", mapped.comparisons[1].streamMime)
        assertTrue(mapped.suggestedFilename!!.contains("1080p"))
        assertTrue(mapped.suggestedFilename!!.contains("H265"))
    }

    @Test fun signedPackageRequiredBeforeEnabledPluginCanInspectTracks() {
        val folder = Files.createTempDirectory("rexmee-stream-").toFile()
        try {
            val key = KeyPairGenerator.getInstance("EC").apply {
                initialize(ECGenParameterSpec("secp256r1"))
            }.generateKeyPair()
            val keyHash = ExtensionPackageInspector.sha256(key.public.encoded)
            val manifest = JSONObject()
                .put("packageType", "rexmee.extension")
                .put("formatVersion", 1)
                .put("id", "org.rexmee.test.stream-only")
                .put("name", "Stream-only test extension")
                .put("version", "1.0.0")
                .put("publisherKeyId", keyHash)
                .put("hostApi", JSONObject().put("min", 1).put("max", 1))
                .put("runtime", JSONObject().put("type", "declarative")
                    .put("rulesPath", "rules/filename.json"))
                .put("capabilities", JSONArray().put(JSONObject()
                    .put("id", MediaStreamComparisonEngine.INSPECT)
                    .put("version", 1).put("entry", "inspectStream")))
                .put("permissions", JSONObject().put("networkDomains", JSONArray())
                    .put("mediaBytes", false).put("cloudWrite", false))
                .toString().toByteArray()
            val ruleBytes = rules.toByteArray()
            val checksums = JSONObject()
                .put("manifest.json", ExtensionPackageInspector.sha256(manifest))
                .put("rules/filename.json", ExtensionPackageInspector.sha256(ruleBytes))
                .toString().toByteArray()
            val signature = Signature.getInstance("SHA256withECDSA").apply {
                initSign(key.private)
                update(checksums)
            }.sign()
            val bytes = ByteArrayOutputStream().also { sink ->
                ZipOutputStream(sink).use { zip ->
                    val entries = listOf(
                        "manifest.json" to manifest,
                        "rules/filename.json" to ruleBytes,
                        "checksums.json" to checksums,
                        "signatures/publisher.spki" to key.public.encoded,
                        "signatures/package.ecdsa" to signature)
                    entries.forEach { (path, data) ->
                        zip.putNextEntry(ZipEntry(path))
                        zip.write(data)
                        zip.closeEntry()
                    }
                }
            }.toByteArray()
            val store = ExtensionPackageStore(folder)
            val installed = store.install(store.preview(ByteArrayInputStream(bytes)), true)
            assertFalse(installed.enabled)
            try {
                store.runStreamCapability(installed.manifest.id, facts())
                fail("disabled extension should not be invoked")
            } catch (_: IllegalArgumentException) { }
            try {
                store.setEnabled(installed.manifest.id, true)
                fail("retired stream-only package must never enable")
            } catch (_: IllegalArgumentException) { }
            assertFalse(requireNotNull(store.find(installed.manifest.id)).enabled)
            store.setEnabled(installed.manifest.id, false)
            try {
                store.runStreamCapability(installed.manifest.id, facts())
                fail("disabled extension should not be invoked")
            } catch (_: IllegalArgumentException) { }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun invalidMappingsRejectedWithoutInventingTrackResults() {
        val bad = JSONObject(rules)
        bad.getJSONObject("streamMappings").getJSONObject("videoCodec")
            .put("video/avc", "/unsafe")
        try {
            MediaStreamComparisonEngine.inspect(
                facts(), bad.toString(), "org.rexmee.stream-intelligence",
                "1.0.0", "a".repeat(64))
            fail("invalid signed mapping content must be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}
