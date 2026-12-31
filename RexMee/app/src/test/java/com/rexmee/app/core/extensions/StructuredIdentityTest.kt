package com.rexmee.app.core.extensions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.zip.ZipFile

class StructuredIdentityTest {
    private val profile = ZipFile("../../plugins/metadata/MediaIntelligence.rxp").use { z ->
        z.getInputStream(z.getEntry("rules/filename.json")).bufferedReader().readText()
    }

    private fun parse(file: String, rules: String = profile) = ExtensionMediaEngine.run(
        file,rules,"org.rexmee.media-intelligence","1.15.0",ExtensionMediaEngine.PARSE)

    @Test fun successiveLabelsPreserveOriginalSpansAndDoNotChangeNaming() {
        val title = "请以你的名字呼唤我"
        val file = "[V1][x265 高码]请以你的名字呼唤我.Call Me By Your Name.2017.BluRay.1080P.H265.10bit.原音.中英特效字幕『韩×影特效字幕公众号：Movie、徒』.mp4"
        val result = parse(file)
        assertEquals(file,result.originalName)
        assertEquals(listOf(title,"Call Me By Your Name"),result.searchTitles)
        assertEquals(2017,result.year)
        val work = requireNotNull(result.work)
        assertEquals("2017",file.substring(requireNotNull(work.yearSpan)))
        assertEquals("[x265 高码]",file.substring(work.technicalLabels.single()))
        assertEquals(listOf("x265","H265"),result.tags.filter { it.field == "videoCodec" }.map {
            file.substring(it.start,it.endExclusive)
        })
        val planned = MovieNamingRuleEngine.plan(profile,file,title,2017,398818)
        assertEquals("请以你的名字呼唤我 (2017) {tmdb-398818} - BluRay.1080p.H265.10bit.mp4",planned.filename)
        assertEquals(planned.reviewParameters.associate { it.field to it.value },result.fields())
    }

    @Test fun nestedAndReorderedLabelsUseCompleteSignedTokens() {
        for (prefix in listOf("[V12.4][x265 高码]","【[rev2][x265 高码]】","[x265 高码](Ver 3)",
            "[Studio][x265 高码][V01]","V3.[H.265]","[V2]_[H.265]_[DDP5.1]_","[V1]")) {
            val result = parse(prefix+"碟中谍2.Mission.Impossible.2.2000.DDP5.1.推广.2025.mkv")
            assertEquals(prefix,listOf("碟中谍2","Mission Impossible 2"),result.searchTitles)
            assertEquals(prefix,2000,result.year)
            assertEquals("DDP5.1",result.fields()["audio"])
        }
        assertEquals(listOf("Film"),parse("[V2][x265]Film.BluRay.2024.推广.mkv").searchTitles)
        assertNull(parse("[V2][x265]Film.BluRay.2024.推广.mkv").year)
        assertTrue(parse("[V2][x265 高码][1080p].mkv").searchTitles.isEmpty())
        assertTrue(parse("[Foo][Bar][Baz].2024.mkv").searchTitles.isEmpty())
    }

    @Test fun titleSyntaxSurvivesPrefixAndYearIsNotAnIdentityByItself() {
        for ((raw,title) in mapOf("[REC].2007" to "[REC]", "1917.2019" to "1917",
            "2001.A.Space.Odyssey.1968" to "2001 A Space Odyssey",
            "Blade.Runner.2049.2017" to "Blade Runner 2049",
            "(500).Days.of.Summer.2009" to "(500) Days of Summer", "【真名】.1999" to "【真名】")) {
            val result = parse("[V4][x264 标清]$raw.1080p.mkv")
            assertEquals(raw,title,result.title)
            assertEquals(raw,raw.takeLast(4).toInt(),result.year)
        }
        assertEquals("[REC]",parse("[REC][1080p].推广.mkv").title)
        assertEquals("1917",parse("[Group][x265]1917.2019.mkv").title)
        assertNull(parse("[V4][x264 标清]1917.mkv").year)
        assertEquals(listOf("请以你的名字呼唤我"),parse("请以你的名字呼唤我.2017.中英特效字幕.mkv").searchTitles)
        assertEquals(listOf("黑亚当","Black Adam"),parse("[V2][x265][黑亚当][Black.Adam].2022.mkv").searchTitles)
    }

    @Test fun signedContractOwnsLabelSemanticsAndRequiresCurrentRevision() {
        val rule = JSONObject(profile)
        rule.getJSONObject("search").put("revisionMark","R[0-9]+")
        assertEquals("Film",parse("[R9]Film.2019.mkv",rule.toString()).title)
        assertEquals("[V1]Film",parse("[V1]Film.2019.mkv",rule.toString()).title)
        rule.getJSONObject("search").put("revision",2)
        assertEquals(FilenameParameters.UPDATE,assertThrows(IllegalArgumentException::class.java) {
            parse("Film.mkv",rule.toString())
        }.message)
    }

    @Test fun titleYearAndParameterOffsetsRemainStableAcrossLabelCombinations() {
        val titles = mapOf("请以你的名字呼唤我.Call Me By Your Name" to "请以你的名字呼唤我","[REC]" to "[REC]",
            "1917" to "1917","2001.A.Space.Odyssey" to "2001 A Space Odyssey",
            "菊次郎的夏天" to "菊次郎的夏天","鲁邦三世： 卡里奥斯特罗城" to "鲁邦三世：卡里奥斯特罗城",
            "红海龟.La.tortue.rouge" to "红海龟","碟中谍2.Mission.Impossible.2" to "碟中谍2")
        var tested = 0
        val prefixes = listOf("","[V1]","【v02】","【[V1][x265 高码]】","[rev2][V3.0]",
            "[H.265][V2]","[V1][x265 高码]","[x264 标清]","[V19][DDP5.1]","[x265][v2][10bit]")
        val suffixes = listOf(".BluRay.1080p.H265.10bit.原音.中英字幕.推广.2025","_DDP5.1_特效字幕",
            "",".中英特效字幕","[x265 高码][DDP5.1][V3]")
        for (prefix in prefixes)
        for ((rawTitle,title) in titles)
        for (year in listOf(".2017"," (2017)","【2017】","[2017]","_2017"))
        for (tail in suffixes) {
            val name = "$prefix$rawTitle$year$tail.mp4"
            val result = parse(name)
            assertEquals(name,title,result.title)
            assertEquals(name,2017,result.year)
            result.tags.forEach { assertEquals(it.original,name.substring(it.start,it.endExclusive)) }
            tested++
        }
        assertEquals(2000,tested)
    }
    @Test fun compactTechnologyAndRemarksShareTitleBoundaryAndConfirmedNaming() {
        val pre = "Triangle.of.Sadness."
        for (suffix in listOf("CC蓝光1080P","cc蓝光1080p","CC.BluRay.1080P",
            "CC蓝光.1080P","蓝光.1080P","CCBluRay1080P","BluRay1080P")) {
            val file = pre + suffix + ".中英特效字幕.亿万同人字幕组.mp4"
            val result = parse(file)
            assertEquals(file,listOf("Triangle of Sadness"),result.searchTitles)
            assertNull(result.year)
            assertEquals(mapOf("source" to "BluRay","resolution" to "1080p"),result.fields())
            result.tags.forEach { assertEquals(it.original,file.substring(it.start,it.endExclusive)) }
            val planned = MovieNamingRuleEngine.plan(profile,file,"Triangle of Sadness",2022,42)
            assertEquals("BluRay.1080p",planned.versionLabel)
            assertEquals(result.fields(),planned.reviewParameters.associate { it.field to it.value })
        }
        val r = parse(pre + "CC蓝光1080P.mp4")
        assertEquals("CC",r.originalName.substring(r.work!!.releaseSpans.single()))
        assertEquals(mapOf("resolution" to "1080p","videoCodec" to "H265","bitDepth" to "10bit"),
            parse("Film.1080PH.26510bit.mp4").fields())
    }

    @Test fun compactRecognitionNeverStripsStandaloneTitlesOrOrdinaryWords() {
        for ((name,title) in mapOf("CC.1080P.mp4" to "CC",
            "[V1][x265]CC.1080P.mp4" to "CC","蓝光.1080P.mp4" to "蓝光",
            "[V2]蓝光.1080P.mp4" to "蓝光","Webster.1080P.mp4" to "Webster",
            "Film.FakeHEVC1080PX.mp4" to "Film FakeHEVC1080PX",
            "Blade.Runner.2049.2017.BluRay1080P.mp4" to "Blade Runner 2049")) {
            assertEquals(name,title,parse(name).title)
        }
        val prior = ZipFile("../tests/fixtures/plugins/MediaIntelligence/1.14.0/MediaIntelligence.rxp").use { zip ->
            zip.getInputStream(zip.getEntry("rules/filename.json")).bufferedReader().readText()
        }
        // Historical revision 3 is still independently verifiable; it cannot
        // silently claim revision-4 compact recognition.
        assertTrue(parse("Film.CC蓝光1080P.mp4",prior).fields().isEmpty())
        val bad = JSONObject(profile).also { it.getJSONObject("search").remove("compound") }
        assertThrows(IllegalArgumentException::class.java) { parse("Film.mp4",bad.toString()) }
    }

}
