package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.storage.ExtensionInstallOrigin
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HierarchyTest {
    private val work = "Test (2008) {tmdb-1396}"
    private val policy = officialBusiness()
    private val requests = mutableListOf<String>()
    private fun rule(name: String, version: String, entry: String) =
        ZipFile("../publisher-inputs/$name/$version/unsigned.zip").use { z ->
            val bytes = z.getInputStream(z.getEntry("rules/$entry.json")).readBytes()
            ZipFile("../../plugins/metadata/$name.rxp").use { signed ->
                val actual = signed.getInputStream(signed.getEntry("rules/$entry.json")).readBytes()
                assertArrayEquals(bytes,actual)
                actual.decodeToString()
            }
        }
    private val names = rule("MediaIntelligence","1.9.0","planMovieName/hierarchy")
    private val organizer = rule("MediaOrganizer","1.13.0","publishLibraryFile/hierarchy")
    private val metadata = rule("TMDB","1.4.0","discover/hierarchy")
    private val profile = rule("MediaIntelligence","1.9.0","filename")
    private val conflict = ZipFile("../../plugins/metadata/OrganizeConflictCheck.rxp").use { z ->
        z.getInputStream(z.entries().asSequence().single { it.name.startsWith("rules/") }).bufferedReader().readText()
    }
    private fun recipe(mi: String = names, mo: String = organizer, service: String = metadata,
                       response: (String) -> String = ::read) =
        HierarchyRecipe(mo,policy,HierarchyIndex(mi,profile),HierarchyCatalog(service,"zh-CN",response)) {}
    internal fun read(route: String): String {
        requests.add(route)
        if ("search" in route) return """{"results":[{"id":1396,"name":"Test","first_air_date":"2008-01-01"}]}"""
        val path = route.substringBefore('?').split('/')
        val id = path[3].toInt()
        if (path.size == 4) return """{"id":$id,"name":"Test","original_name":"Name","first_air_date":"2008-01-01","overview":"A & B","poster_path":"/poster.jpg","backdrop_path":"/backdrop.jpg","seasons":[{"id":101,"season_number":1},{"id":102,"season_number":2},{"id":100,"season_number":0}]}"""
        val branch = path.last().toInt()
        val leaves = listOf(1,2,3,5,101).joinToString(",") {
            """{"id":${500+it},"season_number":$branch,"show_id":$id,"episode_number":$it,"name":"Part $it","still_path":"/image$it.jpg"}"""
        }
        return """{"id":${100+branch},"season_number":$branch,"name":"Group","poster_path":"/group$branch.jpg","episodes":[$leaves]}"""
    }
    private val entries = mutableListOf<ScannedCloudItem>()
    private fun row(name: String, folder: Boolean = false, parent: ScannedCloudItem? = null) =
        ScannedCloudItem("Media","f${entries.size}",parent?.fid ?: "m",
            (parent?.path ?: "/Media") + "/" + name,name,folder,if (folder) null else 999L)
            .also { entries.add(it) }
    private fun area() = ScannedArea("Media","m",entries.toList(),true,"")
    private fun plan(vararg selected: ScannedCloudItem, recipe: HierarchyRecipe = recipe()): HierarchyPlan {
        val review = recipe.discover(area(),selected.toList(),"zh-CN",emptyList(),0L) { true }
        return recipe.freeze(review,emptyMap(),{ true },{ area() }) { targets,a ->
            OrganizeConflictRules.evaluate(conflict,targets,a)
        }
    }
    private inner class Drive : HierarchyDrive {
        val writes = mutableListOf<String>()
        val downloads = mutableListOf<String>()
        var lost = false
        override fun read(paths: Set<String>) = area()
        override fun image(url: String): ByteArray { downloads.add(url); return byteArrayOf(1,2,3) }
        override fun mutate(step: HierarchyStep, parent: String) {
            writes.add(step.target)
            if (lost) error("unknown response")
            val dest = entries.find { it.fid == parent }
            if (step.sourceId == null) row(step.name,true,dest) else {
                val i = entries.indexOfFirst { it.fid == step.sourceId }
                val old = entries[i]
                entries[i] = old.copy(parentFid=parent,name=step.name,path=step.target)
                for (k in entries.indices) if (old.folder && entries[k].path.startsWith(old.path + "/"))
                    entries[k] = entries[k].copy(path=step.target + entries[k].path.removePrefix(old.path))
            }
        }
        override fun upload(area: ScannedArea, folder: ScannedCloudItem, step: HierarchyStep, bytes: ByteArray): String {
            writes.add(step.target)
            val result = row(step.name,false,folder).copy(size=bytes.size.toLong())
            entries[entries.lastIndex] = result
            step.asset?.replace?.let { check(entries.remove(it)) }
            return result.fid
        }
    }
    private fun approve(p: HierarchyPlan) = HierarchyApproval.freeze(p,
        p.items.filter { it.reason == null }.map { it.key }.toSet(),
        p.items.flatMap { it.assets }.flatMap { it.paths }.toSet())

    @Test fun oneMemberCancelExecuteAndRepeatWithExactFids() {
        val folder = row("incoming",true)
        val file = row("Test.S01E01.BluRay.1080P.HEVC.MKV",parent=folder)
        val subtitle = row(file.name.substringBeforeLast('.') + ".zh-CN.srt",parent=folder)
        val other = row("unknown.txt",parent=folder)
        val audio = row(file.name.substringBeforeLast('.') + ".en.flac",parent=folder)
        val frozen = approve(plan(file))
        val target = "/Media/incoming/$work/Season 01/$work S01E01 - BluRay.1080p.H265"
        assertEquals("$target.mkv",frozen.items.single().target)
        val drive = Drive()
        HierarchyExecution.execute(frozen,false,drive,{ true }) {}
        HierarchyExecution.execute(frozen,true,drive,{ false }) {}
        assertTrue(drive.writes.isEmpty() && drive.downloads.isEmpty())
        val result = HierarchyExecution.execute(frozen,true,drive,{ true }) {}
        assertFalse(result.message,result.stopped)
        assertEquals(frozen.steps.map { it.target },drive.writes)
        assertTrue(other in entries)
        assertEquals("$target.zh-CN.srt",entries.single { it.fid == subtitle.fid }.path)
        assertEquals("$target.en.flac",entries.single { it.fid == audio.fid }.path)
        assertEquals(1,drive.downloads.count { "group1" in it })
        assertEquals(8,frozen.steps.count { it.asset != null })
        assertTrue(frozen.steps.single { it.name == "tvshow.nfo" }.asset!!.xml!!.contains("A &amp; B"))
        assertTrue(frozen.steps.single { it.name == "season.nfo" }.asset!!.xml!!.contains("<tmdbid>101"))
        assertTrue(frozen.steps.single { it.target == "$target.nfo" }.asset!!.xml!!.contains("<tmdbid>501"))
        val again = approve(plan(entries.single { it.fid == file.fid }))
        assertEquals(emptyList<HierarchyStep>(),again.steps)
    }

    @Test fun wholeTreeOnlySelectedMembersContinuousRangesSpecialsAndGaps() {
        val show = row(work,true)
        val a = row("Season 1",true,show)
        val b = row("第2季",true,show)
        row("第3集.mkv",parent=b)
        row("1x01.mkv",parent=a)
        row("Test.S01E02-E03.mkv",parent=a)
        row("Test.S01E05.mkv",parent=a)
        row("Test.S00E01.mkv",parent=show)
        row("Test.S01E04.mkv",parent=a)
        row("Test.S02E05.mkv",parent=a)
        row("Test.S01E01-E03.mkv",parent=b)
        row("Test.S01E01+E03.mkv",parent=a)
        row("Test.S01E01-S02E01.mkv",parent=a)
        row("Test.S01E01.sample.mkv",parent=a)
        row("Test.S01E01-E02-E03.mkv",parent=a)
        row("Test.S01E01-E05.mkv",parent=a)
        val unrelated = row("Test.S01E01.mkv")
        val scoped = plan(a)
        assertEquals(listOf("S01E01","S01E02-E03","S01E05"),scoped.items.map { it.name.index })
        val result = plan(show)
        assertFalse(unrelated.fid in result.review.claimed)
        assertEquals(listOf("S00E01","S01E01","S01E02-E03","S01E05","S02E03"),result.items.map { it.name.index })
        assertEquals(8,result.skipped.size)
        assertTrue(requests.none { "search" in it })
        val approved = approve(result)
        assertTrue(approved.steps.any { it.name == "season-specials-poster.jpg" })
        assertTrue(approved.steps.any { it.target.endsWith("S01E02-E03.nfo") &&
            it.asset!!.xml!!.contains("<tmdbid>503") })
        val drive = Drive()
        val stages = mutableListOf<ExecutionStage>()
        val done = HierarchyExecution.execute(approved,true,drive,{true}) { stages.add(it) }
        assertFalse(done.message,done.stopped)
        assertEquals(approved.steps.size + 1, stages.size)
        approved.steps.forEachIndexed { index, step ->
            val ordinal = approved.items.indexOfFirst { it.key == step.owner } + 1
            assertEquals(ObjectPosition(ordinal, 5), stages[index].position)
            assertTrue(stages[index].message.endsWith(step.target))
            assertEquals(index, stages[index].completed)
        }
        assertTrue(stages.all { requireNotNull(it.permille) in 0..990 })
        assertEquals("核验中…", stages.last().message)
        assertEquals(5,done.finished)
        assertEquals(13,done.organizeCompletion!!.works.size)
        assertTrue(unrelated in entries)
    }

    @Test fun batchVersionsConflictsAndChangedEvidence() {
        val x = row("Test {tmdb-1396} S01E01.1080p.mkv")
        val y = row("Test {tmdb-1396} S01E01.2160p.mkv")
        val z = row("Test {tmdb-42} S02E03.mkv")
        val p = plan(x,y,z)
        assertTrue(p.items.all { it.reason == null && it.target.startsWith("/Media/TV Shows/") })
        assertEquals(2,p.items.map { it.name.work }.distinct().size)
        val d = Drive()
        val frozen = approve(p)
        entries[0] = x.copy(fid="different")
        assertTrue(HierarchyExecution.execute(frozen,true,d,{true}) {}.stopped)
        assertTrue(d.writes.isEmpty())
        entries[0] = x
        d.lost = true
        assertTrue(HierarchyExecution.execute(frozen,true,d,{true}) {}.uncertain)
        assertEquals(1,d.writes.size)
        val copy = row("Test {tmdb-1396} S01E01.HD1080P.mp4")
        val conflicts = plan(x,y,z,copy)
        assertEquals(2,conflicts.items.count { it.reason != null })
        val approved = approve(conflicts)
        assertEquals(2,approved.items.size)
        val result = HierarchyExecution.execute(approved,true,Drive(),{true}) {}
        assertFalse(result.message,result.stopped)
        assertEquals(2,result.finished)
    }

    @Test fun signedInputsDriveRealChangesAndExistingNfoIsNeverReplaced() {
        val source = row("Test.S01E01.mkv")
        val existing = row("Test.S01E01.nfo")
        val p = plan(source,recipe=recipe(names.replace("Season {branch}","Group {branch}"),
            organizer.replace("tvshow.nfo","custom.nfo"),metadata.replace("search/tv","search/custom")))
        val a = approve(p)
        assertTrue(requests.first().contains("search/custom"))
        assertTrue(a.items.single().target.contains("/Group 01/"))
        assertTrue(a.steps.any { it.name == "custom.nfo" })
        assertTrue(a.steps.any { it.sourceId == existing.fid })
        assertFalse(a.steps.any { it.asset != null && it.name.endsWith("E01.nfo") })
        val bad = plan(source,recipe=recipe(response={ read(it).replace("\"show_id\":1396","\"show_id\":55") }))
        assertTrue(bad.items.isEmpty() && bad.skipped.isNotEmpty())
    }

    @Test fun independentScrapePreservesNfoAndOnlyReplacesExplicitExactImageFid() {
        val dir = row(work,true)
        val season = row("Season 01",true,dir)
        val file = row("Test.S01E01.mkv",parent=season)
        val nfo = row("Test.S01E01.nfo",parent=season)
        val shared = row("tvshow.nfo",parent=dir)
        val art = row("poster.jpg",parent=dir)
        val other = row("Test.S01E01-thumb.jpg",parent=season)
        val r = recipe()
        val review = r.discover(area(),listOf(dir),"zh-CN",emptyList(),0L,WorkTransfer.Action.SCRAPE) { true }
        val plan = r.freeze(review,emptyMap(),{true},{area()}) { targets,a ->
            OrganizeConflictRules.evaluate(conflict,targets,a)
        }
        val item = plan.items.single()
        assertNull(item.reason)
        assertEquals(file.path,item.target)
        assertTrue(item.existing.containsAll(listOf(nfo.path,shared.path,art.path,other.path)))
        val keep = HierarchyApproval.freeze(plan,setOf(file.fid),emptySet())
        assertTrue(keep.steps.isEmpty())
        val picked = HierarchyApproval.freeze(plan,setOf(file.fid),setOf(art.path,nfo.path))
        assertEquals(art,picked.steps.single().asset?.replace)
        val drive = Drive()
        val result = HierarchyExecution.execute(picked,true,drive,{true}) {}
        assertFalse(result.message,result.stopped)
        assertEquals(listOf(art.path),drive.writes)
        assertTrue(entries.containsAll(listOf(file,nfo,shared,other)))
        assertNotEquals(art.fid,entries.single { it.path == art.path }.fid)
    }

    @Test fun dedicatedFolderAndOccupiedDestination() {
        val dir = row("raw",true)
        val file = row("Test.S01E01.mkv",parent=dir)
        val a = approve(plan(file))
        assertEquals(dir.fid,a.items.single().rename?.fid)
        val drive = Drive()
        val result = HierarchyExecution.execute(a,true,drive,{true}) {}
        assertFalse(result.message,result.stopped)
        assertEquals("/Media/$work",entries.single { it.fid == dir.fid }.path)
        val occupied = row("Test.S01E01.mkv",parent=entries.single { it.fid == dir.fid })
        assertNotNull(plan(occupied).items.single().reason)
    }

    @Test fun verifiedUpgradesStopOnOldDisabledStaleOrRemoved() {
        val root = Files.createTempDirectory("signed-upgrade").toFile()
        try {
            val store = ExtensionPackageStore(root)
            fun install(path: String) = store.install(File(path).inputStream().use {
                store.preview(it,ExtensionInstallOrigin.OFFICIAL_CATALOG)
            },approvePublisher=true)
            for ((name,version,entry) in listOf(Triple("TMDB","1.2.0","discover"),
                Triple("MediaOrganizer","1.11.0","publishLibraryFile"),
                Triple("MediaIntelligence","1.7.0","planMovieName"))) {
                val old = install("../tests/fixtures/plugins/$name/$version/$name.rxp")
                val id = old.manifest.id
                val capability = old.manifest.capabilities.single { it.entry == entry }.id
                store.setEnabled(id,true)
                fun read(hash: String) = store.operationData(id,capability,entry,hash,"hierarchy")
                assertTrue(runCatching { read(old.packageHash) }.isFailure)
                val previous = mapOf("MediaOrganizer" to "1.12.0","TMDB" to "1.3.0","MediaIntelligence" to "1.8.0").getValue(name)
                val prior = install("../tests/fixtures/plugins/$name/$previous/$name.rxp")
                assertTrue(runCatching { hierarchyData(read(prior.packageHash)) }.isFailure)
                val active = install("../../plugins/metadata/$name.rxp")
                assertTrue(runCatching { read(prior.packageHash) }.isFailure)
                assertEquals(old.publisherFingerprint,active.publisherFingerprint)
                assertTrue(active.enabled)
                assertTrue(runCatching { read(old.packageHash) }.isFailure)
                assertEquals(rule(name,active.manifest.version,entry+"/hierarchy").trim(),read(active.packageHash).trim())
                store.setEnabled(id,false)
                assertTrue(runCatching { read(active.packageHash) }.isFailure)
                store.uninstall(id)
                assertTrue(runCatching { read(active.packageHash) }.isFailure)
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun occupiedVersionAtDestinationUsesIdentityNotExtension() {
        val show = row(work,true)
        val group = row("Season 01",true,show)
        row("$work S01E01 - 1080p.mkv",parent=group)
        val copy = row("Test.S01E01.1080p.mp4",parent=show)
        val other = row("Test.S01E01.2160p.mp4",parent=show)
        assertNotNull(plan(copy).items.single().reason)
        assertNull(plan(other).items.single().reason)
    }

    @Test fun dedicatedTreeRenamedOnceNeverCarriesUncheckedFiles() {
        val root = row("Test",true)
        val first = row("Season 01",true,root)
        val second = row("Season 2",true,root)
        val one = row("Test.S01E01.mkv",parent=first)
        val two = row("Test.S02E02.mkv",parent=second)
        val p = plan(root)
        assertThrows(IllegalArgumentException::class.java) {
            HierarchyApproval.freeze(p,setOf(one.fid),emptySet())
        }
        val reduced = recipe().freeze(p.restrictTo(setOf(one.fid)),emptyMap(),{true},{area()}) { targets,a ->
            OrganizeConflictRules.evaluate(conflict,targets,a)
        }
        val partial = approve(reduced)
        assertEquals(1,partial.items.size)
        assertTrue(partial.steps.none { it.sourceId == root.fid || it.sourceId == two.fid })
        val approved = approve(p)
        assertEquals(1,approved.steps.count { it.sourceId == root.fid })
        val done = HierarchyExecution.execute(approved,true,Drive(),{ true }) {}
        assertFalse(done.message,done.stopped)
        assertEquals(2,done.finished)
        assertEquals("/Media/$work/Season 02/$work S02E02.mkv",entries.single { it.fid == two.fid }.path)
    }

    internal fun stranger(route: String, ambiguous: Boolean = false): String {
        requests.add(route)
        val id = route.substringBefore('?').split('/').getOrNull(3)?.toIntOrNull() ?: 66732
        val other = if (ambiguous) """,{"id":17}""" else ""
        if ("search" in route) return """{"results":[{"id":66732,"name":"怪奇物语","original_name":"Stranger Things","first_air_date":"2016-07-15"}$other]}"""
        if ("/season/" !in route) return """{"id":$id,"name":"怪奇物语","original_name":"Stranger Things","first_air_date":"2016-07-15","alternative_titles":{"results":[{"title":"怪奇物語"},{"title":"Montauk"}]},"seasons":[{"id":1001,"season_number":1},{"id":1002,"season_number":2}]}"""
        val season = route.substringBefore('?').substringAfterLast('/').toInt()
        val episodes = (1..8).joinToString(",") { """{"id":${season*100+it},"season_number":$season,"episode_number":$it,"show_id":$id,"name":"Part $it"}""" }
        return """{"id":${1000+season},"season_number":$season,"name":"季","episodes":[$episodes]}"""
    }

    @Test fun realSeasonExactOriginalWithLocalizedOutputAndEightVerifiedEpisodes() {
        var node = row("Videos",true)
        for (dir in listOf("TV shows","US","Stranger.Things","Stranger.Things.Season.01.2016")) node=row(dir,true,node)
        for (ep in 1..8) row("Stranger.Things.S01E0$ep.HD2160P.BluRay.AAC5.1.H264.CHS-ENG.星球放映室4K小组@一番.mp4",parent=node)
        val p = plan(node,recipe=recipe(response={ stranger(it) }))
        assertEquals(8,p.review.rows.size)
        assertTrue(p.skipped.toString(),p.skipped.isEmpty())
        assertEquals((1..8).map { "S01E0$it" },p.items.map { it.name.index })
        assertEquals(3,requests.size)
        assertTrue(p.items.all { it.source.year == null && it.name.shared.metadataId == 66732 })
        assertEquals(1,p.review.rows.map { it.group }.distinct().size)
        for (r in p.items) {
            assertNull(r.reason)
            assertTrue(r.target,r.target.startsWith("/Media/Videos/TV shows/US/怪奇物语 (2016) {tmdb-66732}/Season 01/"))
            assertTrue(r.target,r.target.endsWith("BluRay.2160p.H264.AAC5.1.mp4"))
        }
        val a = approve(p)
        assertEquals(1,a.steps.count { it.name == "tvshow.nfo" })
        assertEquals(1,a.steps.count { it.name == "season.nfo" })
        assertEquals(10,a.steps.count { it.name.endsWith(".nfo") })
        val drive = Drive()
        val result = HierarchyExecution.execute(a,true,drive,{true}) {}
        assertFalse(result.message,result.stopped)
        assertEquals(8,result.finished)
        assertEquals(a.steps.map { it.target },drive.writes)
    }

    @Test fun aliasesAmbiguityFailureAndChangedSignedInstructions() {
        val folder = row("Montauk.Season.02.2017",true)
        val one = row("Montauk.S02E01.mkv",parent=folder)
        row("montauk.S02E02.mkv",parent=folder)
        fun review(recipe: HierarchyRecipe) = recipe.discover(area(),listOf(folder),"zh-CN",emptyList(),0) { true }
        val good = review(recipe(response={ stranger(it) }))
        assertTrue(good.rows.all { it.id == 66732 && it.source.year == null })
        val ambiguous = recipe(response={ stranger(it,true) })
        val pick = review(ambiguous)
        assertEquals(2,pick.rows.size)
        assertEquals(1,pick.rows.map { it.group }.distinct().size)
        assertTrue(pick.rows.all { it.id == null && it.options.size == 2 })
        val approved = ambiguous.freeze(pick,pick.rows.associate { it.source.file.fid to 66732 },
            {true},{area()}) { targets,a -> OrganizeConflictRules.evaluate(conflict,targets,a) }
        assertEquals(2,approved.items.size)
        val currentOnly = organizer.replace(",\"aliases\"","")
        assertTrue(review(recipe(mo=currentOnly,response={ stranger(it) })).rows.all { it.id == null })
        val changed = JSONObject(names).put("normalize","[a-z]+").toString()
        assertNotEquals("montauk",HierarchyIndex(changed,profile).key("montauk"))
        assertTrue(review(recipe(response={ error("offline") })).skipped.all { "查询失败" in it })
        assertTrue(review(recipe(response={ """{"results":[]}""" })).skipped.all { "未找到" in it })
        assertTrue(one in entries)
    }
}
