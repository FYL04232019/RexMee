package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.zip.ZipFile

/** Reconstructed examples have complete synthetic suffixes. No remote file is opened. */
class WorkRecognitionTest {
    private fun read(plugin: String, version: String, path: String): String {
        val input =
        ZipFile("../publisher-inputs/$plugin/$version/unsigned.zip").use { zip ->
            zip.getInputStream(zip.getEntry("rules/$path.json")).bufferedReader().readText()
        }
        return ZipFile("../../plugins/metadata/$plugin.rxp").use { zip ->
            zip.getInputStream(zip.getEntry("rules/$path.json")).bufferedReader().readText()
                .also { assertEquals(input,it) }
        }
    }
    private val profile = read("MediaIntelligence","1.16.0","filename")
    private val catalog = read("TMDB","1.7.0","discover/hierarchy")
    private fun rule(key: String) = read("MediaOrganizer","1.18.0","publishLibraryFile/$key")
    private val key = "a".repeat(64)
    private val policy = WorkBusinessPolicy.parse(rule("workBusiness"),key,
        WorkPlanPolicy.parse(rule("workPlan"),key),rule("directoryPolicy"))
    private val organize = OrganizePreviewRules.parse(rule("organizePreview"),key,policy.ownership)
    private val transfer = TransferMovieRecognitionRules.parse(rule("transferMovieRecognition"),key,policy.ownership)
    private fun parse(name: String) = ExtensionMediaEngine.run(name,profile,"org.rexmee.media-intelligence",
        "1.16.0",ExtensionMediaEngine.PARSE)
    private val summer = "[x264 标清]菊次郎的夏天.1999.BluRay.1080P.H264.国日双语.中日特效字幕.mkv"
    private val lupin = "[x265 高码]鲁邦三世： 卡里奥斯特罗城.1979.BluRay.1080P.H265.10bit.mp4"
    private val rows = mutableListOf<ScannedCloudItem>()
    private fun file(name: String, parent: ScannedCloudItem? = null, directory: Boolean = false,
                     area: String = "Media") = ScannedCloudItem(area,"f"+rows.size,parent?.fid ?: "root",
        (parent?.path ?: "/$area") + "/" + name,name,directory,if (directory) null else 12L).also(rows::add)
    private fun listing(area: String = "Media") = ScannedArea(area,"root",rows.toList(),true,"")
    private fun title(q: MovieIdentity, id: Int) =
        DiscoveryTitle(id,q.title,"Original","",q.year.toString(),null,null,"movie")

    @Test fun structuredSpansDoNotDestroyTitlesOrAliases() {
        val lookup = CatalogLookup(JSONObject(catalog))
        val url = TmdbMovieLookup.endpoint(MovieIdentity("菊次郎的夏天",1999),lookup.year("movie",1999))
        assertEquals("/3/search/movie",url.path)
        assertEquals("query=菊次郎的夏天&language=zh-CN&page=1&include_adult=false&primary_release_year=1999",
            java.net.URLDecoder.decode(url.query,"UTF-8"))
        assertEquals("",lookup.year("movie",0))
        assertEquals(listOf("黑亚当","Black Adam"),parse(
            "[酷漫字幕组][黑亚当][Black.Adam][WEB][1080P][DDP5.1 Atmos][特效中英字幕][HEVC-10bit][MKV][V2].mkv").searchTitles)
        val a = parse(summer)
        assertEquals("菊次郎的夏天",a.title)
        assertEquals("1080p",a.fields()["resolution"])
        assertEquals("H264",a.fields()["videoCodec"])
        assertEquals("[x264 标清]",summer.substring(a.work!!.technicalLabels.single()))
        assertEquals(summer,a.originalName)
        assertEquals("[REC]",parse("[REC].2007.H.265.mkv").title)
        assertEquals("1917",parse("1917.2019.BluRay.mkv").title)
        assertNull(parse("1917.mkv").year)
        assertEquals("2001 A Space Odyssey",parse("2001.A.Space.Odyssey.1968.mkv").title)
        assertEquals("Zootopia 2",parse("[H.265 未知]Zootopia.2.2025.DDP5.1.mkv").title)
        val tags = parse("[x265 未知]Film.H.265.DDP5.1.DTS-HD-MA6.1.mkv")
        assertEquals("Film",tags.title)
        assertNull(tags.fields()["resolution"])
        assertEquals("DDP5.1、DTS-HD-MA6.1",tags.fields()["audio"])
        assertEquals(listOf("红海龟","La tortue rouge"),parse("红海龟.La.tortue.rouge.2016.mp4").searchTitles)
    }

    @Test fun selectedAndBatchSharePagesButNeverYearsOrTypes() {
        val files = listOf(summer,lupin,summer.replace("1080P","2160p"),summer.replace("1999","2001"),
            "Trailer.1999.mkv","movie.nfo","poster.jpg").map { file(it) }
        val calls = mutableListOf<MovieIdentity>()
        val parsed = mutableListOf<String>()
        val result = organize.preview(listing(),files,{}, { parsed.add(it);parse(it) },
            { _,_ -> error("no known ID") }, { q ->
                calls.add(q)
                listOf(title(q,if (q.year==1979) 15371 else q.year),title(q,3).copy(mediaType="tv"))
            },{false},{})
        assertEquals(4,result.reviews.size)
        assertEquals(4,parsed.size)
        assertEquals(listOf(MovieIdentity("菊次郎的夏天",1999),MovieIdentity("鲁邦三世：卡里奥斯特罗城",1979),
            MovieIdentity("菊次郎的夏天",2001)).sortedBy { it.year },calls.sortedBy { it.year })
        assertEquals(15371,result.reviews.single { it.source.name==lupin }.candidates.single().id)
        assertTrue(result.reviews.all { it.candidatePolicy.initial(it.candidates,it.hints)!=null })
    }

    @Test fun structuredMovieVersionsShareOnePageAndDoNotBindUncertainHits() {
        val movie = "请以你的名字呼唤我"
        val original = "Call Me By Your Name"
        val inputs = listOf("[V1][x265 高码]","[Rev2][x264 标清]").map {
            file("$it$movie.$original.2017.BluRay.1080P.中英特效字幕.mp4")
        }
        for (mode in listOf("exact","multiple","weak","incomplete","miss")) {
            val calls = mutableListOf<MovieIdentity>()
            val result = organize.preview(listing(),inputs,{},::parse,
                { _,_ -> error("no confirmed ID") },{ q ->
                    calls.add(q)
                    val hit = title(MovieIdentity(movie,2017),398818).copy(originalTitle=original)
                    when (mode) {
                        "exact" -> listOf(hit)
                        "multiple" -> listOf(hit,hit.copy(id=2))
                        "weak" -> listOf(hit.copy(title="V.1.",originalTitle="V.1."))
                        "incomplete" -> listOf(hit.copy(completePage=false))
                        else -> emptyList()
                    }
                },{false},{})
            val terms = if (mode == "exact") listOf(movie) else listOf(movie,original)
            assertEquals(mode,terms.map { MovieIdentity(it,2017) },calls)
            assertTrue(result.items.isEmpty())
            assertEquals(2,result.reviews.size)
            for (review in result.reviews) {
                val initial = review.candidatePolicy.initial(review.candidates,review.hints)
                assertEquals(mode,when (mode) {
                    "miss" -> null
                    "multiple" -> 2
                    else -> 398818
                },initial?.id)
                assertEquals(mode,mode == "exact",review.candidatePolicy.uniqueExact(review.candidates,review.hints) != null)
            }
        }
    }

    @Test fun idLookupRejectsConflictAndNeverFallsThroughToText() {
        val calls = mutableListOf<String>()
        val lookup = CatalogLookup(JSONObject(catalog))
        val requests = MovieRequests({ error("unexpected search") }) { external ->
            lookup.resolve("movie",external,"zh-CN") { route ->
                calls.add(route)
                """{"movie_results":[{"id":42}],"tv_results":[{"id":88}]}"""
            }
        }
        val files = listOf("Film {tmdb-42}","Film [imdb-tt1234567]","Film [tmdbid-42] tt1234567",
            "Film {tmdb-43} tt1234567","Film {tmdb-42} [tmdbid-99]").map { file("$it.mkv") }
        val result = organize.preview(listing(),files,{},::parse,
            { f,id -> MediaAutoItem(f,"Film",2016,id,null,"Film") },null,{false},{},requests=requests)
        assertEquals(3,result.items.size)
        assertTrue(result.items.all { it.tmdbId==42 })
        assertEquals(2,result.skipped.size)
        assertTrue(result.reviews.isEmpty())
        assertEquals(listOf("/3/find/tt1234567?external_source=imdb_id&language=zh-CN"),calls)
        assertThrows(IllegalStateException::class.java) {
            lookup.resolve("tv","tt1234567","en") { """{"tv_results":[]}""" }
        }
    }

    @Test fun directoryRequiresSingleMemberAndEvidenceAfterMissOrWeakHit() {
        for (action in listOf(WorkTransfer.Action.PUBLISH,WorkTransfer.Action.RETURN)) {
            val area = if (action == WorkTransfer.Action.PUBLISH) "Library" else "Media"
            for (scenario in listOf("miss","weak","multiple","foreign","shared","collection","conflict","suffix")) {
                rows.clear()
                val dir = file(when(scenario) {
                    "foreign" -> "Other (2016)"
                    "suffix" -> "Arrival.2016.中英特效字幕"
                    "conflict" -> "Arrival.2015.中英特效字幕"
                    "collection" -> "Arrival Collection"
                    else -> "Arrival (2016)"
                },directory=true,area=area)
                val hasYear = scenario == "conflict"
                val source = file(if (hasYear) "[V2][x264 标清]Arrival.2016.BluRay.mkv"
                    else "[V2][x264 标清]Arrival.BluRay.mkv",dir,area=area)
                if (scenario=="shared") file("Other.mp4",dir,area=area)
                val calls = mutableListOf<MovieIdentity>()
                val result = transfer.preview(listing(area),source,action,{},{},::parse,{ q ->
                    calls.add(q)
                    when {
                        hasYear -> emptyList()
                        q.year == 2016 && scenario=="multiple" -> listOf(title(q,12),title(q,13))
                        q.year == 2016 -> listOf(title(q,12))
                        scenario == "weak" -> listOf(title(MovieIdentity("Unrelated",1999),7))
                        else -> emptyList()
                    }
                },{false},{})
                val review = result.reviews.single()
                assertEquals(source,review.source)
                assertEquals(MovieIdentity("Arrival",if (hasYear) 2016 else 0),calls.first())
                if (scenario in listOf("miss","weak","multiple","suffix")) {
                    assertEquals(listOf(0,2016),calls.map { it.year })
                    if (scenario in listOf("miss","suffix")) assertEquals(dir.path,review.hints?.directoryEvidence)
                } else assertEquals(1,calls.size)
                assertEquals(review.candidates.firstOrNull(),review.candidatePolicy.initial(review.candidates,review.hints))
                assertTrue(result.items.isEmpty())
            }
        }
    }

    @Test fun tvQueriesUsePremiereYearAndDeferAllDetailsUntilConfirmed() {
        val names = read("MediaIntelligence","1.16.0","planMovieName/hierarchy")
        val calls = mutableListOf<String>()
        val service = HierarchyCatalog(catalog,"zh-CN") {
            calls.add(it)
            when {
                "/find/" in it -> """{"tv_results":[{"id":7}],"movie_results":[{"id":11}]}"""
                "search" in it -> """{"results":[{"id":7,"name":"Show","first_air_date":"2002-01-01"}]}"""
                else -> error("unexpected detail")
            }
        }
        val recipe = HierarchyRecipe(rule("hierarchy"),policy,HierarchyIndex(names,profile),service) {}
        val files = listOf("[V12][x265 测试]Show.2002.S01E01-E02.mkv","Show.2002.S02E03.mp4",
            "Show.2005.S01E01.mp4","Show.tt1234567.S01E04.mp4","Show.2002.{tmdb-9}.tt1234567.S01E05.mp4")
            .map { file(it) }
        val result = recipe.discover(listing(),files,"zh-CN",emptyList(),0) { true }
        assertEquals(result.skipped.toString(),4,result.rows.size)
        assertEquals(1,result.skipped.size)
        assertEquals(1,calls.count { "first_air_date_year=2002" in it })
        assertEquals(1,calls.count { "first_air_date_year=2005" in it })
        assertEquals(1,calls.count { "/find/" in it })
        assertEquals(3,calls.size)
        assertEquals(1..2,result.rows.single { it.source.file==files.first() }.source.numbers)
        assertNull(result.rows.single { it.source.year==2005 }.id)
        assertEquals(7,result.rows.single { it.source.file==files[3] }.id)
    }
    @Test fun aliasOnlyHitNeverBecomesExactOrVerified() {
        val names = read("MediaIntelligence","1.16.0","planMovieName/hierarchy")
        val service = HierarchyCatalog(catalog,"zh-CN") {
            """{"results":[{"id":7,"name":"Actual Show","original_name":"Original Show","first_air_date":"2002-01-01","alternative_titles":{"results":[{"title":"Alias Only"}]}}]}"""
        }
        val recipe = HierarchyRecipe(rule("hierarchy"),policy,HierarchyIndex(names,profile),service) {}
        val input = file("Alias.Only.2002.S01E01.mkv")
        val review = recipe.discover(listing(),listOf(input),"zh-CN",emptyList(),0) { true }
        val row = review.rows.single()
        assertNull(row.id)
        assertNull(row.recommendedId)
        assertEquals(7,review.rows.rankedOptions().first().id)
        val candidate = row.options.single()
        assertFalse(candidate.exact)
        assertFalse(candidate.names(listOf("title","original")).contains("Alias Only"))
        assertFalse(candidate.choices.any { it.title == "Alias Only" })
        assertFalse(JSONObject(catalog).getString("root").contains("alternative_titles"))
    }

    @Test fun compactMovieSearchFromSingleFolderAndBatchExcludesCompanionSubtitle() {
        val source = file("悲情三角（字幕组）",directory=true)
        val primary = file("Triangle.of.Sadness.CC蓝光1080P.中英特效字幕.亿万同人字幕组.mp4",source)
        val second = file("Triangle.of.Sadness.BluRay2160P.中英特效字幕.mp4",source)
        val companion = file(primary.name.removeSuffix(".mp4")+".sup",source)
        for (selection in listOf(listOf(primary), listOf(source), listOf(primary,second,companion))) {
            val calls = mutableListOf<MovieIdentity>()
            val parsed = mutableListOf<String>()
            val result = organize.preview(listing(),selection,{}, { parsed.add(it);parse(it) },
                { _,_ -> error("no known ID") }, { q ->
                    calls.add(q)
                    listOf(DiscoveryTitle(42,"悲情三角","Triangle of Sadness","","2022",null,null,"movie"))
                },{false},{})
            assertEquals(MovieIdentity("Triangle of Sadness",0),calls.first())
            assertFalse(parsed.contains(companion.name))
            assertEquals(if(selection==listOf(primary)) 1 else 2,result.reviews.size)
            assertTrue(result.reviews.all { it.candidatePolicy.initial(it.candidates,it.hints)?.id == 42 })
        }
    }

    @Test fun compactSeriesUsesSameTitleBoundaryAndNamingFields() {
        val input = file("Show.CC蓝光1080P.S01E02.H265.mkv")
        val names = read("MediaIntelligence","1.16.0","planMovieName/hierarchy")
        val index = HierarchyIndex(names,profile)
        val parsed = index.parse(input,emptyList(),FilenameParameters.load(profile).ids)
        assertEquals("Show",parsed.query)
        assertNull(parsed.year)
        assertEquals(2..2,parsed.numbers)
        val plan = index.name(parsed,"Show",2022,42)
        assertEquals("BluRay.1080p.H265",plan.shared.versionLabel)
    }

}
