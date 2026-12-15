package com.rexmee.app.core.extensions

import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.MediaScrapeNaming
import com.rexmee.app.core.MovieNamingReviewParameter
import com.rexmee.app.core.ScrapeReadyMovieName
import org.json.JSONArray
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

    private fun normalizeKnownTokens(raw: String, definitions: JSONArray): String {
        require(definitions.length() <= 16)
        var result = raw
        for (index in 0 until definitions.length()) {
            val rule = definitions.getJSONObject(index)
            val value = rule.getString("value")
            require(value.length in 1..24)
            val regex = pattern("(?i)(?<![a-z0-9])(?:" + rule.getString("pattern") + ")(?![a-z0-9])")
            result = regex.replace(result) { value }
        }
        return result
    }

    /** Return null if a yearless source cannot be separated from its title. */
    private fun afterConfirmedTitle(raw: String, title: String): String? {
        val words = title.split(Regex("[ ._-]+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return null
        val prefix = Regex(
            "^" + words.joinToString("[ ._-]+") { Regex.escape(it) } +
                "(?=$|[ ._-])", RegexOption.IGNORE_CASE
        )
        val match = prefix.find(raw) ?: return null
        return raw.substring(match.range.last + 1).trim(' ', '.', '-', '_')
    }

    private val displayBitDepth = Regex("(?i)(?:8|10|12)[ ._-]?bit")

    /** Describe the exact approved suffix using the signed profile's release and alias rules. */
    private fun reviewParameters(version: String, releaseParameters: Regex?,
                                 entries: JSONArray?): List<MovieNamingReviewParameter> {
        if (version.isBlank()) return emptyList()
        if (releaseParameters == null) return listOf(MovieNamingReviewParameter("other", version))

        val aliasFields = mutableMapOf<String, String>()
        for (index in 0 until (entries?.length() ?: 0)) {
            val entry = entries?.optJSONObject(index) ?: continue
            val field = entry.optString("field")
            val aliases = entry.optJSONArray("aliases") ?: continue
            for (aliasIndex in 0 until aliases.length()) {
                aliasFields.putIfAbsent(aliases.optString(aliasIndex).lowercase(Locale.ROOT), field)
            }
            aliasFields.putIfAbsent(entry.optString("value").lowercase(Locale.ROOT), field)
        }

        return buildList {
            fun addOther(raw: String) {
                val value = raw.trim('.')
                if (value.isNotBlank()) add(MovieNamingReviewParameter("other", value))
            }
            var end = 0
            for (match in releaseParameters.findAll(version)) {
                addOther(version.substring(end, match.range.first))
                val value = match.value
                val field = aliasFields[value.lowercase(Locale.ROOT)]
                    ?: if (displayBitDepth.matches(value)) "bitDepth" else "other"
                add(MovieNamingReviewParameter(field, value))
                end = match.range.last + 1
            }
            addOther(version.substring(end))
        }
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
        val input = ids.replace(stem, " ")
        val blocked = BooleanArray(input.length)
        fun boundary(i: Int) = i !in input.indices || input[i] in boundaries
        val words = title.split(Regex("[ ._-]+")).filter { it.isNotBlank() }
        if (words.isNotEmpty()) {
            val identity = Regex(words.joinToString("[ ._-]+") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
            identity.findAll(input).firstOrNull { boundary(it.range.first - 1) && boundary(it.range.last + 1) }
                ?.range?.forEach { blocked[it] = true }
        }
        data class Token(val group: Int, val rank: Int, val canonical: String)
        val aliases = mutableMapOf<String, Token>()
        var longest = 0
        for (i in 0 until fields.length()) {
            val values = fields.getJSONObject(i).getJSONArray("values")
            require(values.length() in 1..256)
            for (j in 0 until values.length()) {
                val row = values.getJSONArray(j)
                require(row.length() in 1..64)
                val token = Token(i, j, row.getString(0))
                for (k in 0 until row.length()) {
                    val alias = row.getString(k)
                    require(alias.length in 1..48 && aliases.size < 4096)
                    aliases.putIfAbsent(alias.lowercase(Locale.ROOT), token)
                    longest = maxOf(longest, alias.length)
                }
            }
        }
        val hits = List(fields.length()) { linkedMapOf<String, Token>() }
        var start = 0
        while (start < input.length) {
            if (!blocked[start] && boundary(start - 1) && !boundary(start)) {
                for (end in minOf(input.length, start + longest) downTo start + 1) {
                    if (!boundary(end)) continue
                    val token = aliases[input.substring(start, end).lowercase(Locale.ROOT)] ?: continue
                    if ((start until end).any { blocked[it] }) continue
                    hits[token.group].putIfAbsent(token.canonical, token)
                    start = end - 1
                    break
                }
            }
            start++
        }
        val review = mutableListOf<MovieNamingReviewParameter>()
        for (i in hits.indices) {
            val spec = fields.getJSONObject(i)
            val items = hits[i].values
            val selected = if (spec.optBoolean("firstOnly")) listOfNotNull(items.minByOrNull { it.rank }) else items
            for (item in selected) {
                val previous = review.lastOrNull()
                if (previous != null && spec.optString("joinPrevious") == previous.field) {
                    review[review.lastIndex] = previous.copy(value = previous.value + spec.getString("separator") + item.canonical)
                } else review.add(MovieNamingReviewParameter(spec.getString("field"), item.canonical))
            }
        }
        val version = review.joinToString(policy.getString("fieldSeparator")) { it.value }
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
        if (policy.has("orderedFields"))
            return orderedPlan(policy, sourceStem, title, folder, ext, sourceName, tmdbId, idPattern)

        val releaseParameters = policy.optString("releaseParameterPattern")
            .takeIf { it.isNotEmpty() }
            ?.let { pattern(it, maxLength = 1024) }
        val yearToken = pattern(policy.getString("yearPattern"))
        val editionId = pattern(policy.getString("editionIdPattern"), RegexOption.IGNORE_CASE)
        val editions = pattern(policy.getString("editionPattern"))
        val preserve = policy.getJSONArray("preserveTokens")
        require(preserve.length() <= 8)
        val preserveTokens = (0 until preserve.length()).map { pattern(preserve.getString(it)) }
        // Older signed profiles have no cleanup rule. Apply a declared rule only at the end.
        val trailingNoise = policy.optString("trailingNoisePattern")
            .takeIf { it.isNotEmpty() }
            ?.let { pattern(it).find(sourceStem) }
        val raw = if (trailingNoise != null && trailingNoise.range.last == sourceStem.lastIndex)
            sourceStem.substring(0, trailingNoise.range.first)
        else sourceStem
        val notes = mutableListOf<String>()

        val editionOriginal = editionId.find(raw)?.value
        val edition = editions.find(raw)?.value?.trim(' ', '.', '_', '-')
        val editionTag = when {
            editionOriginal != null -> " " + editionOriginal
            !edition.isNullOrBlank() ->
                render(policy.getString("editionTemplate"),
                    mapOf("edition" to MediaScrapeNaming.safeTitle(edition).take(48)))
            else -> ""
        }
        val base = folder + editionTag

        // Use the confirmed work identity while retaining the remaining source release data.
        val embeddedIds = idPattern.findAll(raw).map { hit ->
            hit.groupValues[1].ifBlank { hit.groupValues[2] }.toIntOrNull()
        }.toList()
        if (embeddedIds.any { it != tmdbId })
            notes.add("原文件名包含不同的 TMDB ID；以人工确认的身份为准，请核对")
        val withoutId = idPattern.replace(raw, "").trim()
        val found = yearToken.find(withoutId)
        val titleTail = if (found == null) afterConfirmedTitle(withoutId, title) else null
        val sourceTail = when {
            raw.equals(base, ignoreCase = true) -> ""
            raw.startsWith(base + suffixPrefix, ignoreCase = true) ->
                raw.substring(base.length + suffixPrefix.length)
            raw.equals(folder, ignoreCase = true) -> ""
            raw.startsWith(folder + suffixPrefix, ignoreCase = true) ->
                raw.substring(folder.length + suffixPrefix.length)
            found != null -> withoutId.substring(found.range.last + 1)
            titleTail != null -> titleTail
            else -> {
                if (releaseParameters == null) {
                    notes.add("原名缺少年份且无法可靠区分片名和版本信息；残留内容已保留，请审核")
                    withoutId
                } else {
                    notes.add("原名缺少年份且无法可靠区分片名和版本信息，请核对原文件名")
                    ""
                }
            }
        }
        if (found != null && !found.value.contains(year.toString()) &&
            !raw.startsWith(folder, ignoreCase = true))
            notes.add("原文件名年份与已确认的 TMDB 年份不同，请审核身份")

        // Editions have an explicit metadata tag, so leave that text out of the suffix.
        var suffix = sourceTail.trim(' ', '.', '-', '_')
        if (editionOriginal != null)
            suffix = suffix.replace(editionOriginal, "", ignoreCase = true)
        else if (!edition.isNullOrBlank())
            suffix = suffix.replace(edition, "", ignoreCase = true)
        suffix = suffix.trim(' ', '.', '-', '_')
        if (releaseParameters != null) {
            suffix = releaseParameters.findAll(suffix).joinToString(".") { it.value }
        }
        // Parts and extras located BEFORE a source year must also survive.
        for (token in preserveTokens.mapNotNull { it.find(raw)?.value?.trim(' ', '.', '_', '-') }) {
            if (token.isNotBlank() && !suffix.contains(token, ignoreCase = true))
                suffix += (if (suffix.isBlank()) "" else ".") + token
        }
        require(suffix.none { it.isISOControl() || it in "<>:\"/\\|?*" }) {
            "发布信息含文件系统非法字符；保留原文件，请人工核对命名"
        }
        val version = normalizeKnownTokens(suffix, policy.getJSONArray("normalize"))
        val filename = base + (if (version.isBlank()) "" else suffixPrefix + version) +
            "." + ext
        require(filename.length <= 240) {
            "完整保留发布信息后文件名超过 240 字符；禁止静默截断，请人工调整"
        }
        return ScrapeReadyMovieName(folder, filename,
            version.ifBlank { null }, tmdbId, sourceName, notes,
            reviewParameters = reviewParameters(version, releaseParameters, profile.optJSONArray("entries")))
    }
}
