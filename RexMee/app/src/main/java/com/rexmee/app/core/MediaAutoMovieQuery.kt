package com.rexmee.app.core

import java.util.Locale

/**
 * Read-only, bounded filename / parent-folder name inference.
 * Never asserts movie identity: the user must still choose a TMDB candidate.
 */
data class AutoMovieSearchHints(
    val year: Int,
    val primaryTitle: String,
    val queries: List<String>,
    val sourceFilename: String
)

object MediaAutoMovieQuery {
    private val yearToken = Regex("(?<!\\d)(?:\\((19\\d{2}|20\\d{2})\\)|(19\\d{2}|20\\d{2}))(?!\\d)")
    private val dots = Regex("[._]+")
    private val blanks = Regex("\\s+")
    private val han = Regex("[\\p{IsHan}]+(?:[ ·\\-]*[\\p{IsHan}]+)*")
    private val reject = Regex("(?i)(?:^|[ ._\\-])(?:s\\d{1,2}e\\d{1,3}|trailer|sample|featurette|cd\\d|part\\d)(?:$|[ ._\\-])")
    private val genericFolder = setOf("media", "videos", "movies", "movie", "films",
        "animations", "anime movies", "anime", "cn", "jp", "us", "en", "tv shows", "season 01")
    private fun normalize(value: String): String = blanks.replace(
        dots.replace(value, " ").replace(Regex("[\\[\\]{}]"), " "), " "
    ).trim(' ', '.', '-', '(', ')')

    /** File name is treated as a search hint, never a source of TMDB certainty. */
    fun infer(filename: String, parentPath: String): AutoMovieSearchHints? {
        if (filename.length !in 8..260 || reject.containsMatchIn(filename)) return null
        if (!MediaDirectoryRules.video(filename) ||
            MediaNaming.episodeIdentity(filename) != null) return null
        val stem = filename.substringBeforeLast('.', "")
        val matches = yearToken.findAll(stem).filter {
            it.range.first in 2..140 && it.range.last < stem.length
        }.toList()
        if (matches.isEmpty()) return null
        // Parenthesized release year takes precedence; otherwise prefer the
        // last plausible year preceding the technical media tags.
        val picked = matches.lastOrNull { it.value.startsWith("(") } ?: matches.last()
        val value = picked.groupValues[1].ifBlank { picked.groupValues[2] }
        val year = value.toIntOrNull() ?: return null
        if (year !in 1900..2099) return null
        val prefix = normalize(stem.substring(0, picked.range.first))
        if (prefix.length < 2 || prefix.length > 140) return null
        val queries = LinkedHashSet<String>()

        fun push(raw: String) {
            val query = normalize(raw)
            if (query.length !in 2..130) return
            if (query.lowercase(Locale.ROOT) in genericFolder) return
            if (query.none { it.isLetter() }) return
            queries.add(query)
        }

        // Prefer the localized title when the filename contains both titles:
        // "哪吒之魔童降世.Ne.Zha.2019..." -> Chinese title, "Ne Zha", then combined.
        val chinese = han.find(prefix)?.value
        if (chinese != null) push(chinese)
        val latin = prefix.replace(Regex("[\\p{IsHan}·]+"), " ").trim()
        if (latin.any { it in 'A'..'Z' || it in 'a'..'z' }) push(latin)
        push(prefix)

        val parent = parentPath.substringAfterLast('/').trim()
        if (parent.isNotBlank()) {
            val parentNormalized = normalize(parent)
            if (parentNormalized.length in 2..100 &&
                parentNormalized.lowercase(Locale.ROOT) !in genericFolder &&
                !yearToken.containsMatchIn(parentNormalized) &&
                !reject.containsMatchIn(parentNormalized)) {
                push(parentNormalized)
            }
        }
        if (queries.isEmpty()) return null
        return AutoMovieSearchHints(year, queries.first(), queries.take(3), filename)
    }

    fun prioritize(results: Collection<DiscoveryTitle>, year: Int): List<DiscoveryTitle> =
        results.asSequence()
            .filter { it.mediaType == "movie" && it.id > 0 }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<DiscoveryTitle> {
                it.year == year.toString()
            }.thenBy { it.title.lowercase(Locale.ROOT) })
            .take(12).toList()
}
