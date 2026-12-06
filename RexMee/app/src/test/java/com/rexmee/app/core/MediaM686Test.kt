package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class MediaM686Test {
    @Test fun redTurtleAndPorcoRossoKeepTheApprovedNameFormat() {
        val turtle = SignedMovieNamingFixture.propose(
            "[x265 高码]红海龟.La.tortue.rouge.2016.BluRay.1080P.H265.10bit.无台词.mp4",
            "红海龟", 2016, 337703)
        assertEquals("红海龟 (2016) {tmdb-337703}", turtle.folder)
        assertEquals("红海龟 (2016) {tmdb-337703} - BluRay.1080P.H265.10bit.无台词.mp4", turtle.filename)
        val pig = SignedMovieNamingFixture.propose(
            "[x265 高码]红猪.1992.H265.1080P.国粤日英韩五语.mp4", "红猪", 1992, 11621)
        assertEquals("红猪 (1992) {tmdb-11621} - H265.1080P.国粤日英韩五语.mp4", pig.filename)
    }

    private fun propose(source: String, title: String = "Film",
                        year: Int = 2024, id: Int = 99) =
        SignedMovieNamingFixture.propose(source, title, year, id)

    @Test fun currentSignedProfilePublishesOnlyTokensPresentInTheApprovedName() {
        val current = java.io.File("../../plugins/metadata/MediaIntelligence.rxp")
        val rules = java.util.zip.ZipFile(current).use { archive ->
            archive.getInputStream(archive.getEntry("rules/filename.json"))
                .bufferedReader().use { it.readText() }
        }
        val plan = com.rexmee.app.core.extensions.MovieNamingRuleEngine.plan(rules,
            "辉夜姬物语.2013.BluRay.1080P.H265.10bit.国粤日三语.中日特效字幕.mkv",
            "辉夜姬物语", 2013, 149871)
        assertEquals("辉夜姬物语 (2013) {tmdb-149871} - BluRay.1080P.H265.10bit.mkv", plan.filename)
        assertEquals(listOf(
            MovieNamingReviewParameter("source", "BluRay"),
            MovieNamingReviewParameter("resolution", "1080P"),
            MovieNamingReviewParameter("videoCodec", "H265"),
            MovieNamingReviewParameter("bitDepth", "10bit")
        ), plan.reviewParameters)
        assertEquals(listOf(MovieNamingReviewParameter("other", "unknown.AC3-CMCT")),
            propose("Film.2024.unknown.AC3-CMCT.mkv").reviewParameters)
    }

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

internal object SignedMovieNamingFixture {
    private val rules by lazy {
        val archivedProfile = java.io.File(
            "../tests/fixtures/plugins/MediaIntelligence/1.4.0/MediaIntelligence.rxp")
        java.util.zip.ZipFile(archivedProfile).use { archive ->
            archive.getInputStream(archive.getEntry("rules/filename.json"))
                .bufferedReader().use { it.readText() }
        }
    }

    fun propose(source: String, title: String, year: Int, tmdbId: Int): ScrapeReadyMovieName =
        com.rexmee.app.core.extensions.MovieNamingRuleEngine.plan(rules, source, title, year, tmdbId)
}
