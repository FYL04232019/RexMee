package com.rexmee.app.core.extensions

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class MediaIntelligenceReleaseRulesTest {
    private fun rules(): String {
        var dir: Path? = Paths.get("").toAbsolutePath()
        while (dir != null) {
            val candidate = dir.resolve("plugins/media-intelligence/rules/filename.json")
            if (Files.isRegularFile(candidate)) return String(Files.readAllBytes(candidate), Charsets.UTF_8)
            dir = dir.parent
        }
        error("production media rules source missing from checkout")
    }

    @Test fun actualCandidateRulesParseReleaseTagsWithoutStreamClaims() {
        val name = "Avatar.2009.2160p.WEB-DL.HEVC.DDP5.1.Atmos.WEIRD-NTb.mkv"
        val analyzed = ExtensionMediaEngine.run(name, rules(), "org.rexmee.media-rules",
            "1.0.0", ExtensionMediaEngine.PARSE)
        assertEquals("filename", analyzed.evidence)
        assertEquals("2160p", analyzed.fields()["resolution"])
        assertEquals("WEB-DL", analyzed.fields()["source"])
        assertEquals("H.265", analyzed.fields()["videoCodec"])
        assertEquals("Atmos", analyzed.fields()["spatialAudio"])
        assertEquals("NTb", analyzed.fields()["releaseGroup"])
        assertTrue(analyzed.unknownTokens.any { it.original == "WEIRD" })
        assertEquals(name, analyzed.originalName)
    }

    @Test fun candidateSuggestionPreservesUnknownSuffixAndUnrecognizedYear() {
        val name = "The.Matrix.1999.1080p.WEBRip.x264.UNKNOWN-Group.mkv"
        val suggested = ExtensionMediaEngine.run(name, rules(), "org.rexmee.media-rules",
            "1.0.0", ExtensionMediaEngine.SUGGEST)
        assertEquals("The.Matrix.1999.1080p.WEBRip.H.264.UNKNOWN-Group.mkv", suggested.suggestedName)
        assertTrue(suggested.suggestedName!!.contains("UNKNOWN-Group"))
        val uncertain = "No.Year.HEVC.WEB-DL.mkv"
        assertEquals(uncertain, ExtensionMediaEngine.run(uncertain, rules(),
            "org.rexmee.media-rules", "1.0.0", ExtensionMediaEngine.SUGGEST).suggestedName)
    }
}
