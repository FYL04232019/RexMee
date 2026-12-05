package com.rexmee.app.core

import java.util.Locale
import kotlin.math.roundToInt

/** Read-only extraction, candidate scoring and deduplication; never grants write authority. */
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
    // A sequel digit immediately after a Han title belongs to that title.
    private val han = Regex("[\\p{IsHan}]+(?:[ ·\\-]*[\\p{IsHan}]+)*(?:[ ._\\-]*\\d{1,2})?")
    private val reject = Regex("(?i)(?:^|[ ._\\-])(?:s\\d{1,2}e\\d{1,3}|trailer|sample|featurette|cd\\d|part\\d)(?:$|[ ._\\-])")
    private val genericFolder = setOf("media", "videos", "movies", "movie", "films",
        "animations", "anime movies", "anime", "cn", "jp", "us", "en", "tv shows", "season 01")
    private val punctuation = Regex("[^\\p{L}\\p{N}]")
    private val sequel = Regex("(?i)(?:[ ._\\-]+|(?<=[\\p{IsHan}]))(\\d{1,2}|IV|III|II|I)$")
    private fun normalize(value: String): String = blanks.replace(
        dots.replace(value, " ").replace(Regex("[\\[\\]{}]"), " "), " "
    ).trim(' ', '.', '-', '(', ')')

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
        movie.year == hints.year.toString() &&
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

    /** File name is a search hint, never a source of TMDB certainty. */
    fun infer(filename: String, parentPath: String): AutoMovieSearchHints? {
        if (filename.length !in 8..260 || reject.containsMatchIn(filename)) return null
        if (!MediaDirectoryRules.video(filename) ||
            MediaNaming.episodeIdentity(filename) != null) return null
        val stem = filename.substringBeforeLast('.', "")
        val matches = yearToken.findAll(stem).filter {
            it.range.first in 2..140 && it.range.last < stem.length
        }.toList()
        if (matches.isEmpty()) return null
        val picked = matches.lastOrNull { it.value.startsWith("(") } ?: matches.last()
        val value = picked.groupValues[1].ifBlank { picked.groupValues[2] }
        val year = value.toIntOrNull() ?: return null
        if (year !in 1900..2099) return null
        val prefix = normalize(stem.substring(0, picked.range.first))
        if (prefix.length < 2 || prefix.length > 140) return null
        val queries = LinkedHashSet<String>()
        fun push(raw: String) {
            val query = normalize(raw)
            if (query.length !in 2..130 || query.none { it.isLetter() }) return
            if (query.lowercase(Locale.ROOT) in genericFolder) return
            queries.add(query)
        }
        fun pushSequelForms(raw: String) {
            push(raw)
            val hit = sequel.find(raw)
            val n = sequelNumber(raw)
            if (hit != null && n != null && n in 1..4) {
                val roman = listOf("I", "II", "III", "IV")[n - 1]
                val base = raw.substring(0, hit.range.first).trim()
                if (base.isNotBlank()) push(base + " " + roman)
            }
        }
        // Keep a contiguous Han sequel digit in Chinese title, not at start of English.
        val hanMatch = han.find(prefix)
        val chinese = han.find(prefix)?.value
        if (chinese != null) push(chinese)
        val latin = if (hanMatch != null && hanMatch.range.first == 0)
            prefix.substring(hanMatch.range.last + 1).trim(' ', '.', '-', '_')
        else prefix.replace(Regex("[\\p{IsHan}·]+"), " ").trim()
        if (latin.any { it in 'A'..'Z' || it in 'a'..'z' }) pushSequelForms(latin)
        push(prefix)

        val parent = parentPath.substringAfterLast('/').trim()
        if (parent.isNotBlank()) {
            val parentNormalized = normalize(parent)
            if (parentNormalized.length in 2..100 &&
                parentNormalized.lowercase(Locale.ROOT) !in genericFolder &&
                !yearToken.containsMatchIn(parentNormalized) &&
                !reject.containsMatchIn(parentNormalized)) push(parentNormalized)
        }
        if (queries.isEmpty()) return null
        return AutoMovieSearchHints(year, queries.first(), queries.take(4), filename)
    }

    /** One extra lookup only. Ranking still uses the original, unmodified hints. */
    internal fun supplementalQuery(
        hints: AutoMovieSearchHints, pluginTitle: String?, pluginYear: Int?
    ): Pair<String, Int>? {
        val title = normalize(pluginTitle ?: return null)
        val year = pluginYear?.takeIf { it in 1900..2099 } ?: return null
        if (title.length !in 2..130 || title.none { it.isLetter() } ||
            title.any { it.isISOControl() } || title.lowercase(Locale.ROOT) in genericFolder) return null
        if (year == hints.year && hints.queries.take(4).any { canonical(it) == canonical(title) }) {
            return null
        }
        return title to year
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
