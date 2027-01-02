package com.rexmee.app.core.extensions

import com.rexmee.app.core.extensions.WorkTransfer.Action
import com.rexmee.app.core.extensions.WorkTransfer.Drive
import com.rexmee.app.core.extensions.WorkTransfer.Entry
import com.rexmee.app.core.extensions.WorkTransfer.Inventory
import com.rexmee.app.core.extensions.WorkTransfer.Kind
import com.rexmee.app.core.extensions.WorkTransfer.Review
import com.rexmee.app.core.extensions.WorkTransfer.Step
import org.junit.Assert.*
import org.junit.Test

/** Candidate-only composition tests; no production UI/driver is wired here. */
class WorkBatchTransferTest {
    private val initial = Inventory(setOf(Entry("l","","Library",true),Entry("m","","Media",true),
        Entry("c","m","Movies",true),Entry("raw","c","Raw",true),Entry("a","raw","Alpha.mkv",size=42),
        Entry("b","raw","Beta.mkv",size=43),Entry("s","raw","Alpha.zh.srt",size=4),
        Entry("x","raw","unrelated.txt",size=5)),true,setOf("l","m","c"))
    private fun plan(id:String,title:String,tmdb:Int,source:Inventory=initial,
                     companions:Map<String,String> = emptyMap()): WorkTransfer.Plan {
        val folder = "$title (2016) {tmdb-$tmdb}"
        return WorkTransfer.preview(source,Review(Action.ORGANIZE,id,folder,
            mapOf(id to "$folder.mkv") + companions,emptySet(),null,false),officialWorkPolicy()) {}
    }
    private val first = plan("a","Alpha",1,companions=mapOf("s" to "Alpha (2016) {tmdb-1}.zh.srt"))
    private val second = plan("b","Beta",2)
    private val approval = WorkBatchTransfer.preview(listOf(first,second))
    private class Fake(var state:Inventory):Drive {
        val writes = mutableListOf<Step>()
        var lose = -1
        var failAuthorization = false
        override fun read() = state
        override fun authorize(step:Step) { check(!failAuthorization || step.id != "b") }
        override fun write(step:Step) {
            writes.add(step)
            if (writes.size == lose) return
            val old = state.rows.singleOrNull { it.id == step.id }
            val updated = old?.copy(parent=step.parent,name=step.name) ?: Entry(
                "new${writes.size}",step.parent,step.name,step.kind == Kind.CREATE)
            state = state.copy(rows=state.rows.filterNot { it == old }.toSet() + updated)
        }
    }
    @Test fun reviewedMissingCategoryBindsActualFidOnceForSinglePublication() {
        val pending = WorkBatchTransfer.PENDING_CATEGORY
        val base = Inventory(setOf(Entry("l","","Library",true),Entry("m","","Media",true),
            Entry("raw","l","Alpha",true),Entry("a","raw","Alpha.mkv",size=42)),true,setOf("l","m"))
        val virtual = base.copy(rows=base.rows+Entry(pending,"m","Movies",true),protectedRoots=base.protectedRoots+pending)
        val plan = WorkTransfer.preview(virtual,Review(Action.PUBLISH,"a","Alpha",
            mapOf("a" to "Alpha.mkv"),emptySet(),pending,true),officialWorkPolicy()) {}
        val approved = WorkBatchTransfer.preview(listOf(plan))
        fun drive(fake: Fake) = object: Drive by fake {
            override fun write(step: Step) {
                fake.write(step)
                if (step.kind == Kind.CREATE && step.parent == "m") {
                    fake.state.rows.singleOrNull { it.name == "Movies" && it.parent == "m" }?.let {
                        fake.state = fake.state.copy(protectedRoots=fake.state.protectedRoots+it.id)
                    }
                }
            }
        }
        val cancelled = Fake(base)
        assertNotNull(WorkBatchTransfer.execute(approved,drive(cancelled),false){false}.issue)
        assertTrue(cancelled.writes.isEmpty())
        val stale = Fake(base.copy(rows=base.rows+Entry("late","m","Movies",true),protectedRoots=base.protectedRoots+"late"))
        assertNotNull(WorkBatchTransfer.execute(approved,drive(stale),true){false}.issue)
        assertTrue(stale.writes.isEmpty())
        val lost = Fake(base).apply { lose=1 }
        val uncertain = WorkBatchTransfer.execute(approved,drive(lost),true){false}
        assertTrue(uncertain.uncertain)
        assertEquals(1,lost.writes.size)
        val fake = Fake(base)
        val result = WorkBatchTransfer.execute(approved,drive(fake),true){false}
        assertNull(result.issue)
        assertTrue(result.categoryCreated)
        assertEquals(1,fake.writes.count { it.kind == Kind.CREATE && it.parent == "m" })
        assertEquals("/Media/Movies/Alpha/Alpha.mkv",fake.state.path("a"))
    }

    @Test fun reviewedMissingTvRootPreservesWholeSeriesSeasonPath() {
        val pending = WorkBatchTransfer.PENDING_CATEGORY
        val base = Inventory(setOf(Entry("l","","Library",true),Entry("m","","Media",true),
            Entry("show","l","Show",true),Entry("season","show","Season 01",true),
            Entry("ep","season","Show S01E01.mkv",size=42)),true,setOf("l","m"))
        val virtual = base.copy(rows=base.rows+Entry(pending,"m","TV Shows",true),protectedRoots=base.protectedRoots+pending)
        val review = Review(Action.PUBLISH,"ep","Show",mapOf("ep" to "Show S01E01.mkv"),emptySet(),pending,true)
        val plan = WorkTransfer.Plan(virtual,review,listOf(Step(Kind.TRANSFER,"show",pending,"Show")),emptySet(),"/Media/TV Shows/Show")
        val fake = Fake(base)
        val drive = object: Drive by fake {
            override fun write(step: Step) {
                fake.write(step)
                if (step.kind == Kind.CREATE) {
                    val root = fake.state.rows.single { it.parent == "m" && it.name == "TV Shows" }
                    fake.state = fake.state.copy(protectedRoots=fake.state.protectedRoots+root.id)
                }
            }
        }
        val result = WorkBatchTransfer.execute(WorkBatchTransfer.preview(listOf(plan)),drive,true){false}
        assertNull(result.issue)
        assertTrue(result.categoryCreated)
        assertEquals(listOf(Kind.CREATE,Kind.TRANSFER),fake.writes.map { it.kind })
        assertEquals("/Media/TV Shows/Show/Season 01/Show S01E01.mkv",fake.state.path("ep"))
        assertEquals(base.one("ep"),fake.state.one("ep"))
    }

    @Test fun sharedFolderTwoFrozenPlansUseOneVerifiedSequence() {
        val drive = Fake(initial)
        val result = WorkBatchTransfer.execute(approval,drive,true){false}
        assertNull(result.issue)
        assertFalse(result.uncertain)
        assertEquals(2,result.items.size)
        assertEquals(listOf(first.steps.size,second.steps.size),result.items.map { it.verified.size })
        assertEquals(first.finalPath + "/" + first.review.names.getValue("a"),drive.state.path("a"))
        assertEquals(second.finalPath + "/" + second.review.names.getValue("b"),drive.state.path("b"))
        assertEquals(first.finalPath + "/" + first.review.names.getValue("s"),drive.state.path("s"))
        assertEquals(initial.one("raw"),drive.state.one("raw"))
        assertEquals(initial.one("x"),drive.state.one("x"))
        assertEquals(2,drive.writes.count { it.kind == Kind.CREATE })
        assertTrue(drive.writes.none { it.id == "raw" || it.id == "x" })
    }
    @Test fun duplicateAndOverlappingReviewAreRejectedBeforeAnyWrite() {
        assertThrows(IllegalArgumentException::class.java) { WorkBatchTransfer.preview(listOf(first,first)) }
        val same = plan("b","Alpha",1)
        assertThrows(IllegalArgumentException::class.java) { WorkBatchTransfer.preview(listOf(first,same)) }
        val conflicting = plan("b","Beta",2,companions=mapOf("s" to "Other.srt"))
        assertThrows(IllegalArgumentException::class.java) { WorkBatchTransfer.preview(listOf(first,conflicting)) }
        val changed = initial.copy(rows=initial.rows + Entry("late","raw","late.txt",size=3))
        assertThrows(IllegalArgumentException::class.java) { WorkBatchTransfer.preview(listOf(first,plan("b","Beta",2,changed))) }
    }
    @Test fun preflightRefusalAndStaleStateDoNotWrite() {
        val drive = Fake(initial)
        assertNotNull(WorkBatchTransfer.execute(approval,drive,false){false}.issue)
        assertNotNull(WorkBatchTransfer.execute(approval,drive,true){true}.issue)
        drive.failAuthorization = true
        assertNotNull(WorkBatchTransfer.execute(approval,drive,true){false}.issue)
        drive.failAuthorization = false
        drive.state = initial.copy(rows=initial.rows + Entry("late","raw","late.txt",size=3))
        assertNotNull(WorkBatchTransfer.execute(approval,drive,true){false}.issue)
        assertTrue(drive.writes.isEmpty())
    }
    @Test fun cancellationAfterVerifiedFirstWorkStopsBeforeSecond() {
        val drive = Fake(initial)
        val result = WorkBatchTransfer.execute(approval,drive,true){ drive.writes.size >= first.steps.size }
        assertNotNull(result.issue)
        assertFalse(result.uncertain)
        assertEquals(first.steps.size,result.items.single().verified.size)
        assertEquals(first.steps.size,drive.writes.size)
        assertEquals(initial.one("b"),drive.state.one("b"))
        assertEquals(first.finalPath + "/" + first.review.names.getValue("a"),drive.state.path("a"))
    }
    @Test fun completedBatchCanBeReviewedAgainWithoutDuplicateWrites() {
        val drive = Fake(initial)
        assertNull(WorkBatchTransfer.execute(approval,drive,true){false}.issue)
        val previous = drive.writes.size
        val ready = listOf(first,second).map { prior ->
            WorkTransfer.preview(drive.state,prior.review.copy(dedicated=true),officialWorkPolicy()) {}
        }
        assertTrue(ready.all { it.steps.isEmpty() })
        val result = WorkBatchTransfer.execute(WorkBatchTransfer.preview(ready),drive,true){false}
        assertNull(result.issue)
        assertTrue(result.items.all { it.verified.isEmpty() })
        assertEquals(previous,drive.writes.size)
    }
    @Test fun unexpectedChangeAfterFirstVerifiedWorkIsNotAcceptedAsNewApproval() {
        val fake = Fake(initial)
        var inserted = false
        val drive = object: Drive by fake {
            override fun authorize(step:Step) {
                fake.authorize(step)
                if (fake.writes.size == first.steps.size && !inserted) {
                    inserted = true
                    fake.state = fake.state.copy(rows=fake.state.rows+Entry("late","raw","late.txt",size=3))
                }
            }
        }
        val result = WorkBatchTransfer.execute(approval,drive,true){false}
        assertNotNull(result.issue)
        assertFalse(result.uncertain)
        assertEquals(first.steps.size,fake.writes.size)
        assertEquals(first.steps.size,result.items[0].verified.size)
        assertEquals(initial.one("b"),fake.state.one("b"))
    }
    @Test fun uncertainSecondWorkDoesNotRetryOrDiscardFirstResult() {
        val drive = Fake(initial).apply { lose=first.steps.size+1 }
        val result = WorkBatchTransfer.execute(approval,drive,true){false}
        assertNotNull(result.issue)
        assertTrue(result.uncertain)
        assertEquals(2,result.items.size)
        assertEquals(first.steps.size,result.items[0].verified.size)
        assertTrue(result.items[1].verified.isEmpty())
        assertEquals(first.steps.size+1,drive.writes.size)
        assertEquals(initial.one("b"),drive.state.one("b"))
        assertEquals(first.finalPath + "/" + first.review.names.getValue("a"),drive.state.path("a"))
    }
}
