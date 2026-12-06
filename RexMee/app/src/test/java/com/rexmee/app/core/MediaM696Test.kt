package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

/** Pure Kotlin ranking tests: candidate display limits must never veto business work. */
class MediaM696Test {
    private fun choice(n: Int, language: String?): TmdbArtworkChoice =
        TmdbArtworkChoice("/poster" + n + ".jpg", language, 600, 900, n, n / 10.0)

    @Test fun displayLimitsEachKindToFifteenButSourceRemainsUntouched() {
        val candidates = (1..40).map { choice(it, "en") }
        val set = TmdbArtworkGallery(candidates, candidates)
        assertEquals(40, set.posters.size)
        assertEquals(15, set.visible(false, "en", "ko").size)
        assertEquals(15, set.visible(false, "zh-CN", "ko").size)
        assertEquals(15, set.visible(true, "en", "ko").size)
        assertEquals(40, set.backdrops.size)
    }

    @Test fun selectedLanguageBeforeOriginalAndEnglish() {
        val set = TmdbArtworkGallery(listOf(choice(1, "en"), choice(2, "ko"),
            choice(3, "zh"), choice(4, null)), emptyList())
        val sorted = set.visible(false, "zh-CN", "ko")
        assertEquals("zh", sorted.first().language)
        assertEquals("ko", sorted[1].language)
        assertEquals("en", sorted[2].language)
        assertNull(sorted[3].language)
    }

    @Test fun textlessBackdropFirstAndOriginalLanguageNext() {
        val set = TmdbArtworkGallery(emptyList(),
            listOf(choice(1, "en"), choice(2, "ko"), choice(3, null)))
        val sorted = set.visible(true, "original", "ko")
        assertNull(sorted[0].language)
        assertEquals("ko", sorted[1].language)
        assertEquals("en", sorted[2].language)
        assertEquals(3, sorted.size)
    }
}
