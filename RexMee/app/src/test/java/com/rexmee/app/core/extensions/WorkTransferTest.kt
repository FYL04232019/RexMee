package com.rexmee.app.core.extensions

import com.rexmee.app.core.MediaSidecarPlanner
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem
import com.rexmee.app.core.extensions.WorkTransfer.Action
import com.rexmee.app.core.extensions.WorkTransfer.Inventory
import com.rexmee.app.core.extensions.WorkTransfer.Entry
import com.rexmee.app.core.extensions.WorkTransfer.Review
import com.rexmee.app.core.extensions.WorkTransfer.Drive
import com.rexmee.app.core.extensions.WorkTransfer.Step
import com.rexmee.app.core.extensions.WorkTransfer.Kind
import org.junit.Assert.*
import org.junit.Test

class WorkTransferTest {
    private val base = Inventory(setOf(Entry("l","","Library",true), Entry("m","","Media",true),
        Entry("c","m","Movies",true), Entry("w","l","Film",true),
        Entry("v","w","Film.mkv"), Entry("s","w","Film.zh.srt"), Entry("n","w","movie.nfo")),
        true, setOf("l","m","c"))
    private val publish = Review(Action.PUBLISH,"v","Film",
        mapOf("v" to "Film.mkv","s" to "Film.zh.srt","n" to "movie.nfo"),emptySet(),"c",true)
    private class Fake(var state: Inventory): Drive {
        var deny = false
        var lost = -1
        var calls = 0
        override fun read() = state
        override fun authorize(step: Step) { check(!deny) }
        override fun write(step: Step) {
            if (++calls == lost) return
            val old = state.rows.find { it.id == step.id }
            val next = old?.copy(parent=step.parent,name=step.name)
                ?: Entry("id$calls",step.parent,step.name,step.kind==Kind.CREATE)
            state = state.copy(rows=state.rows.filterNot { it == old }.toSet()+next)
        }
    }
    private fun plan(s: Inventory, r: Review=publish) = WorkTransfer.preview(s,r,officialWorkPolicy()) {}
    private fun run(d: Fake, r: Review=publish) = WorkTransfer.execute(plan(d.state,r),d,true){false}
    @Test fun roundTripFromDriveAlone() {
        val d = Fake(base)
        for (r in listOf(publish,publish.copy(action=Action.RETURN,destination="l"),publish)) {
            val result = run(d,r)
            assertNull(result.issue)
            assertEquals(Kind.TRANSFER,result.verified.single().kind)
            assertEquals(r.destination,d.state.one("w").parent)
            assertEquals(base.children("w").toSet(),d.state.children("w").toSet())
        }
    }
    @Test fun separateMixedAndVerifyEveryStep() {
        val other = Entry("x","w","other.txt")
        val mixed = base.copy(rows=base.rows-base.one("w")+base.one("w").copy(name="raw")+other)
        val d = Fake(mixed)
        val r = publish.copy(missing=setOf("poster.jpg"))
        assertEquals(setOf(other),plan(mixed,r).retained)
        assertNull(run(d,r).issue)
        assertEquals(listOf(other),d.state.children("w"))
        assertEquals(4,d.state.children(d.state.children("c").single().id).size)
        val broken = Fake(mixed).apply { lost=3 }
        val result = run(broken,r)
        assertTrue(result.uncertain)
        assertEquals(2,result.verified.size)
        assertEquals(3,broken.calls)
        assertTrue(broken.state.children("c").isEmpty())
    }
    @Test fun cancelDenyConflictAndStale() {
        val d = Fake(base)
        val p = plan(base)
        WorkTransfer.execute(p,d,false){false}
        WorkTransfer.execute(p,d,true){true}
        d.deny=true
        assertNotNull(run(d).issue)
        d.deny=false
        d.state=base.copy(rows=base.rows+Entry("x","c","film",true))
        assertNotNull(WorkTransfer.execute(p,d,true){false}.issue)
        assertThrows(IllegalArgumentException::class.java){plan(d.state)}
        assertThrows(IllegalArgumentException::class.java){plan(base.copy(complete=false))}
        assertEquals(0,d.calls)
    }
    // Characterize the batch migration boundary using the same ownership + transfer
    // planner. Never treat two independently reviewed snapshots as a serial approval.
    @Test fun secondWorkInSharedDirectoryCannotSilentlyReplanAfterFirstWrite() {
        val state = Inventory(setOf(Entry("l","","Library",true), Entry("m","","Media",true),
            Entry("c","m","Movies",true), Entry("raw","c","Raw",true),
            Entry("a","raw","Alpha.mkv",size=42), Entry("b","raw","Beta.mkv",size=43),
            Entry("s","raw","Alpha.zh.srt",size=4)),true,setOf("l","m","c"))
        fun approved(s: Inventory, id: String, title: String, tmdb: Int): WorkTransfer.Plan {
            val folder = "$title (2016) {tmdb-$tmdb}"
            val siblings = s.children("raw").map { row ->
                ScannedCloudItem("Media",row.id,row.parent,s.path(row.id),row.name,row.directory,row.size)
            }
            val video = siblings.single { it.fid == id }
            val bundle = officialBusiness().ownership.classify(video,siblings,"$folder.mkv",tmdb,"Raw",false,
                approvedSubtitles=if (id=="a") setOf("s") else emptySet())
            return plan(s,Review(Action.ORGANIZE,id,folder,bundle.names,bundle.missing,null,bundle.dedicated))
        }
        val first = approved(state,"a","Alpha",1)
        val second = approved(state,"b","Beta",2)
        assertEquals(setOf("a","s"),first.review.names.keys)
        assertEquals(setOf("b"),second.review.names.keys)
        assertEquals(Kind.CREATE,second.steps.first().kind)
        val drive = Fake(state)
        assertNull(WorkTransfer.execute(first,drive,true){false}.issue)
        val calls = drive.calls
        val beforeSecond = drive.state
        val stale = WorkTransfer.execute(second,drive,true){false}
        assertNotNull(stale.issue)
        assertTrue(stale.verified.isEmpty())
        assertFalse(stale.uncertain)
        assertEquals(calls,drive.calls)
        assertEquals(beforeSecond,drive.state)
        // Beta is now alone. Re-review would turn a new-folder plan into a rename
        // of the original shared folder. That is not the previously approved action.
        val changed = approved(drive.state,"b","Beta",2)
        assertEquals(second.finalPath,changed.finalPath)
        assertEquals(Kind.RENAME,changed.steps.first().kind)
        assertEquals("raw",changed.steps.first().id)
        assertNotEquals(second.steps,changed.steps)
        assertEquals(calls,drive.calls)
        assertEquals(beforeSecond,drive.state)
    }

    @Test fun independentlyAvailableBatchTargetsCanStillConflict() {
        val state = Inventory(setOf(Entry("l","","Library",true), Entry("m","","Media",true),
            Entry("c","m","Movies",true), Entry("a","c","Film-a.mkv",size=42),
            Entry("b","c","Film-b.mkv",size=43)),true,setOf("l","m","c"))
        val folder = "Film (2016) {tmdb-1}"
        fun reviewed(id: String) = Review(Action.ORGANIZE,id,folder,
            mapOf(id to "$folder-$id.mkv"),emptySet(),null,false)
        val first = plan(state,reviewed("a"))
        val second = plan(state,reviewed("b"))
        assertEquals(first.finalPath,second.finalPath)
        assertNotEquals(first.review.names.values,second.review.names.values)
        val drive = Fake(state)
        assertNull(WorkTransfer.execute(first,drive,true){false}.issue)
        val count = drive.calls
        assertNotNull(WorkTransfer.execute(second,drive,true){false}.issue)
        assertThrows(IllegalArgumentException::class.java) { plan(drive.state,reviewed("b")) }
        assertEquals(count,drive.calls)
        assertEquals(state.one("b"),drive.state.one("b"))
    }

    @Test fun existingSubtitleReviewAndSharedPlannerUseDifferentTargetNames() {
        fun row(name:String) = ScannedCloudItem("Media",name,"raw","/Media/Raw/$name",name,false,42L)
        val video = row("Film.mkv")
        val subtitle = row("Film.srt")
        val media = ScannedArea("Media","m",listOf(video,subtitle),true,"")
        val selected = officialBusiness().companions.candidates(media,video).single()
        assertTrue(selected.selectable)
        val canonical = "New (2016) {tmdb-1}.mkv"
        val oldName = officialBusiness().companions.targetName(canonical,selected)
        val shared = officialBusiness().ownership.classify(video,listOf(video,subtitle),canonical,1,"Raw",false)
        assertEquals("New (2016) {tmdb-1}.und.srt",oldName)
        assertEquals("New (2016) {tmdb-1}.srt",shared.names.getValue(subtitle.fid))
    }

    @Test fun rejectedUploadCannotBecomeVerifiedFromSameNameAlone() {
        val review = publish.copy(action=Action.SCRAPE,destination=null,missing=setOf("poster.jpg"))
        val fake = Fake(base)
        val drive = object : Drive by fake {
            override fun write(step: Step) {
                fake.write(step)
                error("FID mismatch")
            }
        }
        val result = WorkTransfer.execute(plan(base,review),drive,true) { false }
        assertTrue(result.uncertain)
        assertTrue(result.verified.isEmpty())
        assertEquals("FID mismatch",result.issue)
        assertEquals(1,fake.calls)
    }

    @Test fun organizeAndScrapeDiffer() {
        val organize=publish.copy(action=Action.ORGANIZE,destination=null)
        assertTrue(plan(base,organize).steps.isEmpty())
        val raw=base.copy(rows=base.rows-base.one("w")+base.one("w").copy(name="raw"))
        assertEquals(Kind.RENAME,plan(raw,organize).steps.single().kind)
        val scrape=organize.copy(action=Action.SCRAPE,missing=setOf("fanart.jpg"))
        assertEquals(Kind.SUPPLY,plan(raw,scrape).steps.single().kind)
    }
    @Test fun onlyDirectOwnedFilesLeaveMixedFolder() {
        fun row(name: String) = com.rexmee.app.core.ScannedCloudItem(
            "Media",name,"w","/Media/黑亚当/$name",name,false,42L)
        val video = row("[黑亚当][Black.Adam].mkv")
        val subtitle = row("[黑亚当][Black.Adam].zh.srt")
        val retained = listOf(row("SUP").copy(folder=true,size=null),row("字幕组招募.jpg"),
            row("unknown.jpg"),row("other.nfo"))
        val bundle = officialBusiness().ownership.classify(video,retained + listOf(video,subtitle,row("poster.jpg"),row("unrelated.srt")),
            "New.mkv",12,"黑亚当",false)
        assertEquals(retained,bundle.retained)
        assertEquals("New.zh.srt",bundle.names[subtitle.fid])
        assertEquals("New.srt",bundle.names["unrelated.srt"])
        assertTrue("poster.jpg" in bundle.names)
        assertNull(officialBusiness().ownership.subtitleSuffix(video,subtitle.copy(parentFid="sup")))
    }

    @Test fun ambiguousNfoStaysAndConflictingNamesStop() {
        fun row(name: String) = com.rexmee.app.core.ScannedCloudItem(
            "Media",name,"w","/Media/raw/$name",name,false,42L)
        val film = row("Film.mkv")
        fun bundle(folder: String, vararg names: String) = officialBusiness().ownership.classify(
            film,listOf(film) + names.map { row(it) },"New.mkv",12,folder,false)
        assertEquals("movie.nfo",bundle("raw","Film.nfo").names["Film.nfo"])
        assertEquals(1,bundle("raw","movie.nfo").retained.size)
        assertEquals(2,bundle("Film","movie.nfo","Film.nfo").retained.size)
        assertThrows(IllegalArgumentException::class.java) { bundle("Film {tmdb-13}","movie.nfo") }
        assertEquals(setOf(12,13),officialBusiness().ownership.ids("Film {tmdb-12} {TMDB-13}.mkv"))
    }

    @Test fun sourceIdentityAndCompanions() {
        fun file(name: String) = com.rexmee.app.core.ScannedCloudItem(
            "Library",name,"w","/Library/raw/$name", name,false,42L)
        val movie=file("Film.mkv")
        val rows=listOf(movie,file("Film.zh.srt"),file("movie.nfo"),file("poster.jpg"),file("readme.txt"))
        fun bundle(files: List<com.rexmee.app.core.ScannedCloudItem>) =
            officialBusiness().ownership.classify(movie,files,"New.mkv",12,"Film",false)
        assertEquals(listOf("readme.txt"),bundle(rows).retained.map { it.name })
        assertEquals("New.zh.srt",bundle(rows).names["Film.zh.srt"])
        assertEquals(setOf("fanart"),bundle(rows).missing)
        assertFalse("poster.jpg" in bundle(rows+file("Other.mkv")).names)
    }

    @Test fun identifiedMediaFolderKeepsTitleAndExistingAssets() {
        val folder = "阿修罗 (2016) {tmdb-408620}"
        val path = "/Media/Movies/$folder"
        val parent = ScannedCloudItem("Media","w","c",path,folder,true,null)
        fun row(name: String) = ScannedCloudItem("Media",name,"w","$path/$name",name,false,42L)
        val video = row("$folder - 1080p.BluRay.DTS.x265-10bit-HDS.mkv")
        val assets = listOf("movie.nfo","poster.jpg","fanart.jpg").map(::row)
        val files = assets + video
        val area = ScannedArea("Media","m",files + parent,true,"")
        fun selected(scan: ScannedArea) = officialBusiness().companions.candidates(scan,video)
            .filter { it.suggested }.map { it.source }.toSet()
        assertEquals("阿修罗",officialBusiness().ownership.existingTitle(area,video,408620,2016))
        assertNull(officialBusiness().ownership.existingTitle(area,video,408620,2017))
        assertEquals(assets.toSet(),selected(area))
        assertEquals(assets.toSet(),selected(area.copy(entries=area.entries +
            listOf(row("random.png"),row("poster.png").copy(parentFid="other")))))
        assertTrue(selected(area.copy(entries=area.entries + row("second.mkv"))).isEmpty())
        assertTrue(selected(area.copy(entries=files + parent.copy(name="Film (2016) {tmdb-1}"))).isEmpty())
        assertTrue(selected(area.copy(rootFid="w")).isEmpty())
        assertFalse(assets[1] in selected(area.copy(entries=area.entries + row("poster.png"))))
        val target = "$folder - BluRay.1080p.H265.10bit.DTS.mkv"
        val bundle = officialBusiness().ownership.classify(video,files,target,408620,folder,false)
        assertTrue(bundle.missing.isEmpty())
        val inventory = base.copy(rows=base.rows.filter { it.id in setOf("m","c") }.toSet() +
            Entry("w","c",folder,true) + files.map { Entry(it.fid,"w",it.name,false,it.size) })
        val review = Review(Action.ORGANIZE,video.fid,folder,bundle.names,bundle.missing,null,bundle.dedicated)
        val preview = plan(inventory,review)
        val drive = Fake(inventory)
        WorkTransfer.execute(preview,drive,false) { false }
        assertEquals(0,drive.calls)
        assertEquals(Kind.RENAME,preview.steps.single().kind)
        assertNull(WorkTransfer.execute(preview,drive,true) { false }.issue)
        assertEquals(target,drive.state.one(video.fid).name)
        assertEquals(1,drive.calls)
    }
}
