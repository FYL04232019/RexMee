package com.rexmee.app.core.extensions

import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.MediaScrapeNaming
import com.rexmee.app.core.MovieNamingReviewParameter
import com.rexmee.app.core.ScrapeReadyMovieName
import org.json.JSONObject
import java.util.Locale

/** Interprets the verified publisher's naming profile. */
internal object MovieNamingRuleEngine {
    const val PLAN = "media.naming.plan"

    private fun pattern(value: String, option: RegexOption? = null, maxLength: Int = 512): Regex {
        require(value.length in 1..maxLength)
        return if (option == null) Regex(value) else Regex(value, option)
    }

    private val field = Regex("[{](title|year|id|edition)[}]")
    private fun render(template: String, values: Map<String, String>): String {
        require(template.length in 1..160)
        return field.replace(template) { values.getValue(it.groupValues[1]) }
    }

    /** Match literal aliases at declared boundaries. Consume longest matches once,
     * then render in profile order. No unmatched source text enters the output. */
    private fun orderedPlan(policy: JSONObject, stem: String, title: String, folder: String,
                            ext: String, source: String, id: Int, ids: Regex): ScrapeReadyMovieName {
        val fields = policy.getJSONArray("orderedFields")
        val boundaries = policy.getString("tokenSeparators")
        require(fields.length() in 1..16 && boundaries.length in 1..64)
        val notes = mutableListOf<String>()
        if (ids.findAll(stem).any { it.groupValues.drop(1).firstOrNull { v -> v.isNotBlank() }?.toIntOrNull() != id })
            notes.add("原文件名包含不同的 TMDB ID；以人工确认的身份为准，请核对")
        val input = ids.replace(stem) { " ".repeat(it.value.length) }
        val blocked = BooleanArray(input.length)
        fun boundary(i: Int) = i !in input.indices || input[i] in boundaries
        val words = title.split(Regex("[ ._-]+")).filter { it.isNotBlank() }
        if (words.isNotEmpty()) {
            val identity = Regex(words.joinToString("[ ._-]+") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
            identity.findAll(input).firstOrNull { boundary(it.range.first - 1) && boundary(it.range.last + 1) }
                ?.range?.forEach { blocked[it] = true }
        }
        // The signed rows own vocabulary and membership. Select the display spelling
        // within a row before deduplication, never copy a substring from the input.
        val order = listOf("source", "resolution", "videoCodec", "bitDepth", "hdr", "audio")
        data class Token(val field: String, val value: String)
        val aliases = mutableMapOf<String, Token>()
        var longest = 0
        val channel = Regex("DD([0-9][.][0-9]([.][0-9])?)?")
        for (i in 0 until fields.length()) {
            val spec = fields.getJSONObject(i)
            val key = spec.getString("field")
            if (key !in order && !(key == "spatialAudio" && spec.optString("joinPrevious") == "audio")) continue
            val values = spec.getJSONArray("values")
            require(values.length() in 1..256)
            for (j in 0 until values.length()) {
                val row = values.getJSONArray(j)
                require(row.length() in 1..64)
                val names = List(row.length()) { row.getString(it) }
                val primary = names.first()
                val canonical = when {
                    key == "resolution" -> primary.replace(Regex("[PI]$")) { it.value.lowercase(Locale.ROOT) }
                    key == "audio" && channel.matches(primary) ->
                        names.first { it == "AC3" + primary.removePrefix("DD") }
                    else -> primary
                }
                val token = Token(key, canonical)
                fun register(alias: String) {
                    require(alias.length in 1..48 && aliases.size < 4096)
                    aliases.putIfAbsent(alias.lowercase(Locale.ROOT), token)
                    longest = maxOf(longest, alias.length)
                }
                for (alias in names) {
                    register(alias)
                    if (key == "resolution" && alias.last().lowercaseChar() in "pi") register("HD$alias")
                    if (key == "audio" && alias.contains(' ')) register(alias.replace(' ', '.'))
                }
            }
        }

        data class Hit(val token: Token, val start: Int, val end: Int)
        val matches = mutableListOf<Hit>()
        var start = 0
        while (start < input.length) {
            if (!blocked[start] && boundary(start - 1) && !boundary(start)) {
                for (end in minOf(input.length, start + longest) downTo start + 1) {
                    if (!boundary(end)) continue
                    val token = aliases[input.substring(start, end).lowercase(Locale.ROOT)] ?: continue
                    if ((start until end).any { blocked[it] }) continue
                    matches.add(Hit(token, start, end))
                    start = end - 1
                    break
                }
            }
            start++
        }
        val groups = order.associateWith { linkedSetOf<String>() }
        var index = 0
        while (index < matches.size) {
            val hit = matches[index++]
            val (key, value) = hit.token
            if (key !in groups) continue
            val next = matches.getOrNull(index)
            val modified = next != null && (
                (key == "audio" && next.token.field == "spatialAudio") ||
                (key == "source" && value == "BluRay" && next.token == Token("source", "REMUX"))
            ) && stem.substring(hit.end, next.start).all { it in " ._-" }
            if (modified) {
                groups.getValue(key).add(value + "-" + matches[index++].token.value)
            } else if (key != "source" || value != "REMUX") {
                groups.getValue(key).add(value)
            }
        }
        val review = groups.filterValues { it.isNotEmpty() }.map { (key, values) ->
            MovieNamingReviewParameter(key, values.joinToString("、"))
        }
        val version = groups.values.flatten().joinToString(".")
        val filename = folder + (if (version.isEmpty()) "" else policy.getString("suffixPrefix") + version) + "." + ext
        require(filename.length <= 240) { "文件名超过 240 字符，请人工调整" }
        require(filename.none { it.isISOControl() || it in "<>:\"/\\|?*" })
        return ScrapeReadyMovieName(folder, filename, version.ifEmpty { null }, id, source, notes,
            reviewParameters = review)
    }

    fun plan(rules: String, sourceName: String, tmdbTitle: String,
             year: Int, tmdbId: Int): ScrapeReadyMovieName {
        require(rules.length <= 256 * 1024)
        val profile = JSONObject(rules)
        val policy = profile.getJSONObject("movieNaming")
        val idPattern = pattern(policy.getString("idPattern"), RegexOption.IGNORE_CASE)
        val suffixPrefix = policy.getString("suffixPrefix")
        require(suffixPrefix.length in 1..12 && suffixPrefix.none { it.isISOControl() })
        require(year in 1900..2099 && tmdbId > 0) { "缺少已经确认的 TMDB 作品身份" }
        val ext = sourceName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(MediaDirectoryRules.video(sourceName)) { "当前文件不是受支持的视频格式" }
        val title = MediaScrapeNaming.safeTitle(tmdbTitle)
        val folder = render(policy.getString("folderTemplate"),
            mapOf("title" to title, "year" to year.toString(), "id" to tmdbId.toString()))
        require(folder.length <= 190) { "作品名称超过网盘允许长度，请人工选择短标题" }
        val sourceStem = sourceName.substringBeforeLast('.', sourceName)
        require(policy.has("orderedFields")) { "请更新 Media Intelligence 至支持有序命名表的版本" }
        return orderedPlan(policy, sourceStem, title, folder, ext, sourceName, tmdbId, idPattern)
    }
}
