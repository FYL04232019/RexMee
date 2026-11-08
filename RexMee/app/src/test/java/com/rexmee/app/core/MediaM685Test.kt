package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class MediaM685Test {
    private fun file(name: String, folder: Boolean = false): ScannedCloudItem =
        ScannedCloudItem("Media", name, "work", "/Media/Movies/Source/" + name,
            name, folder, if (folder) null else 123L)

    @Test fun unrelatedNamesAndWrongYearsUseConfirmedIdentity() {
        val result = MediaScrapeNaming.propose("random.file.2020.1080p.mkv",
            "The Bride!", 2026, 1159831)
        assertEquals("The Bride! (2026) {tmdb-1159831}", result.folder)
        assertTrue(result.filename.startsWith(result.folder))
        assertTrue(result.filename.contains("1080p"))
        assertEquals("random.file.2020.1080p.mkv", result.originalFilename)
        val yearless = MediaScrapeNaming.propose("weird-untitled.mkv",
            "Correct Film", 2024, 99)
        assertTrue(yearless.filename.contains("Correct Film (2024) {tmdb-99}"))
        val hints = MediaOrganizeFallback.searchHints("strange.movie.mkv", "/Media/Movies")
        assertEquals(0, hints.year)
        assertTrue(hints.queries.isNotEmpty())
    }

    @Test fun companionsNeverVetoVideoAndCanBeAudited() {
        val video = file("Movie (2024).mkv")
        val subtitle = file("Movie (2024).zh.srt")
        val nfo = file("movie.nfo")
        val unknown = file("unidentified.txt")
        val area = ScannedArea("Media", "root",
            listOf(video, subtitle, nfo, unknown), true, "OK")
        val candidates = MediaSidecarPlanner.candidates(area, video)
        assertTrue(candidates.first { it.source == subtitle }.suggested)
        assertTrue(candidates.first { it.source == nfo }.suggested)
        assertFalse(candidates.first { it.source == unknown }.suggested)
        val name = MediaSidecarPlanner.targetName("Movie (2024) {tmdb-1}.mkv",
            candidates.first { it.source == subtitle })
        assertTrue(name.endsWith(".zh.srt"))
    }

    @Test fun nfoContainsRealIdEscapesTextAndNeverInventsArt() {
        val metadata = TmdbMovieMetadata(1159831, "A & B", "Original",
            "One <two>", 2026, "2026-01-01", 7.5, 105, "Tag",
            listOf("Drama"), listOf("Director"), listOf("Actor"), "tt1234567",
            null, null)
        val noArt = TmdbMovieScraper.movieNfo(metadata, "A & B", 2026, null, null)
        assertTrue(noArt.contains("tmdb"))
        assertTrue(noArt.contains("1159831"))
        assertTrue(noArt.contains("A &amp; B"))
        assertTrue(noArt.contains("One &lt;two&gt;"))
        assertFalse(noArt.contains("<thumb aspect"))
        val art = TmdbMovieScraper.movieNfo(metadata, "A & B", 2026,
            "poster.png", "fanart.webp")
        assertTrue(art.contains("poster.png"))
        assertTrue(art.contains("fanart.webp"))
    }
}
