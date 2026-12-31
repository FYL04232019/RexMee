package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.util.Locale

/** Compiled from the verified payload. No media vocabulary or inferred modifiers. */
internal class FilenameParameters private constructor(profile: JSONObject) {
    private data class Token(val field: String, val value: String, val parent: String?,
                             val condition: String?, val separator: String)
    private data class Hit(val token: Token, val start: Int, val end: Int)
    data class Result(val evidence: List<FilenameTag>, val groups: Map<String, Set<String>>,
                      val releaseSpans: List<IntRange> = emptyList())

    private val naming = profile.getJSONObject("movieNaming")
    val suffixPrefix = naming.getString("suffixPrefix")
    val folderTemplate = naming.getString("folderTemplate")
    private val policy = naming.getJSONObject("parameters")
    private val boundaries = policy.getString("tokenSeparators")
    private val joins = policy.getString("joinSeparators")
    val fieldSeparator = policy.getString("fieldSeparator")
    val reviewSeparator = policy.getString("reviewSeparator")
    private val aliases = HashMap<String, Token>()
    private val order = mutableListOf<String>()
    // A signed revision-4 identity contract may recognize complete compact runs.
    // Contextual spellings are not independent aliases in ordinary title text.
    private val search = profile.optJSONObject("search")
    private val compound = search?.optJSONObject("compound")
    private val contextual = HashMap<String, Token>()
    private val remarks = mutableSetOf<String>()
    private val compactFields = mutableSetOf<String>()
    private var compactLimit = 0
    private var minimumFields = 0
    private var longest = 0
    val ids = Regex(naming.getString("idPattern").also {
        require(it.length in 1..512)
    }, RegexOption.IGNORE_CASE)

    val identity = search?.takeIf { it.has("revision") }
        ?.let { FilenameIdentity(it,ids) }

    init {
        require(policy.getInt("revision") == 1 && boundaries.length in 1..64)
        require(joins.length in 1..16 && joins.all { it in boundaries })
        require(fieldSeparator.length == 1 && fieldSeparator.single() in joins)
        require(reviewSeparator.length == 1 && !reviewSeparator.single().isISOControl())
        val fields = policy.getJSONArray("orderedFields")
        require(fields.length() in 1..16)
        val seen = mutableSetOf<String>()
        for (i in 0 until fields.length()) {
            val spec = fields.getJSONObject(i)
            val field = spec.getString("field")
            require(field.length in 1..32 && field.all { it.isLetterOrDigit() } && seen.add(field))
            val parent = if (spec.has("joinPrevious")) spec.getString("joinPrevious") else null
            val condition = if (spec.has("whenValue")) spec.getString("whenValue") else null
            val separator = spec.optString("separator")
            if (parent == null) {
                require(condition == null && separator.isEmpty())
                order.add(field)
            } else {
                require(parent in order && separator.length == 1 && separator.single() in joins)
                require(condition == null || aliases.values.any { it.field == parent && it.value == condition })
            }
            val rows = spec.getJSONArray("values")
            require(rows.length() in 1..256)
            for (j in 0 until rows.length()) {
                val row = rows.getJSONArray(j)
                require(row.length() in 1..64)
                val token = Token(field, row.getString(0), parent, condition, separator)
                for (k in 0 until row.length()) {
                    val alias = row.getString(k)
                    require(alias.length in 1..48 && aliases.size < 4096 &&
                        alias.first() !in boundaries && alias.last() !in boundaries &&
                        alias.none { it.isISOControl() || it in "<>:\"/\\|?*" })
                    require(aliases.put(alias.lowercase(Locale.ROOT), token) == null) { "参数别名冲突" }
                    longest = maxOf(longest, alias.length)
                }
            }
        }
        if (search?.optInt("revision") == 4) {
            val rule = requireNotNull(compound) { UPDATE }
            require(rule.keys().asSequence().toSet() == setOf("revision","fields","minFields",
                "maxLength","contextualAliases","leadingRemarks") && rule.getInt("revision") == 1) { UPDATE }
            compactFields.addAll(rule.words("fields"))
            require(compactFields.size >= 2 && compactFields.all { field ->
                aliases.values.any { it.field == field && it.parent == null }
            })
            minimumFields = rule.getInt("minFields").also { require(it in 2..compactFields.size) }
            compactLimit = rule.getInt("maxLength").also { require(it in 16..160) }
            val values = rule.getJSONArray("contextualAliases")
            require(values.length() in 1..32)
            for (i in 0 until values.length()) {
                val row = values.getJSONArray(i)
                require(row.length() == 2)
                val key = row.getString(0).lowercase(Locale.ROOT)
                val token = requireNotNull(aliases[row.getString(1).lowercase(Locale.ROOT)])
                require(key.length in 1..48 && key.all { it.isLetterOrDigit() } &&
                    key !in aliases && token.field in compactFields && token.parent == null)
                require(contextual.put(key,token) == null)
            }
            for (raw in rule.words("leadingRemarks")) {
                val key = raw.lowercase(Locale.ROOT)
                require(key.length in 1..24 && key.all { it.isLetterOrDigit() } &&
                    key !in aliases && key !in contextual && remarks.add(key))
            }
        } else require(compound == null) { UPDATE }
    }

    fun identify(stem: String, result: Result = extract(stem)): WorkEvidence? =
        identity?.parse(stem,result.evidence,result.releaseSpans)

    fun extract(stem: String, title: String? = null): Result {
        require(stem.length <= 1024)
        val blocked = BooleanArray(stem.length)
        fun boundary(i: Int) = i !in stem.indices || stem[i] in boundaries
        ids.findAll(stem).forEach { hit -> hit.range.forEach { blocked[it] = true } }
        val words = title.orEmpty().split(Regex("[ ._-]+")).filter { it.isNotBlank() }
        if (words.isNotEmpty()) {
            val identity = Regex(words.joinToString("[ ._-]+") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
            identity.findAll(stem).firstOrNull { boundary(it.range.first - 1) && boundary(it.range.last + 1) }
                ?.range?.forEach { blocked[it] = true }
        }
        val hits = mutableListOf<Hit>()
        val releaseSpans = mutableListOf<IntRange>()
        data class CompactRun(val hits: List<Hit>, val prefix: IntRange?)
        val pending = mutableListOf<CompactRun>()
        fun fields(chain: List<Hit>) = chain.map { it.token.parent ?: it.token.field }.toSet()
        fun hasTitleBefore(begin: Int): Boolean {
            if (begin <= 0) return false
            val prior = hits.filter { it.end <= begin }.map {
                FilenameTag(it.token.parent ?: it.token.field,it.token.value,stem.substring(it.start,it.end),it.start,it.end)
            }
            return identity?.parse(stem.take(begin),prior,releaseSpans.filter { it.last < begin })
                ?.titles?.any { it.isNotBlank() } == true
        }

        // Greedily consume the longest complete known spelling from the same
        // index. A compact chain is accepted atomically and only at an original
        // separator boundary, never as a substring of an ordinary word.
        fun compact(begin: Int): CompactRun? {
            if (compactLimit == 0) return null
            val limit = minOf(stem.length,begin + compactLimit)
            var pos = begin
            val remark = remarks.sortedByDescending(String::length).firstOrNull { key ->
                pos + key.length <= limit && stem.regionMatches(pos,key,0,key.length,ignoreCase=true) &&
                    !boundary(pos + key.length)
            }
            val prefix = remark?.let { begin until begin + it.length }
            if (prefix != null) pos = prefix.last + 1
            val chain = mutableListOf<Hit>()
            var usedContextual = prefix != null
            while (pos < limit && !boundary(pos) && !blocked[pos]) {
                var hit: Hit? = null
                for (end in minOf(limit,pos + maxOf(longest,48)) downTo pos + 1) {
                    val key = stem.substring(pos,end).lowercase(Locale.ROOT)
                    val token = aliases[key] ?: contextual[key] ?: continue
                    if (token.field !in compactFields && token.parent !in compactFields) continue
                    if ((pos until end).any { blocked[it] }) continue
                    if (key in contextual) usedContextual = true
                    hit = Hit(token,pos,end)
                    break
                }
                val found = hit ?: return null
                chain.add(found)
                pos = found.end
            }
            if (!boundary(pos) || chain.isEmpty()) return null
            if (fields(chain).size < minimumFields && !usedContextual) return null
            return CompactRun(chain,prefix)
        }

        var start = 0
        while (start < stem.length) {
            if (!blocked[start] && boundary(start - 1) && !boundary(start)) {
                var ordinary: Hit? = null
                for (end in minOf(stem.length, start + longest) downTo start + 1) {
                    if (!boundary(end)) continue
                    val token = aliases[stem.substring(start, end).lowercase(Locale.ROOT)] ?: continue
                    if ((start until end).any { blocked[it] }) continue
                    ordinary = Hit(token,start,end)
                    break
                }
                if (ordinary != null) {
                    hits.add(ordinary)
                    start = ordinary.end - 1
                } else {
                    compact(start)?.let { run ->
                        if (fields(run.hits).size >= minimumFields) {
                            hits.addAll(run.hits)
                            run.prefix?.let(releaseSpans::add)
                        } else pending.add(run)
                        start = run.hits.last().end - 1
                    }
                }
            }
            start++
        }
        // A contextual spelling divided from its second technical field by
        // legal separators is accepted only after an independent title.
        // In particular a lone contextual word followed by resolution can be
        // the actual title, so preserve it.
        for (run in pending) {
            val begin = run.prefix?.first ?: run.hits.first().start
            val end = run.hits.last().end
            if (!hasTitleBefore(begin)) continue
            val adjacent = hits.filter { hit ->
                (hit.end <= begin && (hit.end until begin).all { stem[it] in joins }) ||
                    (end <= hit.start && (end until hit.start).all { stem[it] in joins })
            }
            if (fields(adjacent + run.hits).size >= minimumFields) {
                hits.addAll(run.hits)
                run.prefix?.let(releaseSpans::add)
            }
        }
        hits.sortBy { it.start }
        // A separated release remark is context, not a standalone title token.
        // Require a directly adjacent technical group and real preceding title
        // evidence; do not strip a title consisting solely of the remark.
        if (remarks.isNotEmpty()) {
            val occupied = blocked.copyOf()
            for (hit in hits) for (i in hit.start until hit.end) occupied[i] = true
            for (span in releaseSpans) for (i in span) occupied[i] = true
            for (hit in hits) {
                if (hit.token.parent != null) continue
                var end = hit.start
                while (end > 0 && stem[end - 1] in joins) end--
                if (end == hit.start) continue
                var begin = end
                while (begin > 0 && !boundary(begin - 1)) begin--
                if (begin == end || stem.substring(begin,end).lowercase(Locale.ROOT) !in remarks ||
                    (begin until end).any { occupied[it] }) continue
                if (!hasTitleBefore(begin)) continue
                releaseSpans.add(begin until end)
            }
        }
        val groups = order.associateWith { linkedSetOf<String>() }
        val evidence = mutableListOf<FilenameTag>()
        var index = 0
        while (index < hits.size) {
            val (base, begin, end) = hits[index++]
            if (base.parent != null) continue
            val next = hits.getOrNull(index)
            val modifier = next?.token
            val attach = next != null && modifier != null && modifier.parent == base.field &&
                (modifier.condition == null || modifier.condition == base.value) &&
                (end until next.start).all { stem[it] in joins }
            val stop = if (attach) hits[index++].end else end
            val value = if (attach) base.value + requireNotNull(modifier).separator + modifier.value else base.value
            groups.getValue(base.field).add(value)
            evidence.add(FilenameTag(base.field, value, stem.substring(begin, stop), begin, stop))
        }
        return Result(evidence, groups.filterValues { it.isNotEmpty() }, releaseSpans.distinct())
    }

    companion object {
        const val UPDATE = "请从官方目录更新 Media Intelligence 后重新审核"
        // One immutable compiled index, keyed by exact rule bytes after signature verification.
        @Volatile private var cached: Pair<String, FilenameParameters>? = null
        fun load(raw: String): FilenameParameters {
            require(raw.length <= 256 * 1024)
            cached?.takeIf { it.first == raw }?.let { return it.second }
            val profile = JSONObject(raw)
            require(profile.optInt("schemaVersion") == 2 && !profile.has("entries") &&
                profile.optJSONObject("movieNaming")?.optJSONObject("parameters")?.optInt("revision") == 1) { UPDATE }
            return FilenameParameters(profile).also { cached = raw to it }
        }
    }
}
