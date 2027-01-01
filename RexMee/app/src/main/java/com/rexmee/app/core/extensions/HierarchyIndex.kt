package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject

internal fun JSONObject.rows(key: String): List<JSONObject> = getJSONArray(key).let { a ->
    require(a.length() <= 10000)
    List(a.length()) { a.getJSONObject(it) }
}

internal fun JSONObject.words(key: String): List<String> = getJSONArray(key).let { a ->
    require(a.length() in 1..32)
    List(a.length()) { a.getString(it) }
}

internal fun hierarchyData(raw: String): JSONObject = JSONObject(raw).also {
    require(raw.length <= 32768 && it.get("schemaVersion") == 1 && it.optInt("revision") == 2) { "层级规则版本不兼容" }
}

private val field = Regex("[{]([a-zA-Z]+)[}]")
internal fun String.expand(values: Map<String,String>) =
    field.replace(this) { values.getValue(it.groupValues[1]) }

internal fun String.component() = also { name ->
    require(name.length in 1..240 && name != "." && name != ".." &&
        name.none { it.isISOControl() || it in "<>:\"/\\|?*" }) { "目标名称无效或过长" }
}

internal const val UNRESOLVED_SEASON = -1

internal data class IndexedSource(val file: ScannedCloudItem, val branch: Int, val numbers: IntRange,
    val query: String, val year: Int?, val nested: Boolean, val container: ScannedCloudItem?,
    val clues: List<String>, val type: String = "tv",
    val external: Set<String> = emptySet(), val alternate: String? = null, val seasonInferred: Boolean = false)

internal data class IndexedName(val work: String, val branch: String, val number: String,
    val index: String, val filename: String, val shared: ScrapeReadyMovieName, val title: String, val year: Int)

/** Generic capture and template interpreter. All index syntax comes from the named
 * provider. The original naming plan is the only source of parameter tokens. */
internal class HierarchyIndex(raw: String, private val profile: String) {
    private val data = hierarchyData(raw)
    private fun pattern(key: String) = Regex(data.getString(key).also { require(it.length in 1..512) })
    private val separators = pattern("normalize")
    private val form = java.text.Normalizer.Form.valueOf(data.getString("unicode"))
    fun normalized(value: String) = separators.replace(java.text.Normalizer.normalize(value,form)," ").trim()
    fun key(value: String) = normalized(value).lowercase(java.util.Locale.ROOT)
    private val marker = pattern("marker")
    private val context = pattern("context")
    private val branchOnly = pattern("branchOnly")
    private val suspect = pattern("suspect")
    private val excluded = pattern("excluded")
    private val ambiguous = pattern("ambiguous")
    private val parameters = FilenameParameters.load(profile)
    private val parser = requireNotNull(parameters.identity) { FilenameParameters.UPDATE }
    private val parsed = mutableMapOf<String,WorkEvidence>()
    private fun evidence(text: String) = parsed.getOrPut(text) {
        requireNotNull(parameters.identify(text))
    }
    private val width = data.getInt("width").also { require(it in 1..6) }
    private val limit = data.getInt("maxSpan").also { require(it in 1..1000) }

    private val ranking by lazy {
        parseMovieCandidatePolicy(requireNotNull(data.optJSONObject("ranking")) {
            "请更新 Media Intelligence 的剧集匹配规则"
        },"tv")
    }

    fun scored(source: IndexedSource, option: CatalogOption): CatalogOption {
        require(data.optJSONObject("ranking") != null && data.optJSONArray("scoreNames") != null) {
            "请更新 Media Intelligence 的剧集匹配规则"
        }
        val queries = source.clues.map(::normalized).filter { it.isNotBlank() }
        if (queries.isEmpty()) return option
        val fields = data.words("scoreNames")
        require(fields == listOf("title","original")) { "请更新 Media Intelligence 至 1.14.0" }
        val names = option.names(fields).map(::normalized)
        if (names.isEmpty()) return option
        val title = DiscoveryTitle(option.id,option.title,option.original,"",option.year,null,option.poster,"tv")
        val hints = AutoMovieSearchHints(source.year ?: 0,source.query,queries,source.file.name)
        return option.copy(score=ranking.score(title,hints,names),
            exact=source.year != null && source.year == option.year.toIntOrNull() &&
                names.any { key(it) == key(source.query) })
    }

    fun claims(file: ScannedCloudItem): Boolean =
        marker.containsMatchIn(file.name) || context.containsMatchIn(file.name) || suspect.containsMatchIn(file.name) ||
            context.containsMatchIn(file.path.substringBeforeLast('/').substringAfterLast('/'))

    private data class Numbering(val before: String, val seasons: Set<Int>, val episodes: IntRange, val suffix: String)

    // Share the signed captures, span and ambiguity checks without asking the
    // title parser or catalog to interpret a subtitle's unrelated stem.
    private fun numbering(stem: String, contextNames: List<String>): Numbering {
        val hit = marker.findAll(stem).singleOrNull() ?: error("编号缺失、多段或不明确")
        val suffix = stem.substring(hit.range.last + 1)
        require(!ambiguous.containsMatchIn(suffix) && !suspect.containsMatchIn(suffix)) { "范围或编号不明确" }
        val groups = hit.groupValues
        val captures = data.rows("captures").filter { groups[it.getInt("leaf")].isNotEmpty() }
        val first = captures.map { groups[it.getInt("leaf")].toInt() }.distinct().single()
        val last = captures.mapNotNull { it.optInt("end").takeIf { n -> n > 0 } }
            .mapNotNull { groups[it].toIntOrNull() }.distinct().singleOrNull()
        require(first > 0 && (last == null || last > first && last - first < limit)) { "连续编号无效" }
        val before = stem.take(hit.range.first)
        val keys = captures.mapNotNull { groups[it.getInt("branch")].toIntOrNull() }.toMutableSet()
        for (text in listOf(before) + contextNames) {
            for (m in context.findAll(text)) keys.add(m.groupValues.drop(1).single { it.isNotEmpty() }.toInt())
        }
        require(keys.size <= 1) { "季号与目录冲突" }
        return Numbering(before,keys,first..(last ?: first),suffix)
    }

    fun subtitleEpisode(name: String, season: Int): Int? = runCatching {
        val stem = name.substringBeforeLast('.')
        val number = numbering(stem,emptyList())
        require(!suspect.containsMatchIn(context.replace(number.before," ")) && !context.containsMatchIn(number.suffix))
        require(number.seasons.all { it == season })
        number.episodes.singleOrNull()
    }.getOrNull()

    fun parse(file: ScannedCloudItem, parents: List<ScannedCloudItem>, identity: Regex): IndexedSource {
        require(!excluded.containsMatchIn(file.path)) { "额外内容，保持原样" }
        val stem = file.name.substringBeforeLast('.')
        val (before,keys,numbers) = numbering(stem,parents.map { it.name })
        val parent = parents.firstOrNull()
        val nested = parent != null && context.containsMatchIn(parent.name)
        val source = parents.getOrNull(if (nested) 1 else 0)
        val branch = keys.singleOrNull() ?: run {
            require(data.optString("missingBranch") == "verifiedCatalog") { "请更新 Media Intelligence 的缺失季号规则" }
            UNRESOLVED_SEASON
        }
        require(identity.pattern == parameters.ids.pattern) { "请同步更新作品识别插件" }
        val raw = mapOf("file" to before, "branch" to parent?.name?.takeIf { nested },
            "work" to source?.name)
        val dates = mutableMapOf<String,Int>()
        val hints = data.words("clues").flatMap { kind ->
            val clue = raw.getValue(kind) ?: return@flatMap emptyList()
            if (kind == "branch" && branchOnly.matches(clue)) return@flatMap emptyList()
            val text = context.replace(clue," ")
            val result = evidence(text)
            if (kind in data.words("yearHints")) result.yearSpan?.let { span ->
                val date = text.substring(span).toInt()
                for (name in result.titles) {
                    val prior = dates.put(key(name),date)
                    require(prior == null || prior == date) { "首播年份冲突" }
                }
            }
            result.titles.map(::normalized)
        }.filter { it.isNotBlank() }.distinctBy(::key)
        val query = hints.firstOrNull().orEmpty()
        val ids = (parents.map { it.name } + stem).flatMap { parser.externalIds(it) }.toSet()
        // A generic container is not an alternate series name. Require a season
        // context or a work clue corroborated by the selected member.
        val alternate = hints.drop(1).firstOrNull { clue ->
            nested && source != null && key(clue) == key(source.name) ||
                key(clue) in key(query).split(" ") || key(query).startsWith(key(clue) + " ")
        }
        return IndexedSource(file,branch,numbers,query,dates[key(query)],nested,source,hints,
            external=ids,alternate=alternate)
    }

    fun overlaps(row: HierarchyItem, other: ScannedCloudItem, parents: List<ScannedCloudItem>,
                 identity: Regex): Boolean {
        val parsed = runCatching { parse(other,parents,identity) }.getOrNull() ?: return claims(other)
        if (parsed.branch != row.source.branch) return true
        if (parsed.numbers.last < row.source.numbers.first || parsed.numbers.first > row.source.numbers.last) return false
        return versionConflict(row,other)
    }

    fun versionConflict(row: HierarchyItem, other: ScannedCloudItem): Boolean {
        val prior = row.name.shared.versionLabel ?: return true
        val label = MovieNamingRuleEngine.plan(profile,other.name,row.name.title,
            row.name.year,row.name.shared.metadataId).versionLabel
        return label == null || label == prior
    }

    fun name(source: IndexedSource, title: String, year: Int, id: Int): IndexedName {
        require(source.branch >= 0) { "季号未核实" }
        val shared = MovieNamingRuleEngine.plan(profile,source.file.name,title,year,id)
        fun number(n: Int) = n.toString().padStart(width,'0')
        val values = mutableMapOf("work" to shared.folder,"branch" to number(source.branch),
            "leaf" to number(source.numbers.first),"end" to number(source.numbers.last))
        val key = if (source.numbers.first == source.numbers.last) "single" else "range"
        val index = data.getString(key).expand(values)
        values["index"] = index
        val filename = data.getString("stem").expand(values) + shared.filename.removePrefix(shared.folder)
        return IndexedName(shared.folder,data.getString("branch").expand(values).component(),
            values.getValue("branch"),index,filename.component(),shared,title,year)
    }
}
