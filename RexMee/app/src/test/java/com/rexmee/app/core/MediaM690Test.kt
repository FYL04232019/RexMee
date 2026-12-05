package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

/** M6-90: regression for Android ICU's strict literal brace parser. */
class MediaM690Test {
    @Test fun editionTagDoesNotCrashInitializerAndRemainsStable() {
        val first = SignedMovieNamingFixture.propose(
            "Film.2024.{edition-Extended-Cut}.BluRay.1080p.AC3-CMCT.mkv",
            "Film", 2024, 99)
        assertEquals(
            "Film (2024) {tmdb-99} {edition-Extended-Cut} - BluRay.1080p.AC3-CMCT.mkv",
            first.filename)
        assertEquals(first.filename,
            SignedMovieNamingFixture.propose(first.filename, "Film", 2024, 99).filename)
    }

    @Test fun noEditionTagStillPreservesReleaseSuffix() {
        val first = SignedMovieNamingFixture.propose(
            "Film.2024.WEB-DL.2160p.x265.EAC3-Group.mkv", "Film", 2024, 99)
        assertEquals(
            "Film (2024) {tmdb-99} - WEB-DL.2160p.x265.EAC3-Group.mkv",
            first.filename)
    }

    @Test fun namedEditionIsPromotedWithoutDroppingCodecOrGroup() {
        val first = SignedMovieNamingFixture.propose(
            "Film.2024.Extended.Cut.1080p.AC3-CMCT.mkv", "Film", 2024, 99)
        assertTrue(first.filename.contains("{edition-Extended.Cut}"))
        assertTrue(first.filename.contains("AC3-CMCT"))
        assertEquals(first.filename,
            SignedMovieNamingFixture.propose(first.filename, "Film", 2024, 99).filename)
    }
}
