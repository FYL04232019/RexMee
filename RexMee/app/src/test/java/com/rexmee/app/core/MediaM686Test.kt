package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class MediaM686Test {
    private fun checkName(source: String, suffix: String, title: String = "Film"): ScrapeReadyMovieName {
        fun plan(name: String) = SignedMovieNamingFixture.propose(name, title, 2024, 99)
        val result = plan(source)
        val folder = "$title (2024) {tmdb-99}"
        val ext = source.substringAfterLast('.').lowercase()
        assertEquals(folder, result.folder)
        assertEquals(folder + (if (suffix.isEmpty()) "" else " - $suffix") + ".$ext", result.filename)
        assertEquals(suffix, result.reviewParameters.joinToString(".") { it.value.replace("、", ".") })
        assertEquals(result.reviewParameters.distinctBy { it.field }, result.reviewParameters)
        val again = plan(result.filename)
        assertEquals(result.filename, again.filename)
        assertEquals(result.reviewParameters, again.reviewParameters)
        return result
    }

    @Test fun examples() {
        val first = checkName("大话西游之月光宝盒.1080p.BluRay.Remux.AVC.DTS-HD.MA.6.1.MKV",
            "BluRay-REMUX.1080p.H264.DTS-HD-MA6.1", "大话西游之月光宝盒")
        assertEquals(listOf("source","resolution","videoCodec","audio"), first.reviewParameters.map { it.field })
        val second = checkName("庇护之地.HD2160P.X265.10Bit.AC3.DDP5.1.Mandarin&English.CHS-ENG.MP4",
            "2160p.x265.10bit.AC3.DDP5.1", "庇护之地")
        assertEquals(MovieNamingReviewParameter("audio","AC3、DDP5.1"), second.reviewParameters.last())
    }

    @Test fun adjacentModifiersOnly() {
        checkName("DDP5.1-Atmos.AC3.mkv","DDP5.1-Atmos.AC3")
        checkName("AC3.DDP5.1-Atmos.mkv","AC3.DDP5.1-Atmos")
        checkName("Atmos.AC3.DDP5.1.Unknown.Atmos.mkv","AC3.DDP5.1")
        checkName("ddp5.1.AC3.ddp5.1-atmos.mkv","DDP5.1.AC3.DDP5.1-Atmos")
    }

    @Test fun canonicalRowsOnly() {
        checkName("DD.ac-3.AC3.DD.5.1.AC35.1.AC-3-5.1.DD7.1.4.mkv","AC3.AC35.1.AC37.1.4")
        checkName("HDR10.10Bit.1080I.avc.H.264.x264.hevc.x265.4K.HD2160p.WEB-DL.mkv",
            "WEB-DL.1080i.2160p.H264.x264.H265.x265.10bit.HDR10")
        checkName("Film.2024.Extended.Cut.CD1.CHS-ENG.REPACK-CMCT.mkv","")
        checkName("Film.2024.unknown.AC3-CMCT.mkv","AC3")
        checkName("红海龟.2016.BluRay.1080P.H265.10bit.无台词.mp4","BluRay.1080p.H265.10bit","红海龟")
        checkName("红猪.1992.H265.1080P.国粤日英韩五语.mp4","1080p.H265","红猪")
        checkName("辉夜姬物语.2013.BluRay.1080P.H265.10bit.国粤日三语.中日特效字幕.mkv",
            "BluRay.1080p.H265.10bit","辉夜姬物语")
        checkName("Film.2024.WEB-DL.2160p.DTS-HD.MA.5.1-TEAM.mkv","WEB-DL.2160p.DTS-HD-MA5.1")
        checkName("unknown.AC3-CMCT.mkv","AC3")
        checkName("Film." + "UnknownReleaseToken".repeat(20) + ".mkv","")
    }

    @Test fun rejectOverlongRecognizedOutput() {
        val values = listOf("DDP","AAC","DTS","FLAC","TrueHD","PCM").flatMap { codec ->
            listOf("1.0","2.0","5.1","6.1","7.1","7.1.4").map { codec + it + "-Atmos" }
        }
        assertThrows(IllegalArgumentException::class.java) {
            SignedMovieNamingFixture.propose(values.joinToString(".") + ".mkv","Film",2024,99)
        }
    }
}

internal object SignedMovieNamingFixture {
    private val rules by lazy {
        java.util.zip.ZipFile("../../plugins/metadata/MediaIntelligence.rxp").use { archive ->
            archive.getInputStream(archive.getEntry("rules/filename.json"))
                .bufferedReader().use { it.readText() }
        }
    }

    fun propose(source: String, title: String, year: Int, tmdbId: Int): ScrapeReadyMovieName =
        com.rexmee.app.core.extensions.MovieNamingRuleEngine.plan(rules, source, title, year, tmdbId)
}
