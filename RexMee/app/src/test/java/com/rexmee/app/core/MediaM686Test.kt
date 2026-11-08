package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class MediaM686Test {
    private fun propose(source: String, title: String = "Film",
                        year: Int = 2024, id: Int = 99) =
        MediaScrapeNaming.propose(source, title, year, id)

    @Test fun preservesAudioReleaseGroupAndUnknownSuffix() {
        val result = propose(
            "哭泣的男人.No.Tears.For.The.Dead.2014.BluRay.720p.x264.AC3-CMCT.mkv",
            "哭泣的男人", 2014, 265851)
        assertEquals(
            "哭泣的男人 (2014) {tmdb-265851} - BluRay.720p.x264.AC3-CMCT.mkv",
            result.filename)
        assertEquals("BluRay.720p.x264.AC3-CMCT", result.versionLabel)
        assertEquals(result.filename,
            propose(result.filename, "哭泣的男人", 2014, 265851).filename)
    }

    @Test fun unknownAudioAndGroupSurviveRecognizedNormalization() {
        val result = propose("Film.2024.Blu-ray.1080p.EAC3.Atmos.7.1-FRDS.mkv")
        assertEquals(
            "Film (2024) {tmdb-99} - BluRay.1080p.EAC3.Atmos.7.1-FRDS.mkv",
            result.filename)
        val dts = propose("Film.2024.WEB-DL.2160p.DTS-HD.MA.5.1-TEAM.mkv")
        assertEquals(
            "Film (2024) {tmdb-99} - WEB-DL.2160p.DTS-HD.MA.5.1-TEAM.mkv",
            dts.filename)
        assertEquals(dts.filename, propose(dts.filename).filename)
    }

    @Test fun mismatchedYearUsesConfirmedIdentityButNeverLosesSuffix() {
        val result = propose("Other.Title.2020.WEBRip.1080p.AAC-Group.mkv")
        assertEquals(
            "Film (2024) {tmdb-99} - WEBRip.1080p.AAC-Group.mkv",
            result.filename)
        assertTrue(result.reviewNotes.any { it.contains("年份") })
    }

    @Test fun ambiguousYearlessSourceIsPreservedForReview() {
        val result = propose("unknown.AC3-CMCT.mkv")
        assertEquals(
            "Film (2024) {tmdb-99} - unknown.AC3-CMCT.mkv",
            result.filename)
        assertTrue(result.reviewNotes.isNotEmpty())
        assertEquals(result.filename, propose(result.filename).filename)
        assertEquals("Film (2024) {tmdb-99}.mkv",
            propose("Film.mkv").filename)
    }

    @Test fun editionAndMultidiscAreStable() {
        val result = propose("Film.2024.Extended.Cut.1080p.AC3-CMCT.mkv")
        assertTrue(result.filename.contains("{edition-Extended.Cut}"))
        assertTrue(result.filename.contains("AC3-CMCT"))
        assertEquals(result.filename, propose(result.filename).filename)
        val disc = propose("CD1.Film.2024.BluRay.AAC-GROUP.mkv")
        assertTrue(disc.filename.contains("CD1"))
        assertTrue(disc.filename.contains("AAC-GROUP"))
    }

    @Test fun noSilentTruncationAndNoUnsafeSuffix() {
        try {
            propose("Film.2024." + "UnknownReleaseToken".repeat(20) + ".mkv")
            fail("Expected explicit overlength rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("禁止静默截断"))
        }
        try {
            propose("Film.2024.WEB-DL:corrupt.mkv")
            fail("Expected invalid character rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("非法字符"))
        }
    }
}
