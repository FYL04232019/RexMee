package com.rexmee.app.core.extensions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.zip.ZipFile

class FilenameParametersTest {
    private val raw = ZipFile("../../plugins/metadata/MediaIntelligence.rxp").use {
        it.getInputStream(it.getEntry("rules/filename.json")).bufferedReader().readText()
    }

    private fun parse(file: String, rules: String = raw) = ExtensionMediaEngine.run(
        file, rules, "org.rexmee.media-intelligence", "1.14.0", ExtensionMediaEngine.PARSE)

    private fun checkBoth(file: String, expected: String, title: String = "Film") {
        fun plan(name: String) = MovieNamingRuleEngine.plan(raw, name, title, 2014, 42)
        val first = plan(file)
        val parsed = parse(file)
        assertEquals(file, parsed.originalName)
        assertEquals(file, first.originalFilename)
        assertEquals(file, expected, first.versionLabel.orEmpty())
        assertEquals(file, first.reviewParameters.associate { it.field to it.value }, parsed.fields())
        assertEquals(file, first.filename, plan(first.filename).filename)
        assertEquals(file, first.reviewParameters, plan(first.filename).reviewParameters)
        parsed.tags.forEach { assertEquals(it.original, file.substring(it.start, it.endExclusive)) }
    }

    @Test fun everySignedAliasAcrossParsePlanReviewAndRepeat() {
        val fields = JSONObject(raw).getJSONObject("movieNaming").getJSONObject("parameters").rows("orderedFields")
        val aliases = mutableSetOf<String>()
        for (spec in fields) {
            val rows = spec.getJSONArray("values")
            for (i in 0 until rows.length()) {
                val row = rows.getJSONArray(i)
                val canonical = row.getString(0)
                val prefix = when (spec.getString("field")) {
                    "spatialAudio" -> "DDP5.1"
                    "remux" -> "BluRay"
                    else -> ""
                }
                val expected = if (prefix.isEmpty()) canonical else "$prefix-$canonical"
                for (j in 0 until row.length()) {
                    val alias = row.getString(j)
                    assertTrue(alias, aliases.add(alias.lowercase()))
                    val token = if (prefix.isEmpty()) alias else "$prefix.$alias"
                    checkBoth("Film.2014.[${token.uppercase()}]_${token.lowercase()}.MKV",expected)
                }
            }
        }
        assertEquals(1452, aliases.size)
    }

    @Test fun originalEncoderEvidenceAndCompleteSemantics() {
        val file = "[x265 高码]记忆中的玛妮.2014.BluRay.1080P.H265.10bit.mp4"
        checkBoth(file,"BluRay.1080p.H265.10bit","记忆中的玛妮")
        assertEquals(listOf("x265","H265"), parse(file).tags.filter { it.field == "videoCodec" }.map { it.original })
        for (token in listOf("x265","H.265","HEVC","H265.x265","x265.HEVC.H.265"))
            checkBoth("Film.2014.$token.mkv","H265")
        checkBoth("AVC.H.264.x264.HEVC.H264.mkv","H264.H265")
        checkBoth("HEVC.x264.1080i.HD2160P.4K.2K.8bit.10-bit.12bit.mkv","1080i.2160p.2K.H265.H264.8bit.10bit.12bit")
        checkBoth("BluRay.REMUX.WEB-DL.WEBRip.HDTV.DV.HDR10.HDR10Plus.HLG.HDR.mkv",
            "BluRay-REMUX.WEB-DL.WEBRip.HDTV.DolbyVision.HDR10.HDR10+.HLG.HDR")
        checkBoth("DD+.5.1.Atmos.AC-3.DD.DDP5.1.E-AC-3.5.1.DDP.DD+7.1.4.DTS-HD.MA.6.1.mkv",
            "DDP5.1-Atmos.AC3.DDP5.1.DDP.DDP7.1.4.DTS-HD-MA6.1")
        checkBoth("DTS.DTS-HD.DTS-HD-MA.DD.unknown.Atmos.REMUX.mkv","DTS.DTS-HD.DTS-HD-MA.AC3")
        checkBoth("FakeHEVC.WEBster.WEBRipX.1080Plus.Unknown.mkv","")
    }

    @Test fun signedTableControlsBothOutputsAndRejectsAmbiguousOrUnsupportedData() {
        val changed = raw.replace("\"H265\",\"H.265\"","\"CodecZ\",\"H.265\"")
        val file = "Film.2014.x265.mkv"
        assertEquals("CodecZ", parse(file,changed).fields()["videoCodec"])
        assertEquals("CodecZ", MovieNamingRuleEngine.plan(changed,file,"Film",2014,42).versionLabel)
        for (bad in listOf(raw.replace("\"H265\",","\"AVC\","),raw.replace("\"revision\":1","\"revision\":3"))) {
            assertThrows(IllegalArgumentException::class.java) { parse(file,bad) }
            assertThrows(IllegalArgumentException::class.java) { MovieNamingRuleEngine.plan(bad,file,"Film",2014,42) }
        }
    }
}
