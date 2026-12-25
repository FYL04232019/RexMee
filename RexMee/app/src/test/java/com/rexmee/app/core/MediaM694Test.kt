package com.rexmee.app.core
import org.junit.Assert.*
import org.junit.Test

/** M6-95 keeps canonical movie eligibility without M6-94 payload business veto. */
class MediaM694Test {
    @Test fun movieVideoWithReleaseTagRemainsEligible() {
        val folder = "Example Movie (2016) {tmdb-42}"
        assertTrue(com.rexmee.app.core.extensions.officialBusiness().directory.movieWorkFolder("/Media/Movies/" + folder))
        assertTrue(com.rexmee.app.core.extensions.officialBusiness().directory.movieVideoMatchesFolder(
            "Example Movie (2016) {tmdb-42} - BluRay.mkv", folder))
    }
    @Test fun sidecarsAreNotVideoFiles() {
        assertTrue(com.rexmee.app.core.extensions.officialBusiness().directory.video("Film.mkv"))
        assertFalse(com.rexmee.app.core.extensions.officialBusiness().directory.video("poster.jpg"))
        assertFalse(com.rexmee.app.core.extensions.officialBusiness().directory.video("movie.nfo"))
    }
}
