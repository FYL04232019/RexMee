package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.util.Locale

/** Offsets refer to the unchanged input. A label may contain unclassified modifiers. */
data class WorkEvidence(
    val tmdb: Set<Int>, val imdb: Set<String>, val technicalLabels: List<IntRange>,
    val yearSpan: IntRange?, val titles: List<String>, val releaseSpans: List<IntRange> = emptyList()
)

/** Compiled alongside the provider's longest-match parameter index. */
internal class FilenameIdentity(rule: JSONObject, private val ids: Regex) {
    init {
        require(rule.optInt("revision") in 3..4 && rule.getString("prefix") == "structured" &&
            rule.getString("labelRun") == "beforeTechnicalPrefix" &&
            rule.getString("suffix") == "firstTechnicalAfterTitle") { FilenameParameters.UPDATE }
    }
    private fun pattern(raw: String) = Regex(raw.also { require(it.length in 1..512) })
    private val delimiters = rule.words("pairs").also { pairs ->
        require(pairs.all { it.length == 2 } && pairs.joinToString("").toSet().size == pairs.size * 2)
    }.associate { it.first() to it.last() }
    private val revision = pattern(rule.getString("revisionMark"))
    private val tail = pattern(rule.getString("tail"))
    private val date = pattern(rule.getString("year"))
    private val external = pattern(rule.getString("imdb"))
    private val separator = pattern(rule.getString("separator"))
    private val compact = pattern(rule.getString("compactAfter"))
    private val pair = rule.words("titlePair").map(::pattern).also { require(it.size == 2) }
    private val exclude = rule.getString("excludePairSuffix")
    private val bilingual = pattern(rule.getString("leadingHan"))
    private val separate = rule.getBoolean("separateLeadingHanTitle")
    private val fields = rule.words("technicalFields").toSet()

    fun externalIds(text: String) = external.findAll(text).map {
        it.groupValues[1].lowercase(Locale.ROOT)
    }.toSet()

    /** Balanced outer spans only. Never extend a broken label across the remaining title. */
    private fun labels(text: String): List<IntRange> {
        val stack = ArrayDeque<Int>()
        val result = mutableListOf<IntRange>()
        for ((i,c) in text.withIndex()) {
            if (c in delimiters) stack.addLast(i)
            else if (c in delimiters.values && stack.isNotEmpty()) {
                val start = stack.removeLast()
                if (delimiters[text[start]] != c) stack.clear()
                else if (stack.isEmpty()) result.add(start..i)
            }
        }
        return result
    }

    private fun clean(raw: String) =
        compact.replace(separator.replace(raw.trim(' ','.','_','-')," "),"").trim()

    fun parse(stem: String, tags: List<FilenameTag>, releaseSpans: List<IntRange> = emptyList()): WorkEvidence {
        require(stem.length <= 1024)
        val text = stem.toCharArray()
        fun mask(span: IntRange) { for (i in span) text[i] = ' ' }
        val known = ids.findAll(stem).map {
            mask(it.range)
            it.groupValues.drop(1).single(String::isNotEmpty).toInt()
        }.toSet()
        val other = external.findAll(stem).map {
            mask(it.range)
            it.groupValues[1].lowercase(Locale.ROOT)
        }.toSet()

        // Mark complete tokens before considering punctuation, including audio decimals.
        val technical = tags.filter { it.field in fields }
        val boundaries = sortedSetOf<Int>()
        val blocks = mutableListOf<IntRange>()
        val possible = mutableListOf<IntRange>()
        for (span in labels(stem)) {
            val content = text.concatToString(span.first + 1,span.last).trim()
            when {
                technical.any { it.start in span && it.endExclusive - 1 in span } -> {
                    blocks.add(span)
                    boundaries.add(span.first)
                }
                content.isEmpty() || revision.matches(content) -> Unit
                else -> {
                    possible.add(span)
                    continue
                }
            }
            mask(span)
        }
        for (tag in technical) {
            boundaries.add(tag.start)
            mask(tag.start until tag.endExclusive)
        }
        for (span in releaseSpans) {
            boundaries.add(span.first)
            mask(span)
        }

        // Match isolated revision fields outside real bracketed titles as well.
        // Split only the unclaimed text, never the parameter index or original.
        val plain = text.copyOf()
        for (span in possible) for (i in span) plain[i] = ' '
        val unclaimed = String(plain)
        var start = 0
        fun field(end: Int) {
            if (end > start && revision.matches(unclaimed.substring(start,end))) {
                mask(start until end)
                plain.fill(' ',start,end)
            }
        }
        for (gap in separator.findAll(unclaimed)) {
            field(gap.range.first)
            start = gap.range.last + 1
        }
        field(plain.size)

        // An unknown group before a technical block is release context only
        // with an independently dated title on the other side. A lone year or
        // trailing promotional copy must never displace a bracketed title.
        val firstWord = plain.indexOfFirst(Char::isLetterOrDigit)
        val prefix = blocks.lastOrNull { it.last < firstWord }
        if (prefix != null && possible.any { it.last < prefix.first }) {
            val limit = boundaries.firstOrNull { it > firstWord } ?: text.size
            if (releaseYear(plain.concatToString(0,limit),firstWord) != null) {
                possible.filter { it.last < prefix.first }.forEach(::mask)
            }
        }

        val first = text.indexOfFirst(Char::isLetterOrDigit)
        val end = boundaries.firstOrNull { it > first } ?: text.size
        val visible = text.concatToString(0,end)
        val year = releaseYear(visible,first)
        val head = visible.take(year?.range?.first ?: end).trimEnd {
            it in delimiters || it in " ._-"
        }
        val title = clean(head)
        val names = when {
            title.none(Char::isLetterOrDigit) -> emptyList()
            !separate -> listOf(title)
            else -> titles(head,title)
        }
        return WorkEvidence(known,other,blocks,year?.range,names.distinct(),releaseSpans)
    }

    private fun releaseYear(visible: String, first: Int): MatchResult? {
        if (first < 0) return null
        // Preserve a numeric title component directly followed by its release
        // year. Once prose starts, a later date cannot supersede that anchor.
        var anchor: MatchResult? = null
        for (hit in date.findAll(visible,first + 1)) {
            if (anchor != null && !separator.matches(visible.substring(anchor.range.last + 1,hit.range.first))) break
            if (tail.containsMatchIn(visible.substring(hit.range.last + 1))) anchor = hit
        }
        return anchor
    }

    private fun titles(head: String, title: String): List<String> {
        val spans = labels(head)
        if (spans.size >= 2) {
            val outside = head.toCharArray()
            val parts = spans.map { span ->
                for (i in span) outside[i] = ' '
                head.substring(span.first + 1,span.last).trim()
            }
            if (outside.none(Char::isLetterOrDigit)) {
                return parts.windowed(2).singleOrNull { (a,b) ->
                    pair[0].matches(a) && !a.endsWith(exclude) && pair[1].matches(b)
                }?.map(::clean) ?: emptyList()
            }
        }
        return bilingual.matchEntire(title)?.groupValues?.drop(1) ?: listOf(title)
    }
}
