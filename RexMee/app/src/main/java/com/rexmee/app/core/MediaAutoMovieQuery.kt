package com.rexmee.app.core

import com.rexmee.app.core.extensions.FilenameAnalysis
import java.util.Locale
import kotlin.math.roundToInt

/** Candidate search terms supplied by a verified filename plugin. */
data class AutoMovieSearchHints(
    val year: Int, // 0 is the existing TMDB search-only sentinel for absent year.
    val primaryTitle: String,
    val queries: List<String>,
    val sourceFilename: String,
    val directoryEvidence: String? = null
)

/** Host evaluator: the caller supplies the complete ranking policy. */
internal class MovieCandidatePolicy(
    private val minYear: Int, private val maxYear: Int, private val maxTerms: Int,
    private val maxTermLength: Int, private val candidateType: String, val maxCandidates: Int,
    private val titleWeight: Int, private val yearExact: Int, private val yearAdjacent: Int,
    private val sequelMatch: Int, private val sequelMismatch: Int, private val sequelMissing: Int
) {
    fun accepts(movie: DiscoveryTitle) = movie.id > 0 && movie.mediaType == candidateType
    fun merge(target: MutableMap<Int, DiscoveryTitle>, results: Collection<DiscoveryTitle>) {
        results.filter(::accepts).forEach { target.putIfAbsent(it.id, it) }
    }
    fun ordered(results: Collection<DiscoveryTitle>, hints: AutoMovieSearchHints?) =
        if (hints != null) rank(results,hints) else results.take(maxCandidates)
    fun initial(results: Collection<DiscoveryTitle>, hints: AutoMovieSearchHints?) =
        ordered(results.filter(::accepts).distinctBy { it.id }, hints).firstOrNull()

    // Only this stricter evidence can terminate a search or group versions.
    fun uniqueExact(results: Collection<DiscoveryTitle>, hints: AutoMovieSearchHints?) =
        results.filter(::accepts).distinctBy { it.id }.singleOrNull()?.takeIf {
            hints != null && it.completePage && isExact(it,hints)
        }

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

    fun score(movie: DiscoveryTitle, hints: AutoMovieSearchHints, names: List<String> = listOf(movie.title, movie.originalTitle)): Int {
        if (!accepts(movie)) return 0
        val candidates = names.filter { it.isNotBlank() }
        val queries = hints.queries.filter { it.isNotBlank() }
        val match = queries.maxOfOrNull { query ->
            candidates.maxOfOrNull { title ->
                similarity(canonical(query), canonical(title))
            } ?: 0.0
        } ?: 0.0
        val year = movie.year.toIntOrNull()
        val yearPoints = when {
            hints.year == 0 -> 0
            year == hints.year -> yearExact
            year != null && kotlin.math.abs(year - hints.year) == 1 -> yearAdjacent
            else -> 0
        }
        val querySequels = queries.mapNotNull(::sequelNumber).toSet()
        val candidateSequels = candidates.mapNotNull(::sequelNumber).toSet()
        val sequelPoints = when {
            querySequels.isEmpty() && candidateSequels.isEmpty() -> sequelMatch
            querySequels.intersect(candidateSequels).isNotEmpty() -> sequelMatch
            querySequels.isNotEmpty() && candidateSequels.isNotEmpty() -> sequelMismatch
            else -> sequelMissing
        }
        return (match * titleWeight).roundToInt().plus(yearPoints).plus(sequelPoints).coerceIn(0, 100)
    }

    fun isExact(movie: DiscoveryTitle, hints: AutoMovieSearchHints): Boolean =
        hints.year != 0 && movie.year == hints.year.toString() &&
            hints.queries.any { query ->
                listOf(movie.title, movie.originalTitle).any { title ->
                    canonical(query).isNotBlank() && canonical(query) == canonical(title)
                }
            }

    fun rank(results: Collection<DiscoveryTitle>, hints: AutoMovieSearchHints): List<DiscoveryTitle> =
        results.asSequence().filter { accepts(it) }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<DiscoveryTitle> { score(it, hints) }
                .thenBy { it.title.lowercase(Locale.ROOT) }.thenBy { it.id })
            .take(maxCandidates).toList()

    internal fun fromPlugin(analysis: FilenameAnalysis): AutoMovieSearchHints? {
        val year = analysis.year?.takeIf { it in minYear..maxYear } ?: 0
        val queries = analysis.searchTitles.asSequence()
            .filter { it.length in 1..maxTermLength && it.any(Char::isLetterOrDigit) && it.none(Char::isISOControl) }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(maxTerms)
            .toList()
        val title = queries.firstOrNull() ?: return null
        return AutoMovieSearchHints(year, title, queries, analysis.originalName)
    }

}

/** Manual search interpreter for the signed transfer recipe. */
internal class MovieManualSearchPolicy(private val minLength: Int, private val maxLength: Int) {
    // The hintOnly input belongs to this query. Filename evidence is only
    // for ranking, never an implicit filter on an edited title.
    fun query(input: String): MovieIdentity? {
        val value = input.trim()
        val match = explicitYear.matchEntire(value)
        val title = match?.groupValues?.get(1)?.trimEnd() ?: value
        val year = match?.groupValues?.drop(2)?.firstOrNull { it.isNotEmpty() }?.toInt() ?: 0
        return title.takeIf { it.length in minLength..maxLength && it.none(Char::isISOControl) }
            ?.let { MovieIdentity(it,year) }
    }
    private companion object {
        val explicitYear = Regex("""(.+?)(?:\s+((?:19|20)\d{2})|\s*[(（]((?:19|20)\d{2})[)）])""")
    }
}

/** Standalone discovery only; organizer workflows use verified recipes. */
object MediaAutoMovieQuery {
    internal val legacyPolicy = MovieCandidatePolicy(1900,2099,4,180,"movie",32,60,24,10,16,-32,-16)
    fun score(movie: DiscoveryTitle, hints: AutoMovieSearchHints) = legacyPolicy.score(movie,hints)
    fun isExact(movie: DiscoveryTitle, hints: AutoMovieSearchHints) = legacyPolicy.isExact(movie,hints)
    fun rank(results: Collection<DiscoveryTitle>, hints: AutoMovieSearchHints) = legacyPolicy.rank(results,hints)
    internal fun fromPlugin(analysis: FilenameAnalysis) = legacyPolicy.fromPlugin(analysis)

    /** Compatibility for explicit single-file TMDB discovery. */
    fun prioritize(results: Collection<DiscoveryTitle>, year: Int): List<DiscoveryTitle> =
        results.asSequence().filter { it.mediaType == "movie" && it.id > 0 }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<DiscoveryTitle> {
                it.year == year.toString()
            }.thenBy { it.title.lowercase(Locale.ROOT) })
            .take(12).toList()
}
