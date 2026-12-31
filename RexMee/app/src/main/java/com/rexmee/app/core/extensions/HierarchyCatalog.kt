package com.rexmee.app.core.extensions

import com.rexmee.app.core.MovieTitleChoice
import org.json.JSONObject
import java.net.URLEncoder

internal data class CatalogOption(val id: Int, val title: String, val year: String,
    val original: String, val poster: String?, val complete: Boolean,
    val choices: List<MovieTitleChoice>, val score: Int? = null, val exact: Boolean = false) {
    fun names(fields: List<String>) = fields.flatMap {
        when (it) {
            "title" -> listOf(title)
            "original" -> listOf(original)
            else -> error("未知名称线索")
        }
    }.filter { it.isNotBlank() }
}
internal data class SeasonCandidate(val number: Int, val label: String)

internal data class CatalogPath(val root: Map<String,String>, val branch: Map<String,String>,
    val leaves: List<Map<String,String>>, val option: CatalogOption)

/** Bounded read-only projection. The transport never receives a plugin URL or headers. */
internal class HierarchyCatalog(raw: String, language: String, private val read: (String) -> String) {
    private val rule = hierarchyData(raw)
    init { require(rule.getString("root").endsWith("append_to_response=translations")) { "请更新 TMDB 至 1.7.0" } }
    private val lookup = CatalogLookup(rule)
    private val fields = rule.getJSONObject("fields")
    private val original = language == rule.getString("originalChoice")
    private val locale = if (original) rule.getString("originalLocale") else language
    private val responses = mutableMapOf<String,JSONObject>()
    private fun call(key: String, vararg pairs: Pair<String,String>): JSONObject {
        val args = mapOf("locale" to locale, *pairs).mapValues { URLEncoder.encode(it.value,"UTF-8") }
        val route = rule.getString(key).expand(args)
        return response(route)
    }
    private fun response(route: String): JSONObject {
        return responses.getOrPut(route) {
            require(responses.size < 256) { "本批查询过多，请缩小范围" }
            JSONObject(read(route))
        }
    }
    private fun values(o: JSONObject): Map<String,String> = buildMap {
        for (key in fields.keys()) {
            val raw = o.opt(fields.getString(key))
            if (raw is String || raw is Int || raw is Long) put(key,raw.toString().trim())
        }
    }
    private fun Map<String,String>.number(key: String): Int =
        getValue(key).toIntOrNull() ?: error("目录对象缺少有效编号")
    private fun Map<String,String>.id() = number("id").also { require(it > 0) }
    private fun title(v: Map<String,String>) = v[if (original) "original" else "title"].orEmpty()
    fun find(external: String) = lookup.resolve("tv",external,locale) { response(it).toString() }
    private val candidates = mutableMapOf<Pair<String,Int?>,List<CatalogOption>>()
    fun search(source: IndexedSource): List<CatalogOption> {
        require(source.query.length in 1..180) { "缺少作品名，请核对原文件或目录" }
        return candidates.getOrPut(source.query.lowercase() to source.year) {
            val args = mapOf("query" to source.query,"locale" to locale).mapValues { URLEncoder.encode(it.value,"UTF-8") }
            val page = response(rule.getString("search").expand(args) + lookup.year("tv",source.year))
            val hits = page.rows(rule.getString("results"))
            val limit = rule.getInt("maxResults").also { require(it in 1..50) }
            val complete = hits.size <= limit && page.optInt(rule.getString("pages"),1) <= 1
            hits.take(limit).distinctBy { values(it).id() }.map { hit ->
                option(hit,values(hit),complete)
            }
        }
    }

    private fun option(detail: JSONObject, v: Map<String,String>, complete: Boolean): CatalogOption {
        val spec = requireNotNull(rule.optJSONObject("titles")) { "请更新 TMDB 的剧集片名规则" }
        val rows = detail.optJSONObject(spec.getString("container"))?.rows(spec.getString("rows")).orEmpty()
        val name = v["title"].orEmpty()
        require(name.isNotBlank()) { "作品缺少名称" }
        val choices = buildList {
            fun record(key: String, label: String, raw: String?) {
                val value = raw?.trim() ?: return
                if (value.length in 1..180 && value.none { it.isISOControl() })
                    add(MovieTitleChoice(key,value,label))
            }
            record(rule.getString("originalChoice"),"原名",v["original"])
            for (item in spec.rows("locales")) {
                val value = item.words("regions").firstNotNullOfOrNull { region ->
                    rows.firstOrNull { row ->
                        row.opt(spec.getString("region")) == region &&
                            row.opt(spec.getString("language")) == item.getString("language")
                    }?.optJSONObject(spec.getString("payload"))?.opt(spec.getString("field"))
                        ?.let { it as? String }?.takeIf { it.isNotBlank() }
                }
                val key = item.getString("key")
                record(key,item.getString("label"),value ?: name.takeIf { key == locale })
            }
        }
        return CatalogOption(v.id(),name,v["premiere"].orEmpty().take(4),v["original"].orEmpty(),
            v["poster"]?.takeIf { image(it) != null },complete,choices)
    }

    /** Exhaust the authoritative regular seasons before deciding uniqueness.
     * A malformed/incomplete response is not evidence that another season wins. */
    fun seasons(id: Int, source: IndexedSource): List<SeasonCandidate> {
        require(id > 0 && source.branch == UNRESOLVED_SEASON)
        val key = "id" to id.toString()
        val detail = call("root",key)
        require(values(detail).id() == id) { "作品身份不符" }
        val refs = detail.rows(rule.getString("branches")).map(::values)
        require(refs.size <= 128 && refs.map { it.number("branch") }.distinct().size == refs.size &&
            refs.map { it.id() }.distinct().size == refs.size && refs.all { it.number("branch") >= 0 }) {
            "季目录不完整或编号冲突"
        }
        return refs.filter { it.number("branch") > 0 }.mapNotNull { ref ->
            val season = ref.number("branch")
            val detailBranch = call("branch",key,"branch" to season.toString())
            val branch = values(detailBranch)
            require(branch.id() == ref.id() && branch.number("branch") == season) { "季目录身份冲突" }
            val members = detailBranch.rows(rule.getString("leaves")).map(::values)
            val numbers = members.map { it.number("leaf") }
            require(numbers.distinct().size == numbers.size && members.map { it.id() }.distinct().size == members.size &&
                members.all { it.number("branch") == season && ("root" !in it || it.number("root") == id) }) {
                "集目录身份或编号冲突"
            }
            if (source.numbers.all { it in numbers }) SeasonCandidate(season,
                branch["title"].orEmpty()) else null
        }.sortedBy { it.number }
    }

    fun resolve(id: Int, source: IndexedSource, confirmed: CatalogOption? = null,
                selection: MovieTitleChoice? = null): CatalogPath {
        require(id > 0)
        val key = "id" to id.toString()
        val detail = call("root",key)
        val work = values(detail)
        require(work.id() == id && title(work).isNotBlank()) { "作品身份或片名不符" }
        val year = work["premiere"].orEmpty().take(4)
        require(year.toIntOrNull() != null) { "缺少权威首播年" }
        if (confirmed != null) require(confirmed.id == id && confirmed.year == year &&
            confirmed.title == work["title"] && (confirmed.original.isBlank() || confirmed.original == work["original"].orEmpty())) {
            "候选身份已变化，请重新审核"
        }
        val option = option(detail,work,confirmed?.complete ?: true)
        require(selection == null || selection in option.choices) { "片名候选已变化，请重新审核" }
        val selectedTitle = selection?.title ?: title(work)
        val ref = detail.rows(rule.getString("branches")).map(::values)
            .singleOrNull { it.number("branch") == source.branch } ?: error("未找到唯一上级目录记录")
        val branch = call("branch",key,"branch" to source.branch.toString())
        val group = values(branch)
        require(group.id() == ref.id() && group.number("branch") == source.branch) { "目录身份发生冲突" }
        val members = branch.rows(rule.getString("leaves")).map(::values)
        val leaves = source.numbers.map { number ->
            val row = members.singleOrNull { it.number("leaf") == number } ?: error("编号 $number 缺失或重号")
            require(row.number("branch") == source.branch && ("root" !in row || row.number("root") == id) &&
                members.count { it.id() == row.id() } == 1) { "成员身份冲突" }
            row + ("workTitle" to selectedTitle)
        }
        return CatalogPath(work + mapOf("year" to year,"title" to selectedTitle),group,leaves,option)
    }
    fun image(path: String?): String? {
        if (path.isNullOrBlank() || !path.matches(Regex("/[A-Za-z0-9_-]{5,160}[.](?:jpg|jpeg|png|webp)"))) return null
        return rule.getString("imageBase") + path
    }
}
