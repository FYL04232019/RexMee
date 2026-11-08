package com.rexmee.app.core

import java.util.Locale

/** Provides a reviewable TMDB query when the original year-specific inference fails. */
internal object MediaOrganizeFallback {
    private val generic = setOf("movie", "movies", "media", "videos", "films", "tv shows")
    private val noise = Regex("(?i)(?:4320p|2160p|1080p|720p|480p|web[- .]?dl|webrip|bluray|bdrip|hdr10|remux|x264|x265|h264|h265|hevc|av1|aac|dts|mkv|mp4)")
    fun searchHints(filename: String, parentPath: String): AutoMovieSearchHints {
        val stem = filename.substringBeforeLast('.', filename)
        val basename = stem.replace(Regex("\\{tmdb-\\d+\\}|\\[tmdbid-\\d+\\]", RegexOption.IGNORE_CASE), " ")
            .replace(noise, " ").replace(Regex("[._]+"), " ")
            .replace(Regex("\\s+"), " ").trim(' ', '-', '(', ')')
        val parent = parentPath.substringAfterLast('/').replace(Regex("[._]+"), " ")
            .replace(Regex("\\s+"), " ").trim()
        val candidates = linkedSetOf<String>()
        for (value in listOf(basename, parent)) {
            val cleaned = value.take(130).trim()
            if (cleaned.isNotBlank() && cleaned.lowercase(Locale.ROOT) !in generic &&
                cleaned.any { it.isLetter() }) candidates.add(cleaned)
        }
        // No invented release year: 0 means the existing scorer gives no year bonus.
        val query = candidates.firstOrNull() ?: stem.take(130)
        return AutoMovieSearchHints(0, query, candidates.toList().ifEmpty { listOf(query) },
            filename)
    }
}
