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
    val parameters: Map<String, String>? = null,
    val work: WorkEvidence? = null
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
        val parameters: FilenameParameters?
    )

    @Volatile private var compiled: Pair<String,Config>? = null

    private fun config(data: String): Config {
        require(data.length <= 256 * 1024) { "媒体解析规则过大" }
        compiled?.takeIf { it.first == data }?.let { return it.second }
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
        return Config(rules, parameters).also { compiled = data to it }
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
        val result = cfg.parameters?.extract(stem)
        val work = cfg.parameters?.identity?.parse(stem,requireNotNull(result).evidence)
        val marker = if (work != null) work.yearSpan else yearPattern.find(stem)?.range
        val year = marker?.let { stem.substring(it).toInt() }
        val queries = work?.titles ?: run {
            val head = stem.take(marker?.first ?: stem.length)
            listOf(head.trim(' ', '.', '_', '-').replace(Regex("[._ ]+"), " "))
        }
        val suffixStart = marker?.last?.plus(1) ?: stem.length
        val suffix = stem.substring(suffixStart)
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
            queries.firstOrNull().orEmpty(), year, extension, suffix, sorted, combinedUnknown,
            searchTitles = queries, work = work, parameters = result?.groups?.mapValues {
                it.value.joinToString(requireNotNull(cfg.parameters).reviewSeparator)
            })
    }
}
