package com.rexmee.app.core.extensions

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
    private fun plan(s: Inventory, r: Review=publish) = WorkTransfer.preview(s,r) {}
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
            row("unrelated.srt"),row("unknown.jpg"),row("other.nfo"))
        val bundle = MovieOwnership.classify(video,retained + listOf(video,subtitle,row("poster.jpg")),
            "New.mkv",12,"黑亚当",false)
        assertEquals(retained,bundle.retained)
        assertEquals("New.zh.srt",bundle.names[subtitle.fid])
        assertTrue("poster.jpg" in bundle.names)
        assertNull(MovieOwnership.subtitleSuffix(video,subtitle.copy(parentFid="sup")))
    }

    @Test fun ambiguousNfoStaysAndConflictingNamesStop() {
        fun row(name: String) = com.rexmee.app.core.ScannedCloudItem(
            "Media",name,"w","/Media/raw/$name",name,false,42L)
        val film = row("Film.mkv")
        fun bundle(folder: String, vararg names: String) = MovieOwnership.classify(
            film,listOf(film) + names.map { row(it) },"New.mkv",12,folder,false)
        assertEquals("movie.nfo",bundle("raw","Film.nfo").names["Film.nfo"])
        assertEquals(1,bundle("raw","movie.nfo").retained.size)
        assertEquals(2,bundle("Film","movie.nfo","Film.nfo").retained.size)
        assertThrows(IllegalArgumentException::class.java) { bundle("Film {tmdb-13}","movie.nfo") }
        assertEquals(setOf(12,13),MovieOwnership.ids("Film {tmdb-12} {TMDB-13}.mkv"))
    }

    @Test fun sourceIdentityAndCompanions() {
        fun file(name: String) = com.rexmee.app.core.ScannedCloudItem(
            "Library",name,"w","/Library/raw/$name", name,false,42L)
        val movie=file("Film.mkv")
        val rows=listOf(movie,file("Film.zh.srt"),file("movie.nfo"),file("poster.jpg"),file("readme.txt"))
        fun bundle(files: List<com.rexmee.app.core.ScannedCloudItem>) =
            MovieOwnership.classify(movie,files,"New.mkv",12,"Film",false)
        assertEquals(listOf("readme.txt"),bundle(rows).retained.map { it.name })
        assertEquals("New.zh.srt",bundle(rows).names["Film.zh.srt"])
        assertEquals(setOf("fanart"),bundle(rows).missing)
        assertFalse("poster.jpg" in bundle(rows+file("Other.mkv")).names)
    }
}
