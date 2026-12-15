package com.rexmee.app.core

import com.rexmee.app.core.extensions.ExtensionMediaEngine
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.*
import org.junit.Test

class MediaAutoMovieQueryTest {
    private val filename =
        "碟中谍2.Mission.Impossible.2.2000.1080p.BluRay.x265.10bit.2Audio.mkv"

    private val rules: String by lazy {
        val archive = File("../publisher-inputs/MediaIntelligence/1.2.0/unsigned.zip")
        ZipFile(archive).use { zip ->
            zip.getInputStream(zip.getEntry("rules/filename.json")).bufferedReader().use { it.readText() }
        }
    }

    private fun analyze(name: String) = ExtensionMediaEngine.run(
        name, rules, "org.rexmee.media-intelligence", "1.2.0", ExtensionMediaEngine.SUGGEST
    )

    @Test fun mixedScriptKeepsSequelWithCorrectTitle() {
        val hints = MediaAutoMovieQuery.fromPlugin(analyze(filename))
        assertNotNull(hints)
        assertEquals(2000, hints!!.year)
        assertEquals("碟中谍2", hints.primaryTitle)
        assertTrue(hints.queries.contains("Mission Impossible 2"))
        assertFalse(hints.queries.any { it.startsWith("2 Mission") })
    }

    @Test fun romanSequelAndArabicDigitsRankAsSameMovie() {
        val hints = MediaAutoMovieQuery.fromPlugin(analyze(filename))!!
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

    @Test fun pluginSuppliesMainQueryAndPreservesSequel() {
        val hints = requireNotNull(MediaAutoMovieQuery.fromPlugin(
            analyze("Zootopia.2.2025.2160p.x265.10bit.DDP5.1.English.Cantonese.Taiwanes.CHS.ENG.mp4")))
        assertEquals(listOf("Zootopia 2"), hints.queries)
        assertEquals(2025, hints.year)
    }

    @Test fun pluginRecognizesReleaseLabelAndProducesBothTitles() {
        val hints = requireNotNull(MediaAutoMovieQuery.fromPlugin(
            analyze("[x265 高码]红海龟.La tortue rouge.2016.BluRay.1080P.H265.10bit.mp4")))
        assertEquals(listOf("红海龟", "La tortue rouge"), hints.queries)
        assertEquals(2016, hints.year)
    }

    @Test fun pluginDoesNotStripAnUnknownBracketLabel() {
        val hints = requireNotNull(MediaAutoMovieQuery.fromPlugin(
            analyze("[REC].2007.1080p.mkv")))
        assertEquals(listOf("[REC]"), hints.queries)
        assertEquals(2007, hints.year)
    }

    @Test fun pluginYearIsUsedRatherThanAReasonableLookingLateTag() {
        val hints = requireNotNull(MediaAutoMovieQuery.fromPlugin(
            analyze("Avatar.2009.2160p.2023.REMUX.mkv")))
        assertEquals(listOf("Avatar"), hints.queries)
        assertEquals(2009, hints.year)
    }

    @Test fun noFakeIdentityWhenPluginDoesNotFindAYear() {
        assertEquals(0, MediaAutoMovieQuery.fromPlugin(analyze("红海龟.La.tortue.rouge.1080p.mkv"))!!.year)
    }

}
