package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject
import java.util.Locale

/**
 * Interpreter of the verified organizer work-plan recipe. The package supplies
 * routing, directory selection predicates and ordered plan phases. The host
 * supplies facts from complete directory listings and enforces write safety.
 * No built-in or compatibility recipe is used when the signed operation is absent.
 */
internal class WorkPlanPolicy private constructor(
    val packageHash: String,
    val protectedCategories: Set<String>,
    private val routes: Map<WorkTransfer.Action, Route>,
    private val reuseRules: List<Decision>,
    private val stagingRules: List<Decision>,
    val phases: List<String>,
    private val supplyLastExtension: String
) {
    data class Route(val source: String, val movieTarget: String?, val seriesTarget: String?,
                     val createTarget: Boolean, val transfer: String, val members: Boolean,
                     val folder: String, val stageMixedInside: Boolean)
    private data class Decision(val conditions: Map<String,Boolean>, val result: String)
    fun route(action: WorkTransfer.Action): Route = routes.getValue(action)

    fun destinationPath(action: WorkTransfer.Action, series: Boolean = false): String? =
        route(action).let { if (series) it.seriesTarget else it.movieTarget }

    fun destination(scan: DualScanResult, action: WorkTransfer.Action, series: Boolean = false): String? {
        val path = destinationPath(action,series) ?: return null
        val area = if (path.substringAfter('/').substringBefore('/') == scan.library.name)
            scan.library else scan.media
        require(area.complete && path.startsWith("/" + area.name)) { "目标目录未核实" }
        if (path == "/" + area.name) return requireNotNull(area.rootFid)
        return area.entries.singleOrNull { it.folder && it.path == path && it.area == area.name }?.fid
            ?: error("找不到唯一目标分类：$path")
    }

    private fun select(rules: List<Decision>, facts: Map<String,Boolean>): String =
        rules.firstOrNull { rule -> rule.conditions.all { (key,value) -> facts.getValue(key) == value } }
            ?.result ?: error("插件规则未产生有效决定")

    fun reuse(root: Boolean, dedicated: Boolean, emptyRetained: Boolean, members: Boolean): Boolean =
        select(reuseRules, mapOf("root" to root, "dedicated" to dedicated,
            "emptyRetained" to emptyRetained,"members" to members)) == "existing"

    fun stageInside(root: Boolean, reusable: Boolean, sameName: Boolean, differentTarget: Boolean,
                    insideAllowed: Boolean): Boolean =
        select(stagingRules, mapOf("root" to root,"reuse" to reusable,"sameName" to sameName,
            "differentTarget" to differentTarget,"insideAllowed" to insideAllowed)) == "source"

    fun supplyOrder(names: Set<String>): List<String> =
        names.sortedWith(compareBy<String> { it.endsWith(".$supplyLastExtension") }.thenBy { it })

    companion object {
        const val OPERATION = "workPlan"
        fun parse(json: String, hash: String): WorkPlanPolicy {
            val root = JSONObject(json)
            fun keys(o: JSONObject, expected: Set<String>) {
                require(o.keys().asSequence().toSet() == expected) { "作品计划字段不受支持" }
            }
            fun strings(o: JSONObject, key: String): List<String> {
                val a = o.getJSONArray(key)
                return (0 until a.length()).map { require(a.get(it) is String); a.getString(it) }
                    .also { require(it.isNotEmpty() && it.distinct().size == it.size) }
            }
            keys(root,setOf("schemaVersion","protectedCategories","actions","reuse","staging",
                "phases","supplyLastExtension","unknown","overwrite","delete"))
            require(root.get("schemaVersion") == 1 && root.getString("unknown") == "retain" &&
                root.get("overwrite") == false && root.get("delete") == false)
            val categories = strings(root,"protectedCategories").toSet()
            require(categories.size <= 32 && categories.all { it.isNotBlank() &&
                it == it.lowercase(Locale.ROOT) && '/' !in it && it.none(Char::isISOControl) })
            val rawRoutes = root.getJSONObject("actions")
            keys(rawRoutes,WorkTransfer.Action.entries.map { it.name }.toSet())
            fun path(o: JSONObject,key: String): String? {
                if (o.isNull(key)) return null
                val p = o.getString(key)
                val parts = p.removePrefix("/").split('/')
                require(p.startsWith('/') && parts.size in 1..2 &&
                    parts[0] in setOf("Library","Media") &&
                    (parts.size == 1 || parts[1].lowercase(Locale.ROOT) in categories))
                return p
            }
            fun bool(o: JSONObject,key: String): Boolean {
                require(o.get(key) is Boolean)
                return o.getBoolean(key)
            }
            val routes = WorkTransfer.Action.entries.associateWith { action ->
                val r = rawRoutes.getJSONObject(action.name)
                keys(r,setOf("source","movieTarget","seriesTarget","createTarget","transfer","members",
                    "folder","stageMixedInside"))
                val source = r.getString("source")
                val movie = path(r,"movieTarget")
                val series = path(r,"seriesTarget")
                val create = bool(r,"createTarget")
                val transfer = r.getString("transfer")
                val members = bool(r,"members")
                val folder = r.getString("folder")
                require(source in setOf("Library","Media") && transfer in setOf("always","different","never") &&
                    folder in setOf("existing","reviewed"))
                require(!create || movie?.removePrefix("/")?.contains('/') == true)
                require(transfer != "always" || movie != null)
                require(transfer != "never" || movie == null && series == null)
                Route(source,movie,series,create,transfer,members,folder,bool(r,"stageMixedInside"))
            }
            fun decisions(key: String, facts: Set<String>, outcomes: Set<String>): List<Decision> {
                val a = root.getJSONArray(key)
                require(a.length() in 1..16)
                return (0 until a.length()).map { i ->
                    val row = a.getJSONObject(i)
                    keys(row,setOf("when","result"))
                    val conditions = row.getJSONObject("when")
                    val values = conditions.keys().asSequence().associateWith { k ->
                        require(k in facts && conditions.get(k) is Boolean)
                        conditions.getBoolean(k)
                    }
                    Decision(values,row.getString("result").also { require(it in outcomes) })
                }
            }
            val reuse = decisions("reuse",setOf("root","dedicated","emptyRetained","members"),setOf("existing","new"))
            val staging = decisions("staging",setOf("root","reuse","sameName","differentTarget","insideAllowed"),setOf("source","parent"))
            val phases = strings(root,"phases")
            require(phases.toSet() == setOf("folder","members","supply","transfer") &&
                phases.first() == "folder" && phases.last() == "transfer")
            val last = root.getString("supplyLastExtension")
            require(last.matches(Regex("[a-z0-9]{1,8}")))
            return WorkPlanPolicy(hash,categories,routes,reuse,staging,phases,last)
        }
    }
}
