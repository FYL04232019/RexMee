package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class MediaAutoMovieQueryTest {
    private val filename =
        "碟中谍2.Mission.Impossible.2.2000.1080p.BluRay.x265.10bit.2Audio.mkv"

    @Test fun mixedScriptKeepsSequelWithCorrectTitle() {
        val hints = MediaAutoMovieQuery.infer(filename, "/Media/Videos/Movies")
        assertNotNull(hints)
        assertEquals(2000, hints!!.year)
        assertEquals("碟中谍2", hints.primaryTitle)
        assertTrue(hints.queries.contains("Mission Impossible 2"))
        assertFalse(hints.queries.any { it.startsWith("2 Mission") })
    }

    @Test fun romanSequelAndArabicDigitsRankAsSameMovie() {
        val hints = MediaAutoMovieQuery.infer(filename, "/Media/Videos/Movies")!!
        val correct = DiscoveryTitle(955, "碟中谍2", "Mission: Impossible II",
            "", "2000", null, null, "movie")
        val original = DiscoveryTitle(954, "碟中谍", "Mission: Impossible",
            "", "1996", null, null, "movie")
        val third = DiscoveryTitle(956, "碟中谍3", "Mission: Impossible III",
            "", "2006", null, null, "movie")
        val ranked = MediaAutoMovieQuery.rank(listOf(original, third, correct, correct), hints)
        assertEquals(3, ranked.size)
        assertEquals(955, ranked.first().id)
        assertTrue(MediaAutoMovieQuery.isExact(correct, hints))
        assertTrue(MediaAutoMovieQuery.score(correct, hints) >
            MediaAutoMovieQuery.score(third, hints))
    }

    @Test fun noFakeIdentityWhenYearCannotBeInferred() {
        assertNull(MediaAutoMovieQuery.infer(
            "碟中谍2.Mission.Impossible.2.1080p.BluRay.mkv", "/Media"))
    }
}
