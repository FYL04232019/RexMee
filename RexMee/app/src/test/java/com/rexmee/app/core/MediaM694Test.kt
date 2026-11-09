package com.rexmee.app.core
import org.junit.Assert.*
import org.junit.Test

/** M6-95 keeps canonical movie eligibility without M6-94 payload business veto. */
class MediaM694Test {
    @Test fun movieVideoWithReleaseTagRemainsEligible() {
        val folder = "Example Movie (2016) {tmdb-42}"
        assertTrue(MediaDirectoryRules.movieWorkFolder("/Media/Movies/" + folder))
        assertTrue(MediaDirectoryRules.movieVideoMatchesFolder(
            "Example Movie (2016) {tmdb-42} - BluRay.mkv", folder))
    }
    @Test fun sidecarsAreNotVideoFiles() {
        assertTrue(MediaDirectoryRules.video("Film.mkv"))
        assertFalse(MediaDirectoryRules.video("poster.jpg"))
        assertFalse(MediaDirectoryRules.video("movie.nfo"))
    }
}
