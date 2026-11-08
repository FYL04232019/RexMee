package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class MediaCompanionInspectorTest {
    private fun file(name: String, id: String = name, parent: String = "film"): ScannedCloudItem =
        ScannedCloudItem("Media", id, parent, "/Media/Movies/Example (2024)/" + name,
            name, false, 100L)

    private fun folder(name: String): ScannedCloudItem =
        ScannedCloudItem("Media", "folder-" + name, "film",
            "/Media/Movies/Example (2024)/" + name, name, true, null)

    private fun snapshot(vararg rows: ScannedCloudItem): ScannedArea =
        ScannedArea("Media", "media-root", rows.toList(), true, "OK")

    @Test fun singleMovieRecognizesAllSupportedFamilies() {
        val video = file("Example (2024).mkv")
        val area = snapshot(video, file("Example (2024).zh-Hans.forced.srt"),
            file("Example (2024).en.mka"), file("Example (2024).nfo"),
            file("poster.jpg"), file("fanart.jpg"), file("screenshot2.png"),
            file("Example (2024).idx"), file("Example (2024).sub"), folder("Extras"))
        val report = MediaCompanionInspector.inspect(area, video)
        assertEquals(9, report.paths.size)
        assertFalse(report.safeForSingleVideoWrite)
        assertTrue(report.links.all { it.state == MediaCompanionState.MATCHED })
        assertEquals(1, report.sameFolderVideos)
        val types = report.links.map { it.kind }.toSet()
        assertTrue(types.containsAll(setOf(MediaCompanionKind.SUBTITLE,
            MediaCompanionKind.AUDIO, MediaCompanionKind.ARTWORK,
            MediaCompanionKind.SCREENSHOT, MediaCompanionKind.METADATA,
            MediaCompanionKind.FOLDER)))
    }

    @Test fun multiversionKeepsSpecificSidecarAndFlagsSharedArtwork() {
        val v4k = file("Example (2024).2160p.mkv", "v4k")
        val vhd = file("Example (2024).1080p.mkv", "vhd")
        val specific = file("Example (2024).2160p.en.srt")
        val generic = file("poster.jpg")
        val shared = file("Example (2024).zh.srt")
        val orphan = file("unexplained.srt")
        val area = snapshot(v4k, vhd, specific, generic, shared, orphan)
        val summary = MediaCompanionInspector.summarize(area)
        assertTrue(summary.complete)
        assertEquals(2, summary.videos)
        assertEquals(1, summary.matched)
        assertEquals(2, summary.ambiguous)
        assertEquals(1, summary.unassigned)
        val review = MediaCompanionInspector.inspect(area, v4k)
        assertTrue(review.paths.contains(specific.path))
        assertTrue(review.links.any { it.path == generic.path &&
            it.state == MediaCompanionState.AMBIGUOUS })
        assertFalse(review.safeForSingleVideoWrite)
        assertFalse(MediaCompanionInspector.inspect(area, vhd).safeForSingleVideoWrite)
    }

    @Test fun invalidScansStaleItemsAndMultiDiscNeverAuthorizeMove() {
        val video = file("Example (2024).CD1.mkv")
        val full = snapshot(video)
        assertFalse(MediaCompanionInspector.inspect(full, video).safeForSingleVideoWrite)
        assertFalse(MediaCompanionInspector.inspect(full.copy(complete = false), video)
            .safeForSingleVideoWrite)
        assertFalse(MediaCompanionInspector.summarize(full.copy(rootFid = null)).complete)
        assertFalse(MediaCompanionInspector.inspect(full, file("other.mkv"))
            .safeForSingleVideoWrite)
        assertFalse(MediaCompanionInspector.inspect(snapshot(video, video), video)
            .safeForSingleVideoWrite)
    }

    @Test fun trailerAndMultipleVersionsCannotBeMovedAlone() {
        val primary = file("Example (2024).mkv", "primary")
        val trailer = file("Example (2024)-trailer.mp4", "trailer")
        val variant = file("Example (2024).2160p.mkv", "variant")
        val area = snapshot(primary, trailer, variant)
        assertFalse(MediaCompanionInspector.inspect(area, trailer).safeForSingleVideoWrite)
        assertFalse(MediaCompanionInspector.inspect(area, primary).safeForSingleVideoWrite)
        assertFalse(MediaCompanionInspector.inspect(area, variant).safeForSingleVideoWrite)
        assertEquals(1, MediaCompanionInspector.summarize(area).multiVersionGroups)
    }

    @Test fun noSidecarsRemainEligibleAndOrphansStayUnassigned() {
        val video = file("Example (2024).mkv")
        assertTrue(MediaCompanionInspector.inspect(snapshot(video), video).safeForSingleVideoWrite)
        val orphan = file("mystery.ass")
        val report = MediaCompanionInspector.inspect(snapshot(video, orphan), video)
        assertFalse(report.safeForSingleVideoWrite)
        assertEquals(MediaCompanionState.UNASSIGNED, report.links.single().state)
        val none = MediaCompanionInspector.summarize(snapshot(orphan))
        assertEquals(0, none.videos)
        assertEquals(1, none.unassigned)
    }
}
