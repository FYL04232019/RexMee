package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.util.Locale

/** Compiled from the verified payload. No media vocabulary or inferred modifiers. */
internal class FilenameParameters private constructor(profile: JSONObject) {
    private data class Token(val field: String, val value: String, val parent: String?,
                             val condition: String?, val separator: String)
    private data class Hit(val token: Token, val start: Int, val end: Int)
    data class Result(val evidence: List<FilenameTag>, val groups: Map<String, Set<String>>)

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
    private var longest = 0
    val ids = Regex(naming.getString("idPattern").also {
        require(it.length in 1..512)
    }, RegexOption.IGNORE_CASE)

    val identity = profile.optJSONObject("search")?.takeIf { it.has("revision") }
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
    }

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
        var start = 0
        while (start < stem.length) {
            if (!blocked[start] && boundary(start - 1) && !boundary(start)) {
                for (end in minOf(stem.length, start + longest) downTo start + 1) {
                    if (!boundary(end)) continue
                    val token = aliases[stem.substring(start, end).lowercase(Locale.ROOT)] ?: continue
                    if ((start until end).any { blocked[it] }) continue
                    hits.add(Hit(token, start, end))
                    start = end - 1
                    break
                }
            }
            start++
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
        return Result(evidence, groups.filterValues { it.isNotEmpty() })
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
