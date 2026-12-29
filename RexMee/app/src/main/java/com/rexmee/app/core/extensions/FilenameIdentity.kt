package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.util.Locale

/** Offsets refer to the unchanged input. A label may contain unclassified modifiers. */
data class WorkEvidence(
    val tmdb: Set<Int>, val imdb: Set<String>, val technicalLabels: List<IntRange>,
    val yearSpan: IntRange?, val titles: List<String>
)

/** Compiled alongside the provider's longest-match parameter index. */
internal class FilenameIdentity(rule: JSONObject, private val ids: Regex) {
    private fun pattern(raw: String) = Regex(raw.also { require(it.length in 1..512) })
    private val brackets = pattern(rule.getString("bracket"))
    private val date = pattern(rule.getString("year"))
    private val external = pattern(rule.getString("imdb"))
    private val separator = pattern(rule.getString("separator"))
    private val compact = pattern(rule.getString("compactAfter"))
    private val pair = rule.words("titlePair").map(::pattern)
    private val emptyIdLabel = Regex("""\[\s*\]|【\s*】|\{\s*\}""")
    private val exclude = rule.getString("excludePairSuffix")
    private val bilingual = pattern(rule.getString("leadingHan"))
    private val separate = rule.getBoolean("separateLeadingHanTitle")
    private val fields = rule.words("technicalFields").toSet()
    init {
        require(rule.get("revision") == 2 && rule.getString("prefix") == "parameterSpan" && pair.size == 2)
    }

    fun externalIds(text: String) = external.findAll(text).map {
        it.groupValues[1].lowercase(Locale.ROOT)
    }.toSet()

    fun parse(stem: String, tags: List<FilenameTag>): WorkEvidence {
        val text = stem.toCharArray()
        fun mask(span: IntRange) { for (i in span) text[i] = ' ' }
        fun clean(raw: String) = compact.replace(separator.replace(raw.trim(' ','.','_','-')," "),"")
        val known = ids.findAll(stem).map {
            mask(it.range)
            it.groupValues.drop(1).single(String::isNotEmpty).toInt()
        }.toSet()
        val other = external.findAll(stem).map {
            mask(it.range)
            it.groupValues[1].lowercase(Locale.ROOT)
        }.toSet()
        val labels = brackets.findAll(stem).toList()
        val technical = tags.filter { it.field in fields }
        val blocks = labels.filter { label ->
            technical.any { it.start in label.range && it.endExclusive - 1 in label.range }
        }.map { it.range }
        blocks.forEach(::mask)
        // Tag offsets already cover the entire alias, including any embedded periods.
        for (tag in technical) mask(tag.start until tag.endExclusive)
        var visible = String(text)
        val first = visible.indexOfFirst(Char::isLetterOrDigit)
        val stop = technical.firstOrNull { it.start > first }?.let { tag ->
            blocks.firstOrNull { tag.start in it }?.first ?: tag.start
        }
        if (stop != null && first >= 0) visible = visible.take(stop)
        // A year needs a preceding title. A leading 1917 or 2001 stays in the title.
        val year = date.findAll(visible).lastOrNull { match ->
            val tail = visible.substring(match.range.last + 1)
            first >= 0 && match.range.first > first &&
                (tail.none(Char::isLetterOrDigit) || tail.startsWith(')') || tail.startsWith('）') ||
                    tail.startsWith(']') || tail.startsWith('】') ||
                    stop != null && tail.startsWith('.') && !visible.take(match.range.first).endsWith(' '))
        }
        val head = visible.take(year?.range?.first ?: visible.length).trimEnd(' ','.','_','-','(','（','[','【')
        val parts = brackets.findAll(head).map { it.value.drop(1).dropLast(1).trim() }
            .filter { it.isNotEmpty() }.toList()
        val title = clean(head.replace(emptyIdLabel," "))
        val names = when {
            title.none(Char::isLetterOrDigit) -> emptyList()
            !separate -> listOf(title)
            parts.size >= 2 && brackets.replace(head,"").none(Char::isLetterOrDigit) ->
                parts.windowed(2).singleOrNull { (a,b) ->
                    pair[0].matches(a) && !a.endsWith(exclude) && pair[1].matches(b)
                }?.map(::clean) ?: emptyList()
            else -> bilingual.matchEntire(title)?.groupValues?.drop(1) ?: listOf(title)
        }
        return WorkEvidence(known,other,blocks,year?.range,names.distinct())
    }
}
