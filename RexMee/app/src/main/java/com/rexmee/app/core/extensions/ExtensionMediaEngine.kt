package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.util.Locale

/**
 * M6-101C. Host-owned, deterministic interpreter of SIGNED declarative media rules.
 * No arbitrary script, native module, media stream access or cloud operation.
 *
 * A naming-capable package must provide the shared parameter contract.
 * Earlier parse-only samples have no authority to produce names.
 */
data class FilenameTag(
    val field: String, val canonical: String, val original: String,
    val start: Int, val endExclusive: Int
)
data class FilenameUnknown(val original: String, val start: Int, val endExclusive: Int)
data class FilenameAnalysis(
    val pluginId: String,
    val pluginVersion: String,
    val capability: String,
    val originalName: String,
    val title: String,
    val year: Int?,
    val extension: String,
    val originalSuffix: String,
    val tags: List<FilenameTag>,
    val unknownTokens: List<FilenameUnknown>,
    val evidence: String = "filename",
    val searchTitles: List<String> = listOf(title),
    val parameters: Map<String, String>? = null
) {
    /** Best-effort filename inference, never a claim about the file's real streams. */
    fun fields(): Map<String, String> =
        parameters ?: tags.filter { it.field != "tag" }.associate { it.field to it.canonical }
}

object ExtensionMediaEngine {
    const val PARSE = "media.filename.parse"

    private val yearPattern = Regex("(?<![0-9])(?:19[0-9]{2}|20[0-9]{2})(?![0-9])")
    private val fieldNames = setOf("resolution", "source", "videoCodec", "audio", "spatialAudio", "hdr",
        "edition", "releaseGroup", "tag")

    private data class Rule(val field: String, val value: String, val aliases: List<String>)
    private data class Config(
        val rules: List<Rule>,
        val parameters: FilenameParameters?,
        val leadingLabelTokens: Set<String>,
        val separateLeadingHanTitle: Boolean
    )

    private fun config(data: String): Config {
        require(data.length <= 256 * 1024) { "媒体解析规则过大" }
        val json = JSONObject(data)
        val rules = mutableListOf<Rule>()
        val parameters = if (json.has("movieNaming") || json.optInt("schemaVersion") == 2)
            FilenameParameters.load(data) else null
        if (parameters == null && json.has("entries")) {
            require(json.optInt("schemaVersion", -1) == 1) { "不支持的媒体规则版本" }
            val entries = json.getJSONArray("entries")
            require(entries.length() in 1..128) { "媒体规则数量无效" }
            for (i in 0 until entries.length()) {
                val entry = entries.getJSONObject(i)
                require(entry.keys().asSequence().toSet() == setOf("field", "value", "aliases")) {
                    "媒体规则字段无效"
                }
                val field = entry.getString("field")
                require(field in fieldNames) { "未知媒体标签类型" }
                val value = entry.getString("value")
                val aliasesArray = entry.getJSONArray("aliases")
                require(aliasesArray.length() in 1..12) { "媒体别名数量无效" }
                val aliases = (0 until aliasesArray.length()).map { aliasesArray.getString(it) }
                rules += Rule(field, value, aliases)
            }
        } else if (parameters == null) {
            // Preserve the already released M6-101B signed demo plugin format.
            require(json.keys().asSequence().toSet() == setOf("tokens")) { "媒体规则格式无效" }
            val tokens = json.getJSONObject("tokens")
            val names = tokens.keys().asSequence().toList().sorted()
            require(names.size in 1..128) { "媒体规则数量无效" }
            names.forEach { name ->
                val value = tokens.getString(name)
                // Untyped demo data can report literal evidence only.
                rules += Rule("tag", value, listOf(name))
            }
        }
        require(rules.sumOf { it.aliases.size } <= 512) { "媒体规则别名超限" }
        for (rule in rules) {
            require(rule.value.length in 1..48 && rule.value.none { it.isISOControl() || it == '/' || it == '\\' }) {
                "媒体标签标准值无效"
            }
            rule.aliases.forEach { alias ->
                require(alias.length in 2..48 && alias.first().isLetterOrDigit() &&
                    alias.last().isLetterOrDigit() &&
                    alias.none { it.isISOControl() || it == '/' || it == '\\' }) {
                    "媒体规则别名无效"
                }
            }
        }
        val search = json.optJSONObject("search")
        val leadingTokens = search?.optJSONArray("leadingLabelTokens")
        require((leadingTokens?.length() ?: 0) <= 48) { "片名前缀词条过多" }
        val labelTokens = (0 until (leadingTokens?.length() ?: 0)).map { index ->
            val token = requireNotNull(leadingTokens).getString(index)
            require(token.length in 1..24 && token.none { it.isWhitespace() || it.isISOControl() }) {
                "片名前缀词条无效"
            }
            token.lowercase(Locale.ROOT)
        }.toSet()
        return Config(rules, parameters, labelTokens,
            search?.optBoolean("separateLeadingHanTitle", false) ?: false)
    }

    private val leadingLabel = Regex("""^\[([^\[\]]{1,96})\][ ._\-]*""")
    private val leadingHanTitle = Regex("""^([\p{IsHan}·]+(?: *\d{1,2})?) +(.+)$""")

    private fun searchTitles(rawHead: String, cfg: Config): List<String> {
        var head = rawHead.trimStart(' ', '.', '_', '-')
        // The signed bilingual search option also applies to adjacent release fields.
        // Recognize the pair only before a known technical tag. Keep [REC] intact.
        if (cfg.separateLeadingHanTitle) {
            val fields = Regex("""\[([^\[\]]{1,96})\]""").findAll(head).take(16).toList()
            val boundary = fields.indexOfFirst { field ->
                cfg.parameters?.recognizes(field.groupValues[1]) ?: cfg.rules.any { rule -> rule.aliases.any { it.equals(field.groupValues[1], true) } }
            }
            if (boundary >= 2 && fields.first().range.first == 0 &&
                fields.take(boundary + 1).zipWithNext().all { (a,b) -> a.range.last + 1 == b.range.first }) {
                val pair = fields.take(boundary).map { it.groupValues[1].trim() }.windowed(2)
                    .singleOrNull { (cn,en) ->
                        cn.matches(Regex("""[\p{IsHan}·0-9 ]+""")) && !cn.endsWith("字幕组") &&
                            en.matches(Regex("""[A-Za-z][A-Za-z0-9 ._'-]+""")) &&
                            cfg.parameters?.recognizes(en) != true
                    }
                if (pair != null) return pair.map { it.replace(Regex("[._ ]+"), " ") }
            }
        }
        while (cfg.leadingLabelTokens.isNotEmpty()) {
            val match = leadingLabel.find(head) ?: break
            val tokens = match.groupValues[1].trim().lowercase(Locale.ROOT).split(Regex("\\s+"))
            if (tokens.any { it !in cfg.leadingLabelTokens }) break
            head = head.substring(match.range.last + 1)
        }
        val title = head.trim(' ', '.', '_', '-', '(').replace(Regex("[._ ]+"), " ")
        if (!cfg.separateLeadingHanTitle) return listOf(title)
        val bilingual = leadingHanTitle.find(title)
        if (bilingual != null && bilingual.groupValues[2].any { it in 'A'..'Z' || it in 'a'..'z' }) {
            return listOf(bilingual.groupValues[1], bilingual.groupValues[2])
        }
        return listOf(title)
    }

    fun run(
        filename: String,
        rulesJson: String,
        pluginId: String,
        pluginVersion: String,
        capability: String
    ): FilenameAnalysis {
        require(capability == PARSE) { "不支持的媒体能力" }
        require(filename.length in 1..1024 && filename.none {
            it == '/' || it == '\\' || it == '\n' || it == '\r' || it == '\u0000'
        }) { "请输入有效的文件名" }
        val cfg = config(rulesJson)
        val dot = filename.lastIndexOf('.')
        val extension = if (dot > 0 && dot < filename.length - 1 &&
            filename.substring(dot + 1).matches(Regex("(?i)[a-z0-9]{2,8}")))
            filename.substring(dot + 1) else ""
        val stem = if (extension.isNotEmpty()) filename.substring(0, dot) else filename
        val yearMatch = yearPattern.find(stem)
        val year = yearMatch?.value?.toIntOrNull()
        val head = if (yearMatch != null) stem.substring(0, yearMatch.range.first) else stem
        val title = head.trim(' ', '.', '_', '-').replace(Regex("[._ ]+"), " ")
        val queries = if (cfg.leadingLabelTokens.isEmpty() && !cfg.separateLeadingHanTitle)
            listOf(title) else searchTitles(head, cfg)
        val suffixStart = yearMatch?.range?.last?.plus(1) ?: stem.length
        val suffix = stem.substring(suffixStart)

        // Evidence retains original offsets, including aliases before a year marker.
        val result = cfg.parameters?.extract(stem)
        val matches = mutableListOf<FilenameTag>()
        val occupied = BooleanArray(stem.length)
        result?.evidence?.forEach { tag ->
            matches.add(tag)
            for (index in tag.start until tag.endExclusive) occupied[index] = true
        }
        // Parse-only archives predate the naming capability. Never use them for plans.
        data class Candidate(val start: Int, val end: Int, val rule: Rule, val alias: String)
        val candidates = mutableListOf<Candidate>()
        for (rule in cfg.rules) for (alias in rule.aliases) {
            val expression = Regex(
                "(?<![\\p{L}\\p{N}])" + Regex.escape(alias) + "(?![\\p{L}\\p{N}])",
                RegexOption.IGNORE_CASE
            )
            expression.findAll(stem, suffixStart).forEach { match ->
                if (match.range.first >= suffixStart) {
                    candidates += Candidate(match.range.first, match.range.last + 1, rule, alias)
                }
            }
        }
        // Preserve the original span for each parse-only sample entry.
        for (candidate in candidates.sortedWith(compareByDescending<Candidate> { it.end - it.start }
                .thenBy { it.start }.thenBy { it.rule.field }.thenBy { it.rule.value })) {
            if ((candidate.start until candidate.end).any { occupied[it] }) continue
            for (index in candidate.start until candidate.end) occupied[index] = true
            matches += FilenameTag(candidate.rule.field, candidate.rule.value,
                stem.substring(candidate.start, candidate.end), candidate.start, candidate.end)
        }
        // Release-group is an inference from the trailing "-Group", not stream data.
        // Never split a matched literal alias.
        if (result == null && year != null) {
            val tailHyphen = stem.lastIndexOf('-')
            if (tailHyphen >= suffixStart && !occupied[tailHyphen]) {
                val group = stem.substring(tailHyphen + 1)
                if (group.matches(Regex("[A-Za-z0-9]{2,24}")) &&
                    (tailHyphen + 1 until stem.length).none { occupied[it] }) {
                    matches += FilenameTag("releaseGroup", group, group,
                        tailHyphen + 1, stem.length)
                    for (index in tailHyphen + 1 until stem.length) occupied[index] = true
                }
            }
        }
        val sorted = matches.sortedWith(compareBy<FilenameTag> { it.start }.thenBy { it.endExclusive })
        val unknown = mutableListOf<FilenameUnknown>()
        // The original suffix is retained verbatim even when an unfamiliar token
        // contains dots, hyphens or other release annotations.
        if (year != null) {
            var pos = suffixStart
            while (pos < stem.length) {
                while (pos < stem.length && (occupied[pos] ||
                        stem[pos] == '.' || stem[pos] == '_' || stem[pos] == ' ' ||
                        stem[pos] == '-' || stem[pos] == '+')) pos++
                val start = pos
                while (pos < stem.length && !occupied[pos] &&
                    stem[pos] != '.' && stem[pos] != '_' && stem[pos] != ' ' &&
                    stem[pos] != '-' && stem[pos] != '+') pos++
                if (pos > start) unknown += FilenameUnknown(stem.substring(start, pos), start, pos)
            }
        }
        // Preserve dotted numeric continuations (e.g. an unknown AAC2.0 tag).
        // The entire verbatim suffix is retained independently in all cases.
        val combinedUnknown = mutableListOf<FilenameUnknown>()
        for (token in unknown) {
            val previous = combinedUnknown.lastOrNull()
            if (previous != null && previous.endExclusive + 1 == token.start &&
                stem[previous.endExclusive] == '.' &&
                previous.original.last().isDigit() &&
                token.original.all(Char::isDigit)) {
                combinedUnknown[combinedUnknown.lastIndex] = FilenameUnknown(
                    stem.substring(previous.start, token.endExclusive),
                    previous.start, token.endExclusive)
            } else combinedUnknown += token
        }
        return FilenameAnalysis(pluginId, pluginVersion, capability, filename,
            queries.first(), year, extension, suffix, sorted, combinedUnknown,
            searchTitles = queries, parameters = result?.groups?.mapValues {
                it.value.joinToString(requireNotNull(cfg.parameters).reviewSeparator)
            })
    }
}
