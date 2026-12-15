package com.rexmee.app.core

import com.rexmee.app.core.extensions.FilenameAnalysis
import java.util.Locale
import kotlin.math.roundToInt

/** Candidate search terms supplied by a verified filename plugin. */
data class AutoMovieSearchHints(
    val year: Int, // 0 is the existing TMDB search-only sentinel for absent year.
    val primaryTitle: String,
    val queries: List<String>,
    val sourceFilename: String
)

object MediaAutoMovieQuery {
    private val punctuation = Regex("[^\\p{L}\\p{N}]")
    private val sequel = Regex("(?i)(?:[ ._\\-]+|(?<=[\\p{IsHan}]))(\\d{1,2}|IV|III|II|I)$")
    private fun sequelNumber(value: String): Int? = sequel.find(value.trim())?.groupValues?.get(1)
        ?.uppercase(Locale.ROOT)?.let {
            when (it) {
                "I" -> 1
                "II" -> 2
                "III" -> 3
                "IV" -> 4
                else -> it.toIntOrNull()?.takeIf { n -> n in 1..30 }
            }
        }

    /** Roman sequel suffixes (Mission: Impossible II) and Arabic digits are equivalent. */
    private fun canonical(value: String): String {
        val t = value.lowercase(Locale.ROOT).trim()
        val sequelMatch = sequel.find(t)
        val n = sequelNumber(t)
        return if (sequelMatch != null && n != null)
            punctuation.replace(t.substring(0, sequelMatch.range.first), "") + n
        else punctuation.replace(t, "")
    }

    /** A bounded character bigram overlap; partial text can rank but never assert identity. */
    private fun similarity(a: String, b: String): Double {
        if (a.isBlank() || b.isBlank()) return 0.0
        if (a == b) return 1.0
        if (a.length < 2 || b.length < 2) return 0.0
        val left = a.windowed(2).groupingBy { it }.eachCount()
        val right = b.windowed(2).groupingBy { it }.eachCount()
        val common = left.entries.sumOf { (part, count) ->
            minOf(count, right[part] ?: 0)
        }
        return (2.0 * common) / (a.length + b.length - 2)
    }

    fun score(movie: DiscoveryTitle, hints: AutoMovieSearchHints): Int {
        if (movie.id <= 0 || movie.mediaType != "movie") return 0
        val candidates = listOf(movie.title, movie.originalTitle).filter { it.isNotBlank() }
        val queries = hints.queries.filter { it.isNotBlank() }
        val match = queries.maxOfOrNull { query ->
            candidates.maxOfOrNull { title ->
                similarity(canonical(query), canonical(title))
            } ?: 0.0
        } ?: 0.0
        val year = movie.year.toIntOrNull()
        val yearPoints = when {
            hints.year == 0 -> 0
            year == hints.year -> 24
            year != null && kotlin.math.abs(year - hints.year) == 1 -> 10
            else -> 0
        }
        val querySequels = queries.mapNotNull(::sequelNumber).toSet()
        val candidateSequels = candidates.mapNotNull(::sequelNumber).toSet()
        val sequelPoints = when {
            querySequels.isEmpty() && candidateSequels.isEmpty() -> 16
            querySequels.intersect(candidateSequels).isNotEmpty() -> 16
            querySequels.isNotEmpty() && candidateSequels.isNotEmpty() -> -32
            else -> -16
        }
        return (match * 60).roundToInt().plus(yearPoints).plus(sequelPoints).coerceIn(0, 100)
    }

    fun isExact(movie: DiscoveryTitle, hints: AutoMovieSearchHints): Boolean =
        hints.year != 0 && movie.year == hints.year.toString() &&
            hints.queries.any { query ->
                listOf(movie.title, movie.originalTitle).any { title ->
                    canonical(query).isNotBlank() && canonical(query) == canonical(title)
                }
            }

    fun rank(results: Collection<DiscoveryTitle>, hints: AutoMovieSearchHints): List<DiscoveryTitle> =
        results.asSequence().filter { it.mediaType == "movie" && it.id > 0 }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<DiscoveryTitle> { score(it, hints) }
                .thenBy { it.title.lowercase(Locale.ROOT) }.thenBy { it.id })
            .take(32).toList()

    internal fun fromPlugin(analysis: FilenameAnalysis): AutoMovieSearchHints? {
        val year = analysis.year?.takeIf { it in 1900..2099 } ?: 0
        val queries = analysis.searchTitles.asSequence()
            .filter { it.length in 1..180 && it.any(Char::isLetter) && it.none(Char::isISOControl) }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(4)
            .toList()
        val title = queries.firstOrNull() ?: return null
        return AutoMovieSearchHints(year, title, queries, analysis.originalName)
    }

    /** Compatibility for explicit single-file TMDB discovery. */
    fun prioritize(results: Collection<DiscoveryTitle>, year: Int): List<DiscoveryTitle> =
        results.asSequence().filter { it.mediaType == "movie" && it.id > 0 }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<DiscoveryTitle> {
                it.year == year.toString()
            }.thenBy { it.title.lowercase(Locale.ROOT) })
            .take(12).toList()
}
