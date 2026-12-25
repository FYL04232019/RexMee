package com.rexmee.app.core

import com.rexmee.app.core.plugins.HostDispatchError
import com.rexmee.app.core.plugins.HostDispatchException
import org.junit.Assert.*
import org.junit.Test

/** Fake read transport records actual requests; unrelated folders must never be opened. */
class ScopedOrganizeReadTest {
    private fun folder(id: String, name: String) =
        QuarkDriveEntry(id, name, true, null, null)
    private fun file(id: String, name: String) =
        QuarkDriveEntry(id, name, false, 42L, null)
    private fun ok(vararg entries: QuarkDriveEntry) =
        QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ, entries.toList(), entries.size)

    @Test fun recursiveScanUsesTheInjectedReaderAtEachLevel() {
        val calls = mutableListOf<String>()
        val result = QuarkDualLibraryScanner.scanSelected(ScanScope.BOTH, null, null, { false }, {},
            reader = { fid, _, _, _ ->
                calls.add(fid)
                when (fid) {
                    "0" -> ok(folder("library", "Library"), folder("media", "Media"))
                    "library" -> ok(folder("inbox", "Inbox"))
                    "inbox" -> ok(file("input", "Input.mkv"))
                    "media" -> ok(file("output", "Output.mkv"))
                    else -> error("Unexpected folder " + fid)
                }
            })
        assertTrue(result.library.complete)
        assertTrue(result.media.complete)
        assertEquals(listOf("0", "library", "inbox", "media"), calls)
    }

    @Test fun disabledPluginLeavesNoBrowsableCacheOrSubstituteRead() {
        val pager = QuarkOrganizePager("Library")
        var enabled = true
        val reader: (String, Int, String?, String?) -> QuarkDrivePage = { fid, _, _, _ ->
            if (!enabled) throw HostDispatchException(HostDispatchError.NOT_ENABLED, "夸克网盘插件已停用")
            if (fid == "0") ok(folder("library", "Library"))
            else ok(file("input", "Input.mkv"))
        }
        assertTrue(pager.load("/Library", null, null, { false }, reader = reader).complete)
        enabled = false
        val listing = pager.load("/Library", null, null, { false }, refresh = true, reader = reader)
        assertEquals("夸克网盘插件已停用", listing.message)
        assertTrue(listing.entries.isEmpty())
        assertFalse(pager.cached("/Library"))
        val scan = QuarkDualLibraryScanner.scanSelected(ScanScope.BOTH, null, null, { false }, {},
            reader = reader)
        assertEquals("夸克网盘插件已停用", scan.library.message)
        assertEquals("夸克网盘插件已停用", scan.media.message)
        assertFalse(scan.library.complete)
        assertFalse(scan.media.complete)
    }

    @Test fun openAreaThenKnownFidDirectoryDoesNotTraverseSiblings() {
        val calls = mutableListOf<Pair<String, Int>>()
        val reader: (String, Int, String?, String?) -> QuarkDrivePage = { fid, page, _, _ ->
            calls.add(fid to page)
            when (fid) {
                "0" -> ok(folder("library", "Library"), folder("media", "Media"))
                "media" -> ok(folder("movies", "Movies"), folder("unrelated", "Other"))
                "movies" -> ok(folder("work", "Film"))
                "work" -> ok(file("video", "Film.mkv"))
                else -> error("Unexpected GET " + fid)
            }
        }
        val pager = QuarkOrganizePager("Media")
        val root = pager.load("/Media", null, null, { false }, reader = reader)
        assertTrue(root.message, root.complete)
        assertFalse(root.recursive)
        assertEquals(setOf("/Media"), root.listedPaths)
        assertEquals(listOf("0" to 1, "media" to 1), calls)
        calls.clear()
        val movies = pager.load("/Media/Movies", null, null, { false }, reader = reader)
        assertTrue(movies.message, movies.complete)
        assertEquals(listOf("movies" to 1), calls)
        assertTrue(movies.listedPaths.contains("/Media"))
        calls.clear()
        val work = pager.load("/Media/Movies/Film", null, null, { false }, reader = reader)
        assertTrue(work.message, work.complete)
        assertEquals(listOf("work" to 1), calls)
        assertEquals("/Media/Movies/Film/Film.mkv",
            work.entries.single { it.fid == "video" }.path)
        assertFalse(MediaInventoryAuditor(com.rexmee.app.core.extensions.officialBusiness().directory).audit(work).complete)
    }

    @Test fun sharedPagerShowsFirstPageAndOnlyFetchesMoreOnDemand() {
        val calls = mutableListOf<Pair<String, Int>>()
        var failSecondPage = true
        val reader: (String, Int, String?, String?) -> QuarkDrivePage = { fid, page, _, _ ->
            calls.add(fid to page)
            when (fid) {
                "0" -> QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ,
                    listOf(folder("library", "Library")), 2, true)
                "library" -> if (page == 1)
                    QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ,
                        listOf(folder("inbox", "Inbox"), file("v1", "One.mkv")), 3, true)
                    else if (failSecondPage) QuarkDrivePage(QuarkWebReadStatus.NETWORK_FAILURE)
                    else ok(file("v2", "Two.mkv")).copy(total = 3)
                "inbox" -> ok(file("inside", "Inside.mkv"))
                else -> error("Unexpected GET " + fid)
            }
        }
        val pager = QuarkOrganizePager("Library")
        val first = pager.load("/Library", null, null, { false }, reader = reader)
        assertEquals(listOf("0" to 1, "library" to 1), calls)
        assertFalse(first.complete)
        assertTrue(first.browsedPaths.contains("/Library"))
        assertFalse(first.listedPaths.contains("/Library"))
        assertTrue(first.readable(first.entries.single { it.fid == "v1" }))
        assertTrue(pager.more("/Library"))
        val child = pager.load("/Library/Inbox", null, null, { false }, reader = reader)
        assertTrue(child.complete)
        assertEquals("inbox" to 1, calls.last())
        val count = calls.size
        assertTrue(pager.cached("/Library"))
        assertTrue(pager.snapshot("/Library").readable(first.entries.single { it.fid == "v1" }))
        assertEquals(count, calls.size) // Back navigation never fetches a page.
        val failed = pager.load("/Library", null, null, { false }, reader = reader)
        assertFalse(failed.complete)
        assertTrue(failed.message.contains("第 2 页"))
        assertTrue(failed.readable(first.entries.single { it.fid == "v1" }))
        assertTrue(pager.more("/Library"))
        failSecondPage = false
        val second = pager.load("/Library", null, null, { false }, reader = reader)
        assertTrue(second.complete)
        assertEquals(listOf("library" to 2, "library" to 2), calls.takeLast(2))
        assertTrue(second.entries.any { it.fid == "v2" })
        assertFalse(pager.more("/Library"))
    }

    @Test fun explicitSelectAllDrainsOnlyCurrentFolder() {
        val calls = mutableListOf<Pair<String, Int>>()
        val reader: (String, Int, String?, String?) -> QuarkDrivePage = { fid, page, _, _ ->
            calls.add(fid to page)
            when (fid) {
                "0" -> ok(folder("media", "Media"))
                "media" -> if (page == 1)
                    QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ,
                        listOf(folder("unrelated", "Other")), 2, true)
                    else ok(file("v2", "Two.mkv")).copy(total = 2)
                else -> error("Unexpected GET " + fid)
            }
        }
        val pager = QuarkOrganizePager("Media")
        val first = pager.load("/Media", null, null, { false }, reader = reader)
        assertFalse(first.complete)
        val all = pager.load("/Media", null, null, { false }, all = true, reader = reader)
        assertTrue(all.complete)
        assertEquals(listOf("0" to 1, "media" to 1, "media" to 2), calls)
    }

    @Test fun selectedSourceAndOptionalDestinationDoNotOpenUnrelatedFolders() {
        val calls = mutableListOf<String>()
        val reader: (String, Int, String?, String?) -> QuarkDrivePage = { fid, _, _, _ ->
            calls.add(fid)
            when (fid) {
                "0" -> ok(folder("media", "Media"), folder("library", "Library"))
                "media" -> ok(folder("source", "Inbox"), folder("movies", "Movies"),
                    folder("broken", "Unrelated"))
                "source" -> ok(file("video", "Film.mkv"), file("subtitle", "Film.srt"))
                "movies" -> ok(folder("existing", "Other Film"))
                else -> error("Unexpected GET " + fid)
            }
        }
        val result = QuarkDualLibraryScanner.scanPaths("Media", setOf("/Media/Inbox"),
            setOf("/Media/Movies/Film (2008) {tmdb-123}"), null, null, reader = reader)
        assertTrue(result.message, result.complete)
        assertFalse(result.recursive)
        assertEquals(setOf("0", "media", "source", "movies"), calls.toSet())
        assertEquals(calls.size, calls.distinct().size)
        assertTrue(result.entries.any { it.fid == "video" })
        assertTrue(result.entries.any { it.fid == "subtitle" })
    }

    @Test fun onlySelectedSubtreeIsRecursedAndNetworkFailureRetriesSamePage() {
        val calls = mutableListOf<Pair<String, Int>>()
        var retries = 0
        val reader: (String, Int, String?, String?) -> QuarkDrivePage = { fid, page, _, _ ->
            calls.add(fid to page)
            when (fid) {
                "0" -> ok(folder("media", "Media"))
                "media" -> ok(folder("selected", "Selected"), folder("unrelated", "Other"))
                "selected" -> if (page == 1)
                    QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ,
                        listOf(file("v1", "One.mkv")), 2, true)
                else if (retries++ == 0) QuarkDrivePage(QuarkWebReadStatus.NETWORK_FAILURE)
                else ok(file("v2", "Two.mkv")).copy(total = 2)
                else -> error("Unexpected GET " + fid)
            }
        }
        val result = QuarkDualLibraryScanner.scanPaths("Media", setOf("/Media"), emptySet(),
            null, null, reader = reader, descend = setOf("/Media/Selected"))
        assertTrue(result.message, result.complete)
        assertEquals(listOf("0" to 1, "media" to 1,
            "selected" to 1, "selected" to 2, "selected" to 2), calls)
        assertEquals(setOf("v1", "v2"), result.entries.filterNot { it.folder }.map { it.fid }.toSet())
    }

    @Test fun pairedTaskScopeCannotBeSubstitutedWithOrdinaryBrowseCache() {
        val source = ScannedCloudItem("Library", "video", "inbox",
            "/Library/Inbox/Film.mkv", "Film.mkv", false, 42L)
        val target = ScannedCloudItem("Media", "work", "movies",
            "/Media/Movies/Film", "Film", true, null)
        val library = ScannedArea("Library", "lib", listOf(source), true, "",
            recursive = false, listedPaths = setOf("/Library/Inbox"))
        val media = ScannedArea("Media", "media", listOf(target), true, "",
            recursive = false, listedPaths = setOf("/Media/Movies/Film"))
        assertFalse(DualScanResult(library, media).coversOperation(source, target))
        assertTrue(DualScanResult(library, media, operationScoped = true)
            .coversOperation(source, target))
        assertFalse(DualScanResult(library, media.copy(listedPaths = emptySet()),
            operationScoped = true).coversOperation(source, target))
        assertFalse(DualScanResult(library, media.copy(complete = false),
            operationScoped = true).coversOperation(source, target))
    }

    @Test fun actualUnreadableDirectoryIsReportedWithoutClaimingComplete() {
        val reader: (String, Int, String?, String?) -> QuarkDrivePage = { fid, _, _, _ ->
            when (fid) {
                "0" -> ok(folder("media", "Media"))
                "media" -> ok(folder("broken", "Broken"))
                "broken" -> QuarkDrivePage(QuarkWebReadStatus.NETWORK_FAILURE)
                else -> error("Unexpected GET " + fid)
            }
        }
        val result = QuarkDualLibraryScanner.scanPaths("Media", setOf("/Media/Broken"),
            emptySet(), null, null, reader = reader)
        assertFalse(result.complete)
        assertTrue(result.message.contains("/Media/Broken"))
        assertTrue(result.message.contains("第 1 页"))
        assertFalse(result.listedPaths.contains("/Media/Broken"))
    }
    @Test fun selectedTreePreviewUsesOnlyVerifiedDescendantsAndDeduplicates() {
        val calls = mutableListOf<String>()
        val reader: (String, Int, String?, String?) -> QuarkDrivePage = { fid, _, _, _ ->
            calls.add(fid)
            when (fid) {
                "0" -> ok(folder("media", "Media"))
                "media" -> ok(folder("movies", "Movies"), folder("other", "Other"),
                    file("explicit", "Explicit.mkv"), file("unselected", "Ignore.mkv"))
                "movies" -> ok(folder("work", "Work"), file("direct", "Direct.mkv"))
                "work" -> ok(file("film", "Film.mkv"), folder("deep", "Deep"), file("nfo", "movie.nfo"))
                "deep" -> ok(file("deepfilm", "Deep.mkv"))
                else -> error("Unexpected listing $fid")
            }
        }
        val area = QuarkDualLibraryScanner.scanPaths("Media", setOf("/Media", "/Media/Movies"),
            emptySet(), null, null, reader = reader, descend = setOf("/Media/Movies", "/Media/Movies/Work"),
            expectedDirectories = mapOf("/Media/Movies" to "movies", "/Media/Movies/Work" to "work"))
        assertTrue(area.message, area.complete)
        assertEquals(setOf("0", "media", "movies", "work", "deep"), calls.toSet())
        assertEquals(calls.size, calls.distinct().size)
        fun chosen(vararg ids: String) = ids.map { id -> area.entries.single { it.fid == id } }
        fun preview(vararg ids: String) = MediaAutoOrganize.selectedVideoFiles(area, chosen(*ids), com.rexmee.app.core.extensions.officialBusiness().directory::video).map { it.fid }.toSet()
        assertEquals(setOf("direct", "film", "deepfilm"), preview("movies", "work", "film"))
        assertEquals(setOf("direct", "film", "deepfilm", "explicit"), preview("movies", "explicit"))
        assertEquals(setOf("explicit"), preview("explicit"))
        assertEquals(setOf("film"), preview("film"))
        assertTrue(runCatching { MediaAutoOrganize.selectedVideoFiles(
            area.copy(listedPaths = area.listedPaths - "/Media/Movies/Work/Deep"), chosen("movies"), com.rexmee.app.core.extensions.officialBusiness().directory::video) }.isFailure)
        assertTrue(runCatching { MediaAutoOrganize.selectedVideoFiles(
            area.copy(complete = false), chosen("movies"), com.rexmee.app.core.extensions.officialBusiness().directory::video) }.isFailure)
        assertTrue(runCatching { MediaAutoOrganize.selectedVideoFiles(
            area, listOf(chosen("movies").single().copy(fid = "wrong")), com.rexmee.app.core.extensions.officialBusiness().directory::video) }.isFailure)
        calls.clear()
        val changed = QuarkDualLibraryScanner.scanPaths("Media", setOf("/Media/Movies"),
            emptySet(), null, null, reader = reader, descend = setOf("/Media/Movies"),
            expectedDirectories = mapOf("/Media/Movies" to "stale"))
        assertFalse(changed.complete)
        assertEquals(listOf("0", "media"), calls)
    }

}
