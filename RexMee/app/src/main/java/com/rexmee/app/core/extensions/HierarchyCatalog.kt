package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.net.URLEncoder

internal data class CatalogOption(val id: Int, val title: String, val year: String)
internal data class CatalogPath(val root: Map<String,String>, val branch: Map<String,String>,
    val leaves: List<Map<String,String>>)

/** Bounded read-only projection. The transport never receives a plugin URL or headers. */
internal class HierarchyCatalog(raw: String, language: String, private val read: (String) -> String) {
    private val rule = hierarchyData(raw)
    private val fields = rule.getJSONObject("fields")
    private val original = language == rule.getString("originalChoice")
    private val locale = if (original) rule.getString("originalLocale") else language
    private val responses = mutableMapOf<String,JSONObject>()
    private fun call(key: String, vararg pairs: Pair<String,String>): JSONObject {
        val args = mapOf("locale" to locale, *pairs).mapValues { URLEncoder.encode(it.value,"UTF-8") }
        val route = rule.getString(key).expand(args)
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
    fun search(source: IndexedSource): List<CatalogOption> {
        require(source.query.length in 1..180) { "缺少作品名，请核对原文件或目录" }
        return call("search","query" to source.query).rows(rule.getString("results"))
            .take(rule.getInt("maxResults").also { require(it in 1..50) }).mapNotNull { obj ->
                val v = values(obj)
                val name = title(v)
                val year = v["premiere"].orEmpty().take(4)
                if (name.isBlank() || year.toIntOrNull() == null) null else CatalogOption(v.id(),name,year)
            }.distinctBy { it.id }.sortedByDescending { it.year.toInt() == source.year }
    }

    fun resolve(id: Int, source: IndexedSource): CatalogPath {
        require(id > 0)
        val key = "id" to id.toString()
        val detail = call("root",key)
        val work = values(detail)
        require(work.id() == id && title(work).isNotBlank()) { "作品身份或片名不符" }
        val year = work["premiere"].orEmpty().take(4)
        require(year.toIntOrNull() != null) { "缺少权威首播年" }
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
            row + ("workTitle" to title(work))
        }
        return CatalogPath(work + mapOf("year" to year,"title" to title(work)),group,leaves)
    }
    fun image(path: String?): String? {
        if (path.isNullOrBlank() || !path.matches(Regex("/[A-Za-z0-9_-]{5,160}[.](?:jpg|jpeg|png|webp)"))) return null
        return rule.getString("imageBase") + path
    }
}
