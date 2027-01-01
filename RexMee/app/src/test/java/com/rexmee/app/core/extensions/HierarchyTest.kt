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
    private val names = rule("MediaIntelligence","1.16.0","planMovieName/hierarchy")
    private val organizer = rule("MediaOrganizer","1.18.0","publishLibraryFile/hierarchy")
    private val metadata = rule("TMDB","1.7.0","discover/hierarchy")
    private val profile = rule("MediaIntelligence","1.16.0","filename")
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
        val decisions = review.rows.filter { it.id == null }.associate {
            it.source.file.fid to it.options.single().id
        }
        return recipe.freeze(review,decisions,{ true },{ area() }) { targets,a ->
            OrganizeConflictRules.evaluate(conflict,targets,a)
        }
    }
    internal fun twoSeasonReview(): HierarchyPlan {
        val first = row("Test.S01E01.BluRay.1080p.mkv")
        val second = row("Test.S01E02.mkv")
        val third = row("Test.S02E01.mkv",parent=row("sourceB",true))
        row("Test.S01E01.BluRay.1080p.sup")
        return plan(first,second,third)
    }
    private inner class Drive : HierarchyDrive {
        val writes = mutableListOf<String>()
        val downloads = mutableListOf<String>()
        var lost = false
        var imageFailure = false
        var uploadFailure = false
        override fun read(paths: Set<String>) = area()
        override fun image(url: String): ByteArray { downloads.add(url); if (imageFailure) error("offline"); return byteArrayOf(1,2,3) }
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
            if (uploadFailure) error("upload response uncertain")
            val result = row(step.name,false,folder).copy(size=bytes.size.toLong())
            entries[entries.lastIndex] = result
            step.asset?.replace?.let { reviewed ->
                val old = entries.single { it.fid == reviewed.fid && it.path == step.target && it.size == reviewed.size }
                check(entries.remove(old))
            }
            return result.fid
        }
    }
    private fun approve(p: HierarchyPlan) = HierarchyApproval.freeze(p,
        p.items.filter { it.reason == null }.map { it.key }.toSet(),
        p.items.flatMap { it.assets }.flatMap { it.paths }.toSet())

    @Test fun missingSeasonUsesConfirmedCatalogAcrossSelectedEpisodes() {
        val folder = row("大陆饭店（大陆酒店） 字幕组微信公众号 亿万同人字幕组",true)
        val files = (1..3).map { n ->
            row("大陆饭店.The Continental- From the World of John Wick.EP0$n.1080P.中英特效字幕.亿万同人字幕组.mp4",parent=folder)
        }
        val service = recipe(response={ route ->
            val result = read(route)
            if ("/search/" in route || "/season/" in route) result else
                JSONObject(result).put("seasons",org.json.JSONArray("""[{"id":101,"season_number":1},{"id":100,"season_number":0}]""")).toString()
        })
        val review = service.discover(area(),listOf(folder),"zh-CN",emptyList(),0) { true }
        assertEquals(review.skipped.toString(),3,review.rows.size)
        assertTrue(review.skipped.isEmpty())
        assertTrue(review.rows.all { it.source.branch == UNRESOLVED_SEASON && it.source.query.isNotBlank() })
        assertEquals((1..3).toList(),review.rows.map { it.source.numbers.first })
        assertTrue(requests.all { "search" in it })
        val decisions = review.rows.associate { it.source.file.fid to it.options.single().id }
        assertTrue(service.unresolvedSeasons(review,decisions) { true }.isEmpty())
        val frozen = service.freeze(review,decisions,{true},{area()}) { targets,a ->
            OrganizeConflictRules.evaluate(conflict,targets,a)
        }
        assertEquals(frozen.skipped.toString(),3,frozen.items.size)
        assertEquals(listOf("S01E01","S01E02","S01E03"),frozen.items.map { it.name.index })
        assertTrue(frozen.items.all { it.directory.endsWith("/Season 01") && it.source.seasonInferred })
        assertEquals(1,requests.count { "/season/1?" in it })
        assertFalse(requests.any { "/season/0?" in it })
        assertEquals(files.map { it.fid }.toSet(),review.claimed)
        assertTrue(approve(frozen).steps.isNotEmpty())
    }

    @Test fun ambiguousSeasonsRequireExplicitChoiceAndRejectStaleOrInvalidChoice() {
        val a = row("Test.EP01.mkv")
        val service = recipe()
        val review = service.discover(area(),listOf(a),"zh-CN",emptyList(),0) { true }
        val decisions = mapOf(a.fid to 1396)
        assertEquals(listOf(1,2),service.unresolvedSeasons(review,decisions) { true }.single().candidates.map { it.number })
        fun freeze(pick: SeasonPick?) = service.freeze(review.copy(seasonSelections=pick?.let { mapOf(a.fid to it) }.orEmpty()),
            decisions,{true},{area()}) { targets,area -> OrganizeConflictRules.evaluate(conflict,targets,area) }
        val unconfirmed = freeze(null)
        assertTrue(unconfirmed.items.isEmpty())
        assertTrue(unconfirmed.skipped.single().contains("季号待确认"))
        assertEquals("S02E01",freeze(SeasonPick(1396,2)).items.single().name.index)
        assertTrue(freeze(SeasonPick(7,1)).items.isEmpty())
        assertTrue(freeze(SeasonPick(1396,3)).items.isEmpty())
        assertTrue(freeze(SeasonPick(1396,UNRESOLVED_SEASON)).items.isEmpty())
    }

    @Test fun missingSeasonRetainsRangesExplicitAndDirectoryContextAndRejectsConflict() {
        val show = row("Test",true)
        val season = row("Season 02",true,show)
        val a = row("Test.E01-E03.mkv",parent=show)
        val b = row("Test.第2集.mkv",parent=season)
        val c = row("Test.S00E01.mkv",parent=show)
        val bad = row("Test.S01E01.mkv",parent=season)
        val missing = row("Test.E04.mkv",parent=show)
        val service = recipe()
        val review = service.discover(area(),listOf(show),"zh-CN",emptyList(),0) { true }
        assertEquals(UNRESOLVED_SEASON,review.rows.single { it.source.file == a }.source.branch)
        assertEquals(1..3,review.rows.single { it.source.file == a }.source.numbers)
        assertEquals(2,review.rows.single { it.source.file == b }.source.branch)
        assertEquals(0,review.rows.single { it.source.file == c }.source.branch)
        assertTrue(review.skipped.any { bad.path in it && "季号与目录冲突" in it })
        val choices = review.rows.associate { it.source.file.fid to 1396 }
        val frozen = service.freeze(review.copy(seasonSelections=mapOf(a.fid to SeasonPick(1396,1))),
            choices,{true},{area()}) { targets,area -> OrganizeConflictRules.evaluate(conflict,targets,area) }
        assertTrue(frozen.items.any { it.key == a.fid && it.name.index == "S01E01-E03" })
        assertTrue(frozen.items.any { it.key == b.fid && it.name.index == "S02E02" })
        assertTrue(frozen.items.any { it.key == c.fid && it.name.index == "S00E01" })
        assertTrue(frozen.skipped.any { missing.path in it && "未找到对应集号的季" in it })
    }

    @Test fun failedOrContradictorySeasonResponseIsNotEvidenceOfUniqueMatch() {
        val file = row("Test.E01.mkv")
        val service = recipe(response={ route -> if ("/season/2?" in route) error("offline") else read(route) })
        val review = service.discover(area(),listOf(file),"zh-CN",emptyList(),0) { true }
        val frozen = service.freeze(review,mapOf(file.fid to 1396),{true},{area()}) { targets,area ->
            OrganizeConflictRules.evaluate(conflict,targets,area)
        }
        assertTrue(frozen.items.isEmpty())
        assertTrue(frozen.skipped.single().contains("offline"))
        val stopped = runCatching { service.unresolvedSeasons(review,mapOf(file.fid to 1396)) { false } }
        assertTrue(stopped.isFailure)
    }

    @Test fun sameMovieFolderFidForSingleAndBatchAndWholeWorkBeforeNext() {
        val first = row("raw first",true)
        val a = row("raw 1080p.mkv",parent=first)
        val b = row("raw 2160p.mkv",parent=first)
        val sidecar = row("raw 1080p.srt",parent=first)
        val second = row("raw second",true)
        val c = row("other.mkv",parent=second)
        val retained = row("unselected.txt",parent=second)
        fun item(file: ScannedCloudItem, folder: ScannedCloudItem, id: Int, title: String, name: String): HierarchyItem {
            val canonical = "$title (2008) {tmdb-$id}"
            val target = "/Media/Movies/$canonical"
            val source = IndexedSource(file,0,IntRange.EMPTY,title,2008,false,folder,emptyList(),"movie")
            val named = ScrapeReadyMovieName(canonical,name,name,id,file.name)
            return HierarchyItem(source,IndexedName(canonical,"","",name,name,named,title,2008),target,
                listOf(HierarchyMember(file,"$target/$name")),emptyList(),workPath=target,
                sharedMembers=emptyList(),option=CatalogOption(id,title,"2008",title,null,true,emptyList()))
        }
        val primary = item(a,first,1,"First","First.1080p.mkv")
        val firstRows = listOf(primary.copy(members=primary.members +
            HierarchyMember(sidecar,"${primary.workPath}/First.1080p.srt",reviewable=true)),
            item(b,first,1,"First","First.2160p.mkv"))
        val secondRow = item(c,second,2,"Second","Second.mkv")
        fun frozen(rows: List<HierarchyItem>): HierarchyApproval {
            val review = HierarchyReview(area(),emptyList(),emptyList(),rows.map { it.key }.toSet(),
                rows.size > 1,"zh-CN",emptyList(),0L,selectedFolders=setOf(first.fid,second.fid))
            val plan = HierarchyPlan(review,area(),setOf("/Media","/Media/Movies"),rows,emptyList(),
                listOf("directories","members","companions","missing"),false,true,
                movieStageParents=mapOf(secondRow.workPath to "/Media"))
            return HierarchyApproval.freeze(plan,rows.map { it.key }.toSet(),emptySet())
        }
        val one = frozen(firstRows)
        val batch = frozen(firstRows + secondRow)
        val partial = HierarchyApproval.freeze(one.plan,firstRows.map { it.key }.toSet(),emptySet(),setOf(sidecar.fid))
        assertFalse(partial.steps.any { it.sourceId == first.fid || it.sourceId == sidecar.fid })
        assertTrue(partial.steps.any { it.kind == WorkTransfer.Kind.MOVE && it.sourceId == a.fid })
        assertEquals(one.steps,batch.steps.take(one.steps.size))
        assertEquals(1,one.steps.count { it.kind == WorkTransfer.Kind.TRANSFER && it.sourceId == first.fid })
        assertTrue(one.steps.any { it.kind == WorkTransfer.Kind.RENAME && it.sourceId == first.fid })
        assertFalse(one.steps.any { it.kind == WorkTransfer.Kind.MOVE })
        val transfer = one.steps.indexOfFirst { it.kind == WorkTransfer.Kind.TRANSFER }
        assertTrue(setOf(a.fid,b.fid,sidecar.fid).all { id ->
            one.steps.indexOfFirst { it.sourceId == id && it.kind == WorkTransfer.Kind.RENAME } in 0 until transfer
        })
        assertTrue(batch.steps.drop(one.steps.size).all { it.owner == c.fid })
        assertTrue(batch.steps.any { it.kind == WorkTransfer.Kind.MOVE && it.sourceId == c.fid })
        assertFalse(batch.steps.any { it.sourceId == second.fid })
        assertTrue(batch.steps.any { it.kind == WorkTransfer.Kind.TRANSFER &&
            it.createdSource == "/Media/Second (2008) {tmdb-2}" && it.target == secondRow.workPath })
        val drive = Drive()
        val outcome = HierarchyExecution.execute(batch,true,drive,{true}) {}
        assertFalse(outcome.message,outcome.stopped)
        assertEquals(firstRows.first().workPath,entries.single { it.fid == first.fid }.path)
        assertEquals(first.fid,entries.single { it.fid == a.fid }.parentFid)
        assertEquals(first.fid,entries.single { it.fid == b.fid }.parentFid)
        assertTrue(retained in entries)
        assertEquals(second.path,entries.single { it.fid == second.fid }.path)
        val finalSecond = entries.single { it.path == secondRow.workPath && it.folder }
        assertNotEquals(second.fid,finalSecond.fid)
        assertEquals(finalSecond.fid,entries.single { it.fid == c.fid }.parentFid)
    }

    @Test fun cancellationAfterSubmittedMutationPreservesReadbackWithoutStartingNextStep() {
        val source = row("Test {tmdb-1396} S01E01.mkv")
        val approved = approve(plan(source))
        assertTrue(approved.steps.size > 1)
        val delegate = Drive()
        var cancelled = false
        val drive = object : HierarchyDrive by delegate {
            override fun mutate(step: HierarchyStep, parent: String) {
                delegate.mutate(step,parent)
                cancelled = true
            }
        }
        val result = HierarchyExecution.execute(approved,true,drive,{ !cancelled }) {}
        assertTrue(result.stopped)
        assertFalse(result.uncertain)
        assertEquals(1,result.writes)
        assertEquals(1,delegate.writes.size)
        assertEquals(setOf(approved.steps.first()),requireNotNull(result.organizeCompletion?.hierarchy).verifiedSteps)
    }

    @Test fun sameIdSourceDirectoryCanRenameInPlaceOnlyWithCompleteApprovedCoverage() {
        val category = row("Movies",true)
        val original = row("Old (2008) {tmdb-1}",true,category)
        val video = row("Old (2008) {tmdb-1}.mkv",parent=original)
        val subtitle = row("Old (2008) {tmdb-1}.srt",parent=original)
        val title = "New (2008) {tmdb-1}"
        val dest = "/Media/Movies/$title"
        val filename = "$title.mkv"
        val source = IndexedSource(video,0,IntRange.EMPTY,"Old",2008,false,original,emptyList(),"movie")
        val naming = ScrapeReadyMovieName(title,filename,null,1,video.name)
        val item = HierarchyItem(source,IndexedName(title,"","",filename,filename,naming,"New",2008),dest,
            listOf(HierarchyMember(video,"$dest/$filename"),
                HierarchyMember(subtitle,"$dest/$title.srt",reviewable=true)),emptyList(),workPath=dest,
            sharedMembers=emptyList(),option=CatalogOption(1,"New","2008","Old",null,true,emptyList()))
        val review = HierarchyReview(area(),emptyList(),emptyList(),setOf(video.fid),false,"zh-CN",emptyList(),0L)
        val plan = HierarchyPlan(review,area(),setOf(category.path,original.path,dest),listOf(item),emptyList(),
            listOf("directories","members","companions","missing"),false,true,
            requiredReuses=mapOf(dest to original.fid))
        assertNotNull(verifiedFolderMap(area(),emptySet(),original,dest,listOf(item)))
        assertThrows(IllegalArgumentException::class.java) {
            HierarchyApproval.freeze(plan,setOf(video.fid),emptySet(),setOf(subtitle.fid))
        }
        val approval = approve(plan)
        assertEquals(1,approval.steps.count { it.kind == WorkTransfer.Kind.RENAME && it.sourceId == original.fid })
        assertTrue(approval.steps.none { it.kind == WorkTransfer.Kind.CREATE || it.kind == WorkTransfer.Kind.TRANSFER })
        val drive = Drive()
        val result = HierarchyExecution.execute(approval,true,drive,{true}) {}
        assertFalse(result.message,result.stopped)
        assertEquals(dest,entries.single { it.fid == original.fid }.path)
        assertEquals(original.fid,entries.single { it.fid == subtitle.fid }.parentFid)
    }

    @Test fun explicitReviewedMovieArtworkReplacementUsesCurrentMovedIdentity() {
        val sourceFolder = row("Raw",true)
        val video = row("Raw.mkv",parent=sourceFolder)
        val oldPoster = row("poster.jpg",parent=sourceFolder)
        val title = "New (2008) {tmdb-1}"
        val dest = "/Media/Movies/$title"
        val name = "$title.mkv"
        val src = IndexedSource(video,0,IntRange.EMPTY,"Raw",2008,false,sourceFolder,emptyList(),"movie")
        val naming = ScrapeReadyMovieName(title,name,null,1,video.name)
        val material = HierarchyMember(oldPoster,"$dest/poster.jpg",reviewable=true)
        val asset = HierarchyAsset(listOf(material.target),url="https://image.tmdb.org/t/p/original/choice.jpg",
            mime="image/jpeg",level="work",kind="poster",replace=oldPoster,chosen=true)
        val item = HierarchyItem(src,IndexedName(title,"","",name,name,naming,"New",2008),dest,
            listOf(HierarchyMember(video,"$dest/$name"),material),listOf(asset),workPath=dest,
            sharedMembers=emptyList(),option=CatalogOption(1,"New","2008","Raw",null,true,emptyList()))
        val review = HierarchyReview(area(),emptyList(),emptyList(),setOf(video.fid),false,"zh-CN",emptyList(),0L)
        val plan = HierarchyPlan(review,area(),setOf("/Media",sourceFolder.path,dest),listOf(item),emptyList(),
            listOf("directories","members","companions","missing"),false,true,reviewedMovieReplacement=true)
        assertThrows(IllegalArgumentException::class.java) {
            HierarchyApproval.freeze(plan,setOf(video.fid),setOf(material.target),setOf(oldPoster.fid))
        }
        val approval = approve(plan)
        assertEquals(WorkTransfer.Kind.SUPPLY,approval.steps.last().kind)
        val drive = Drive()
        val result = HierarchyExecution.execute(approval,true,drive,{true}) {}
        assertFalse(result.message,result.stopped)
        assertEquals(1,result.finished)
        assertEquals(sourceFolder.fid,entries.single { it.fid == video.fid }.parentFid)
        assertTrue(entries.none { it.fid == oldPoster.fid })
        assertEquals(material.target,entries.single { it.name == "poster.jpg" }.path)
        assertEquals(listOf(asset.url),drive.downloads)
    }

    @Test fun strictPublicationSuppliesInOriginalFolderBeforeItsTransfer() {
        val original = row("Raw",true)
        val video = row("Raw.mkv",parent=original)
        val title = "New (2008) {tmdb-1}"
        val dest = "/Media/Movies/$title"
        val filename = "$title.mkv"
        val src = IndexedSource(video,0,IntRange.EMPTY,"Raw",2008,false,original,emptyList(),"movie")
        val name = ScrapeReadyMovieName(title,filename,null,1,video.name)
        val asset = HierarchyAsset(listOf("$dest/poster.jpg"),url="https://image.tmdb.org/t/p/original/new.jpg",
            mime="image/jpeg",level="work",kind="poster")
        val item = HierarchyItem(src,IndexedName(title,"","",filename,filename,name,"New",2008),dest,
            listOf(HierarchyMember(video,"$dest/$filename")),listOf(asset),workPath=dest,
            sharedMembers=emptyList(),option=CatalogOption(1,"New","2008","Raw",null,true,emptyList()))
        val review = HierarchyReview(area(),emptyList(),emptyList(),setOf(video.fid),false,"zh-CN",emptyList(),0L,
            action=WorkTransfer.Action.PUBLISH)
        val plan = HierarchyPlan(review,area(),setOf("/Media",original.path,dest),listOf(item),emptyList(),
            listOf("directories","members","companions","missing"),true,true)
        val approval = approve(plan)
        val supply = approval.steps.single { it.kind == WorkTransfer.Kind.SUPPLY }
        assertEquals(original.fid,supply.stagedFolderId)
        assertEquals("$dest/poster.jpg",supply.reviewedTarget)
        assertEquals("/Media/$title/poster.jpg",supply.target)
        assertTrue(approval.steps.indexOf(supply) < approval.steps.indexOfFirst { it.kind == WorkTransfer.Kind.TRANSFER })
        val before = entries.toList()
        val bad = Drive().apply { uploadFailure = true }
        val failed = HierarchyExecution.execute(approval,true,bad,{true}) {}
        assertTrue(failed.stopped && failed.uncertain)
        assertTrue(entries.single { it.fid == original.fid }.parentFid == "m")
        assertFalse(entries.any { it.path == dest })
        // A new independent approval is required; simulation resets the fixture
        // only to test the successful run from the same initial listing.
        entries.clear(); entries.addAll(before)
        val fresh = approve(plan)
        val success = HierarchyExecution.execute(fresh,true,Drive(),{true}) {}
        assertFalse(success.message,success.stopped)
        assertEquals(1,success.finished)
        assertEquals(dest,entries.single { it.fid == original.fid }.path)
        assertEquals(original.fid,entries.single { it.path == "$dest/poster.jpg" }.parentFid)
    }

    @Test fun strictWorkAssetFailurePrecedesAllWritesForThatWork() {
        val folder = row("incoming",true)
        val file = row("Test.S01E01.mkv",parent=folder)
        val approval = approve(plan(file).copy(stopOnDownloadFailure=true))
        val before = entries.toList()
        val drive = Drive().apply { imageFailure = true }
        val result = HierarchyExecution.execute(approval,true,drive,{true}) {}
        assertTrue(result.stopped)
        assertTrue(drive.downloads.isNotEmpty())
        assertTrue(drive.writes.isEmpty())
        assertEquals(before,entries)
        assertFalse(result.uncertain)
    }

    @Test fun uniqueEpisodeDefaultsAllowExplicitReassignmentAndRejectTwoOwners() {
        val season = row("incoming",true)
        val first = row("Test.S01E01.mkv",parent=season)
        val second = row("Test.S01E02.mkv",parent=season)
        val sub = row("Test.S01E01.SuP",parent=season)
        val other = row("conflicting.SUP",parent=season)
        val foreign = row("stray.ass",parent=row("elsewhere",true))
        val single = plan(second)
        val onlyFirst = plan(first)
        val batch = plan(first,second)
        assertTrue(single.defaultSubtitleOwners.isEmpty())
        assertEquals(mapOf(sub.fid to first.fid),onlyFirst.defaultSubtitleOwners)
        assertEquals(onlyFirst.defaultSubtitleOwners,batch.defaultSubtitleOwners)
        assertTrue(approve(batch).items.single { it.key == first.fid }.members.any { it.file == sub })
        assertEquals(setOf(sub.fid,other.fid),batch.subtitleOptions.keys)
        assertEquals(single.subtitleOptions.getValue(sub.fid)[second.fid],batch.subtitleOptions.getValue(sub.fid)[second.fid])
        assertTrue(approve(single).steps.none { it.sourceId == sub.fid })
        val selected = setOf(first.fid,second.fid)
        fun choose(vararg owners: Pair<String,String>) =
            HierarchyApproval.freeze(batch,selected,emptySet(),subtitleOwners=mapOf(*owners))
        assertThrows(IllegalArgumentException::class.java) { choose(foreign.fid to second.fid) }
        assertThrows(IllegalStateException::class.java) { choose(sub.fid to first.fid,other.fid to first.fid) }
        val approved = choose(sub.fid to second.fid,other.fid to first.fid)
        assertEquals(1,approved.steps.count { it.kind == WorkTransfer.Kind.MOVE && it.sourceId == sub.fid })
        val drive = Drive()
        HierarchyExecution.execute(approved,false,drive,{true}) {}
        assertTrue(drive.writes.isEmpty())
        val result = HierarchyExecution.execute(approved,true,drive,{true}) {}
        assertFalse(result.message,result.stopped)
        assertTrue(foreign in entries)
        assertTrue(entries.single { it.fid == sub.fid }.name.endsWith("S01E02.sup"))
        assertTrue(entries.single { it.fid == other.fid }.name.endsWith("S01E01.sup"))
    }

    @Test fun subtitleNumberUsesOnlySignedCapturesAndAnUnambiguousSeason() {
        val dir = row("raw",true)
        val one = row("Test.S01E01.mp4",parent=dir)
        val two = row("Test.S01E02.mp4",parent=dir)
        val manual = listOf("EP02.EP01","EP03","EP01-02","S02E01","S02.EP01","EP01.S02",
            "EP01+02","EP01-EP02","2023","乱码","EP00","S01E01E02").map { row("$it.SUP",parent=dir) }
        val auto = listOf("a.ep02.sUp","第2集.sRt","b.1x02.ass","S01E02.sSa","E2.VTT").map { row(it,parent=dir) }
        row("EP02.txt",parent=dir)
        row("EP02.sup",true,dir)
        row("EP02.ass",parent=row("sub",true,dir))
        val result = plan(two,one)
        assertEquals(auto.associate { it.fid to two.fid },result.defaultSubtitleOwners)
        assertEquals((auto+manual).map { it.fid }.toSet(),result.subtitleOptions.keys)
        val selected = setOf(one.fid,two.fid)
        assertTrue(HierarchyApproval.freeze(result,selected,emptySet(),subtitleOwners=emptyMap())
            .items.all { it.members.size == 1 })
        val approved = HierarchyApproval.freeze(result,selected,emptySet())
        assertEquals(auto.toSet(),approved.items.single { it.key == two.fid }.members.drop(1).map { it.file }.toSet())
        assertTrue(approved.steps.none { step -> step.sourceId == dir.fid || manual.any { it.fid == step.sourceId } })
    }

    @Test fun skippedAndUnselectedSiblingsCannotManufactureASoleOwner() {
        for (name in listOf("Test.S01E01.mkv","Test.S02E02.mp4","Test.S01E02-03.mp4","Film.mp4",
                "Other.S01E02.mkv","Other.S01E02.{tmdb-99}.mp4","Test.EP02.mkv","Test.EP02.EP03.mkv")) {
            entries.clear()
            val video = row("Test.S01E01.mp4")
            row(name)
            val sub = row("unrelated.ep01.sup")
            val review = plan(video)
            assertTrue(name,review.defaultSubtitleOwners.isEmpty())
            assertEquals(setOf(video.fid),review.subtitleOptions.getValue(sub.fid).keys)
            assertTrue(name,approve(review).steps.none { it.sourceId == sub.fid })
        }
    }

    @Test fun duplicateSubtitleTargetsRequireReviewAndChangedInventoryStopsBeforeWrites() {
        val first = row("Test.S01E01.mp4")
        val second = row("Test.S01E02.mp4")
        val a = row("a.EP01.sup")
        val b = row("b.EP01.SUP")
        val p = plan(first,second)
        assertEquals(mapOf(a.fid to first.fid,b.fid to first.fid),p.defaultSubtitleOwners)
        assertThrows(IllegalStateException::class.java) { approve(p) }
        val frozen = HierarchyApproval.freeze(p,setOf(first.fid),emptySet(),subtitleOwners=mapOf(b.fid to first.fid))
        assertTrue(frozen.steps.none { it.sourceId == a.fid })
        row("late.EP01.mkv")
        val drive = Drive()
        assertTrue(HierarchyExecution.execute(frozen,true,drive,{true}) {}.stopped)
        assertTrue(drive.writes.isEmpty())
    }

    @Test fun occupiedAutomaticDestinationBlocksOnlyTheCheckedSubtitle() {
        val folder = row("incoming",true)
        val first = row("Test.S01E01.mp4",parent=folder)
        val second = row("Test.S01E02.mp4",parent=folder)
        val a = row("A.EP01.sup",parent=folder)
        val b = row("B.EP02.sup",parent=folder)
        val dest = row("Season 01",true,row(work,true,row("TV Shows",true)))
        val existing = row("$work S01E01.sup",parent=dest)
        val p = plan(first,second)
        assertEquals(mapOf(a.fid to first.fid,b.fid to second.fid),p.defaultSubtitleOwners)
        assertThrows(IllegalStateException::class.java) { approve(p) }
        val approved = HierarchyApproval.freeze(p,setOf(first.fid,second.fid),emptySet(),
            subtitleOwners=mapOf(b.fid to second.fid))
        assertEquals(listOf(WorkTransfer.Kind.MOVE,WorkTransfer.Kind.RENAME),
            approved.steps.filter { it.sourceId == b.fid }.map { it.kind })
        val drive = Drive()
        val result = HierarchyExecution.execute(approved,true,drive,{true}) {}
        assertFalse(result.message,result.stopped)
        assertTrue(existing in entries && a in entries && folder in entries)
        assertEquals(dest.path + "/$work S01E02.sup",entries.single { it.fid == b.fid }.path)
    }

    @Test fun soleEpisodeDefaultsAllSubtitlesAndAllowsResolvingActualCollisions() {
        val dir = row("incoming",true)
        val file = row("Test.S02E01.mkv",parent=dir)
        val sub = row("乱码.sRt",parent=dir)
        val duplicate = row("unrelated.SRT",parent=dir)
        val ass = row("S11E21.ass",parent=dir)
        val p = plan(file)
        assertEquals(setOf(file,sub,duplicate,ass),p.items.single().members.map { it.file }.toSet())
        assertThrows(IllegalStateException::class.java) { approve(p) }
        val selected = HierarchyApproval.freeze(p,setOf(file.fid),emptySet(),setOf(duplicate.fid))
        assertTrue(selected.steps.none { it.sourceId in setOf(dir.fid,duplicate.fid) })
        val d = Drive()
        val result = HierarchyExecution.execute(selected,true,d,{true}) {}
        assertFalse(result.message,result.stopped)
        assertTrue(duplicate in entries && dir in entries)
        for (source in listOf(sub,ass)) {
            val actual = entries.single { it.fid == source.fid }
            assertEquals("/Media/TV Shows/$work/Season 02/$work S02E01." + source.name.substringAfterLast('.').lowercase(),actual.path)
        }
    }

    @Test fun oneMemberCancelExecuteAndRepeatWithExactFids() {
        val folder = row("incoming",true)
        val file = row("Test.S01E01.BluRay.1080P.HEVC.MKV",parent=folder)
        val subtitle = row(file.name.substringBeforeLast('.') + ".zh-CN.srt",parent=folder)
        val other = row("unknown.txt",parent=folder)
        val audio = row(file.name.substringBeforeLast('.') + ".en.flac",parent=folder)
        val frozen = approve(plan(file))
        val target = "/Media/TV Shows/$work/Season 01/$work S01E01 - BluRay.1080p.H265"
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
            assertEquals(ObjectPosition(1,1), stages[index].position)
            assertEquals(OperationStep(index+1,approved.steps.size,step.target),stages[index].step)
            assertTrue(stages[index].summary.endsWith(step.target))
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

    @Test fun sameEpisodeAliasesNeverChooseAWinnerOrWriteTheirCompanions() {
        val x = row("Test {tmdb-1396} S01E01.1080p.x265.mkv")
        val y = row("Test {tmdb-1396} S01E01.1080p.HEVC.mkv")
        val z = row("Test {tmdb-1396} S01E01.2160p.HEVC.mkv")
        val companions = listOf(x,y).map { row(it.name.substringBeforeLast('.') + ".en.srt") }
        val p = plan(y,z,x)
        val rejected = p.items.filter { it.reason != null }
        assertEquals(setOf(x,y),rejected.map { it.source.file }.toSet())
        assertEquals(1,rejected.map { it.target }.distinct().size)
        assertTrue(rejected.all { it.target.endsWith("1080p.H265.mkv") &&
            it.name.shared.originalFilename == it.source.file.name })
        val approved = approve(p)
        assertEquals(z.fid, approved.items.single().key)
        assertTrue(approved.items.single().target.endsWith("2160p.H265.mkv"))
        assertTrue(approved.steps.none { it.owner in setOf(x.fid,y.fid) || "1080p" in it.target })
        val d = Drive()
        HierarchyExecution.execute(approved,false,d,{true}) {}
        assertTrue(d.writes.isEmpty() && d.downloads.isEmpty())
        val result = HierarchyExecution.execute(approved,true,d,{true}) {}
        assertFalse(result.message,result.stopped)
        assertTrue(entries.containsAll(companions + x + y))
        assertTrue(d.writes.none { "1080p" in it })
        val dest = entries.single { it.fid == z.fid }
        assertEquals(approved.items.single().target,dest.path)
        assertEquals(dest.path,plan(dest).items.single().target)
        val other = row("Test {tmdb-1396} S01E01.2160p.x265.mkv")
        val occupied = plan(other).items.single()
        assertEquals(dest.path,occupied.target)
        assertNotNull(occupied.reason)
        assertTrue(listOf(dest,other).all { it in entries })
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
        val dir = row(work,true,row("TV Shows",true))
        val season = row("Season 01",true,dir)
        val file = row("$work S01E01.mkv",parent=season)
        val nfo = row("$work S01E01.nfo",parent=season)
        val shared = row("tvshow.nfo",parent=dir)
        val art = row("poster.jpg",parent=dir)
        val other = row("$work S01E01-thumb.jpg",parent=season)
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
        assertTrue(a.steps.none { it.sourceId == dir.fid })
        val drive = Drive()
        val result = HierarchyExecution.execute(a,true,drive,{true}) {}
        assertFalse(result.message,result.stopped)
        assertTrue(dir in entries)
        assertEquals("/Media/TV Shows/$work/Season 01/$work S01E01.mkv",entries.single { it.fid == file.fid }.path)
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
        val show = row(work,true,row("TV Shows",true))
        val group = row("Season 01",true,show)
        row("$work S01E01 - 1080p.mkv",parent=group)
        val copy = row("Test.S01E01.1080p.mp4",parent=show)
        val other = row("Test.S01E01.2160p.mp4",parent=show)
        assertNotNull(plan(copy).items.single().reason)
        assertNull(plan(other).items.single().reason)
    }

    @Test fun dedicatedTreeRoutesOnceNeverCarriesUncheckedFiles() {
        val root = row("Test",true)
        val first = row("Season 01",true,root)
        val second = row("Season 2",true,root)
        val one = row("Test.S01E01.mkv",parent=first)
        val two = row("Test.S02E02.mkv",parent=second)
        val p = plan(root)
        val direct = HierarchyApproval.freeze(p,setOf(one.fid),emptySet())
        assertTrue(direct.steps.none { it.sourceId in setOf(root.fid,second.fid,two.fid) })
        assertEquals(1,direct.steps.count { it.sourceId == first.fid && it.kind == WorkTransfer.Kind.TRANSFER })
        assertEquals("/Media/TV Shows/$work/Season 01/$work S01E01.mkv",direct.items.single().target)
        val reduced = recipe().freeze(p.restrictTo(setOf(one.fid)),emptyMap(),{true},{area()}) { targets,a ->
            OrganizeConflictRules.evaluate(conflict,targets,a)
        }
        val partial = approve(reduced)
        assertEquals(1,partial.items.size)
        assertTrue(partial.steps.none { it.sourceId == root.fid || it.sourceId == two.fid })
        val approved = approve(p)
        assertEquals(1,approved.steps.count { it.sourceId == root.fid && it.kind == WorkTransfer.Kind.TRANSFER })
        assertEquals(1,approved.steps.count { it.sourceId == root.fid && it.kind == WorkTransfer.Kind.RENAME })
        assertEquals(1,approved.steps.count { it.target == "/Media/TV Shows/$work" })
        val done = HierarchyExecution.execute(approved,true,Drive(),{ true }) {}
        assertFalse(done.message,done.stopped)
        assertEquals(2,done.finished)
        assertEquals("/Media/TV Shows/$work/Season 02/$work S02E02.mkv",entries.single { it.fid == two.fid }.path)
    }

    internal fun stranger(route: String, ambiguous: Boolean = false): String {
        requests.add(route)
        val id = route.substringBefore('?').split('/').getOrNull(3)?.toIntOrNull() ?: 66732
        val other = if (ambiguous) """,{"id":17,"name":"怪奇物语","original_name":"Stranger Things","first_air_date":"2016-07-15"}""" else ""
        if ("search" in route) return """{"results":[{"id":66732,"name":"怪奇物语","original_name":"Stranger Things","first_air_date":"2016-07-15"}$other]}"""
        if ("/season/" !in route) return """{"id":$id,"name":"怪奇物语","original_name":"Stranger Things","first_air_date":"2016-07-15","alternative_titles":{"results":[{"title":"怪奇物語"},{"title":"Montauk"}]},"seasons":[{"id":1001,"season_number":1},{"id":1002,"season_number":2}]}"""
        val season = route.substringBefore('?').substringAfterLast('/').toInt()
        val episodes = (1..8).joinToString(",") { """{"id":${season*100+it},"season_number":$season,"episode_number":$it,"show_id":$id,"name":"Part $it"}""" }
        return """{"id":${1000+season},"season_number":$season,"name":"季","episodes":[$episodes]}"""
    }

    @Test fun realSeasonExactOriginalWithLocalizedOutputAndEightVerifiedEpisodes() {
        var node = row("Videos",true)
        for (dir in listOf("TV shows","US","Stranger.Things")) node=row(dir,true,node)
        val seasons = listOf("01.2016","02.2017","03.2019","04.2022","05.2025").map {
            row("Stranger.Things.Season.$it",true,node)
        }
        row("tvshow.nfo",parent=node)
        for ((i,season) in seasons.drop(1).withIndex()) {
            row("Stranger.Things.S0${i+2}E01.mp4",parent=season)
            row("season.nfo",parent=season)
        }
        val preserved = entries.toList()
        node = seasons.first()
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
            assertTrue(r.target,r.target.startsWith("/Media/TV Shows/怪奇物语 (2016) {tmdb-66732}/Season 01/"))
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
        assertTrue(entries.containsAll(preserved.filterNot { it.fid == node.fid }))
        assertEquals("/Media/TV Shows/怪奇物语 (2016) {tmdb-66732}/Season 01",
            entries.single { it.fid == node.fid }.path)
        assertEquals(1,a.steps.count { it.kind == WorkTransfer.Kind.TRANSFER && it.sourceId == node.fid })
        assertEquals(1,a.steps.count { it.target == "/Media/TV Shows" })
        assertEquals(a.steps.map { it.target },drive.writes)
        for (item in p.items) assertEquals(item.target,entries.single { it.fid == item.key }.path)
    }

    @Test fun exactYearAndTitleRemainEditableBeforeFreeze() {
        val one = row("Stranger.Things.2016.S01E01.mkv")
        val two = row("Stranger.Things.2016.S01E02.mkv")
        val r = recipe(response={ stranger(it) })
        val pending = r.discover(area(),listOf(one,two),"zh-CN",emptyList(),0L) { true }
        assertEquals(2,pending.rows.size)
        assertTrue(pending.rows.all { it.id == null && it.recommendedId == 66732 })
        assertEquals(1,pending.rows.map { it.group }.distinct().size)
        assertEquals(1,requests.size)
        val ambiguous = recipe(response={ stranger(it,true) }).discover(area(),listOf(one,two),"zh-CN",emptyList(),0L) { true }
        assertTrue(ambiguous.rows.all { it.recommendedId == null && it.id == null })
        val tied = ambiguous.rows.rankedOptions()
        assertEquals(listOf(66732,17),tied.map { it.id })
        assertEquals(tied.first().score,tied.last().score)
        val scored = ambiguous.rows.first().copy(options=listOf(tied.first().copy(score=60),
            tied.last().copy(score=100,complete=false,exact=false)))
        assertEquals(17,listOf(scored).rankedOptions().first().id)
        assertNull(scored.id)
    }

    @Test fun aliasesAmbiguityFailureAndChangedSignedInstructions() {
        val folder = row("Montauk.Season.02.2017",true)
        val one = row("Montauk.S02E01.mkv",parent=folder)
        row("montauk.S02E02.mkv",parent=folder)
        fun review(recipe: HierarchyRecipe) = recipe.discover(area(),listOf(folder),"zh-CN",emptyList(),0) { true }
        val good = review(recipe(response={ stranger(it) }))
        assertEquals(2,good.rows.size)
        assertTrue(good.rows.all { it.id == null && it.source.year == null && it.options.single().id == 66732 })
        assertEquals(1,requests.size)
        assertTrue(requests.single().contains("search/tv"))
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
        val failed = review(recipe(response={ error("offline") }))
        val empty = review(recipe(response={ """{"results":[]}""" }))
        assertEquals(2,failed.rows.size)
        assertEquals(2,empty.rows.size)
        assertTrue(failed.rows.all { it.searchFailure == "offline" && it.id == null && it.options.isEmpty() })
        assertTrue(empty.rows.all { it.searchFailure == null && it.id == null && it.options.isEmpty() })
        assertTrue(one in entries)
    }

    @Test fun appendSeasonsReuseExactParentsRejectAliasesAndWrongIdentities() {
        val one = row("Test.S01E01.mkv")
        val two = row("Test.S02E01.mkv")
        val next = row("Test.S01E02.mkv")
        val drive = Drive()
        fun run(file: ScannedCloudItem, creates: Int) {
            val a = approve(plan(file))
            assertEquals(creates,a.steps.count { it.kind == WorkTransfer.Kind.CREATE })
            val result = HierarchyExecution.execute(a,true,drive,{true}) {}
            assertFalse(result.message,result.stopped)
            assertEquals(a.items.single().target,entries.single { it.fid == file.fid }.path)
        }
        run(one,3)
        val stable = entries.filter { it.folder || it.name.endsWith(".nfo") }
        run(two,1)
        run(next,0)
        assertTrue(entries.containsAll(stable))
        assertEquals(1,entries.count { it.name == "tvshow.nfo" })
        assertEquals(2,entries.count { it.name == "season.nfo" })
        val incoming = row("Test.S01E03.mkv")
        val alias = row("Season 1",true,entries.single { it.name == work })
        assertNotNull(plan(incoming).items.single().reason)
        entries.remove(alias)
        val foreign = row("Other {tmdb-42} S01E05.mp4",parent=entries.single { it.name=="Season 01" })
        assertNotNull(plan(incoming).items.single().reason)
        entries.remove(foreign)
        row("Alias (2008) {tmdb-1396}",true,entries.single { it.name=="TV Shows" })
        assertNotNull(plan(incoming).items.single().reason)
    }

    @Test fun invalidSourceScrapeAndCategoryCollisionsCannotAuthorizeWrites() {
        val file = row("Test.S01E01.mkv")
        val r = recipe()
        val review = r.discover(area(),listOf(file),"zh-CN",emptyList(),0,WorkTransfer.Action.SCRAPE) { true }
        val p = r.freeze(review,mapOf(file.fid to review.rows.single().options.single().id),{true},{area()}) { _,_ -> error("no targets") }
        assertTrue(p.items.isEmpty() && p.skipped.single().contains("请先整理"))
        assertTrue(runCatching { approve(p) }.isFailure)
        val category = row("TV Shows")
        assertThrows(MediaMaintainBlocked::class.java) { plan(file) }
        entries.remove(category)
        row("tv shows",true)
        assertThrows(MediaMaintainBlocked::class.java) { plan(file) }
    }
    @Test fun flatJourneyKeepsBothSourceScopesAndOnlyOneSetOfSharedEvidence() {
        val folder = row("西游记",true)
        for (i in 1..52) row("西游记.S01E" + i.toString().padStart(2,'0') + ".mkv",parent=folder)
        val service = recipe(response={ route ->
            if ("/season/" in route) {
                val episodes = (1..52).joinToString(",") {
                    """{"id":${500+it},"season_number":1,"episode_number":$it,"show_id":1396}"""
                }
                """{"id":101,"season_number":1,"name":"第一季","poster_path":"/group.jpg","episodes":[$episodes]}"""
            } else read(route).replace("Test","西游记").replace("2008","1999")
        })
        val p = plan(folder,recipe=service)
        assertEquals(p.skipped.toString(),52,p.items.size)
        assertTrue(p.items.all { it.source.container == folder && !it.source.nested })
        val frozen = approve(p)
        val drive = Drive()
        HierarchyExecution.execute(frozen,false,drive,{true}) {}
        assertTrue(drive.writes.isEmpty())
        val outcome = HierarchyExecution.execute(frozen,true,drive,{true}) {}
        assertEquals(outcome.message,52,outcome.finished)
        val report = requireNotNull(outcome.organizeCompletion?.hierarchy)
        assertEquals(frozen.steps,report.verifiedSteps.toList())
        val info = com.rexmee.app.ui.HierarchyInformation(report.items,report.steps,report)
        assertEquals(1,info.category().lines().size)
        assertEquals(3,info.materials(report.items,"work").size)
        val season = info.materials(report.items,"branch")
        assertEquals(2,season.size)
        assertEquals(2,season.single { it.type == "poster" }.paths.size)
        for (item in report.items) {
            assertTrue(report.complete(item))
            assertEquals(listOf("nfo","thumbnail"),info.materials(listOf(item),"leaf").map { it.type })
        }
    }

    @Test fun titleSelectionUsesTvTranslationsAndRechecksIdentityAcrossAllSeasons() {
        val one = row("Stranger.Things.S01E01.mp4",parent=row("sourceA",true))
        val two = row("Stranger.Things.S02E01.mp4",parent=row("sourceB",true))
        val provider = recipe(response={ route ->
            assertFalse(route.contains("/movie/"))
            stranger(route).replace("\"seasons\":",""""translations":{"translations":[{"iso_639_1":"zh","iso_3166_1":"TW","data":{"name":"怪奇物語"}}]},"seasons":""")
        })
        val review = provider.discover(area(),listOf(one,two),"zh-CN",emptyList(),0L) { true }
        val option = review.rows.first().options.single()
        assertEquals(76,option.score)
        assertFalse(option.choices.any { it.title == "Montauk" })
        val decisions = review.rows.associate { it.source.file.fid to 66732 }
        fun select(choice: MovieTitleChoice) = provider.freeze(review.copy(naming=mapOf(66732 to choice)),
            decisions,{true},{area()}) { targets,a -> OrganizeConflictRules.evaluate(conflict,targets,a) }
        assertTrue(requests.all { "search" in it })
        val matched = provider.freeze(review,decisions,{true},{area()}) { targets,a ->
            OrganizeConflictRules.evaluate(conflict,targets,a) }
        assertEquals(option.score,matched.items.first().option.score)
        assertEquals(option.exact,matched.items.first().option.exact)
        val title = matched.items.first().option.choices.single { it.key == "zh-TW" }
        val p = select(title)
        assertEquals(2,p.items.size)
        assertEquals(2,p.items.map { it.source.container?.path }.distinct().size)
        assertTrue(p.items.all { "怪奇物語" in it.target && it.name.title == title.title })
        assertTrue(select(title.copy(title="Montauk")).items.isEmpty())
        val approval = approve(p)
        val drive = Drive()
        val result = HierarchyExecution.execute(approval,true,drive,{true}) {
            if (drive.writes.size == 2) drive.lost = true
        }
        assertTrue(result.uncertain)
        val report = requireNotNull(result.organizeCompletion?.hierarchy)
        assertEquals(approval.steps.take(2),report.verifiedSteps.toList())
        assertEquals(approval.steps[2],report.uncertainStep)
        assertTrue(report.items.none(report::complete))
    }
}
