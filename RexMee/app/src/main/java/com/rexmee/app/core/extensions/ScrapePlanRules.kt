package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject
import java.util.Locale

/** ABI-1 interpreter for the signed Media Organizer standalone recipe.
 * The recipe selects scope, identity, slots, condition/action table and ordering.
 * No recipe => no plan; no native default recipe. */
internal class ScrapePlanRules private constructor(
    private val scope: String, private val root: String, private val identity: Regex,
    private val slots: List<Slot>, private val matrix: Map<String, ScrapeAction>,
    private val packageHash: String
) {
    private data class Slot(val key: String, val label: String, val names: List<String>, val kind: String)
    data class Subject(val movie: ScannedCloudItem, val folder: ScannedCloudItem,
        val rootFid: String, val inventory: Set<ScannedCloudItem>, val title: String,
        val year: Int, val tmdbId: Int, val retained: List<String>)

    fun identify(area: ScannedArea, chosen: ScannedCloudItem): Subject {
        require(area.complete && area.name == scope && !area.rootFid.isNullOrBlank()) {
            "作品目录清单不完整：" + area.message
        }
        val movie = area.entries.singleOrNull { !it.folder && it == chosen }
            ?: error("正片身份已变化，请重新审核")
        val folder = area.entries.singleOrNull { it.folder && it.fid == movie.parentFid }
            ?: error("作品目录不存在")
        require(folder.path.startsWith(root + "/") && MediaDirectoryRules.movieWorkFolder(folder.path) &&
            MediaDirectoryRules.video(movie.name) &&
            MediaDirectoryRules.movieVideoMatchesFolder(movie.name, folder.name)) {
            "必须选择已经整理到规范目录中的电影正片"
        }
        val match = identity.matchEntire(folder.name) ?: error("作品目录缺少可核实的 TMDB 身份")
        val title = match.groupValues[1]
        val year = match.groupValues[2].toInt()
        val id = match.groupValues[3].toInt()
        require(id > 0 && year in 1900..2099)
        val siblings = area.entries.filter { it.parentFid == folder.fid }
        val bundle = MovieOwnership.classify(movie, siblings, movie.name, id, folder.name, false)
        require(bundle.dedicated) { "当前目录有多部正片，不能确定共享资料归属" }
        return Subject(movie, folder, requireNotNull(area.rootFid), siblings.toSet(), title, year, id,
            bundle.retained.map { it.name })
    }

    fun plan(subject: Subject, item: MediaAutoItem, poster: String?, fanart: String?): ScrapePlan {
        val detail = requireNotNull(item.scrape)
        require(item.source == subject.movie && item.tmdbId == subject.tmdbId && detail.id == subject.tmdbId)
        val steps = slots.map { slot ->
            val stem = subject.movie.name.substringBeforeLast('.')
            val patterns = slot.names.map { it.replace("{stem}", Regex.escape(stem)) }
            val existing = subject.inventory.filter { !it.folder &&
                patterns.any { p -> Regex(p, RegexOption.IGNORE_CASE).matches(it.name) } }
            val selected = when (slot.kind) { "poster" -> poster; "fanart" -> fanart; else -> null }
            val candidates = when (slot.kind) {
                "poster" -> item.gallery?.posters
                "fanart" -> item.gallery?.backdrops
                else -> null
            }
            require(selected == null || candidates.orEmpty().any { it.originalUrl == selected }) {
                "所选图片不属于已审核的 TMDB 候选，请重新审核"
            }
            val defaultUrl = when (slot.kind) { "poster" -> detail.posterUrl; "fanart" -> detail.backdropUrl; else -> null }
            val url = selected ?: defaultUrl
            val condition = when {
                existing.isNotEmpty() && selected != null -> "existingSelected"
                existing.isNotEmpty() -> "existing"
                slot.kind == "nfo" -> "missingGenerated"
                url != null -> "missingAvailable"
                else -> "missingUnavailable"
            }
            val action = matrix.getValue(condition)
            val target = when (action) {
                ScrapeAction.RETAIN -> existing.first().name
                ScrapeAction.REPLACE -> existing.single().name
                ScrapeAction.DOWNLOAD -> slot.key + "." + requireNotNull(url).substringAfterLast('.')
                    .lowercase(Locale.ROOT).let { if (it == "jpeg") "jpg" else it }
                ScrapeAction.GENERATE -> slot.key
                ScrapeAction.UNAVAILABLE -> null
            }
            ScrapeStep(slot.key, slot.label, action, target,
                if (action == ScrapeAction.REPLACE) existing.single() else null,
                if (action in setOf(ScrapeAction.REPLACE, ScrapeAction.DOWNLOAD)) url else null,
                if (action == ScrapeAction.UNAVAILABLE) "TMDB 没有" + slot.label else null)
        }
        return ScrapePlan(subject, item.copy(selectedPosterUrl = poster, selectedBackdropUrl = fanart),
            steps, packageHash)
    }

    companion object {
        const val CAPABILITY = "organize.scrape.plan"
        const val ENTRY = "planScrape"
        fun parse(json: String, hash: String): ScrapePlanRules {
            val r = JSONObject(json)
            require(r.keys().asSequence().toSet() == setOf("schemaVersion","scope","root","identity","ownership","slots","actions") &&
                r.getInt("schemaVersion") == 1 && r.getString("ownership") == "dedicatedMovie") { "独立刮削规则不兼容" }
            val scope = r.getString("scope")
            val root = r.getString("root")
            require(scope == "Media" && root == MediaDirectoryRules.MOVIES)
            val slots = r.getJSONArray("slots")
            val parsed = (0 until slots.length()).map { i ->
                val s = slots.getJSONObject(i)
                require(s.keys().asSequence().toSet() == setOf("key","label","names","kind"))
                val names = s.getJSONArray("names")
                Slot(s.getString("key"),s.getString("label"),(0 until names.length()).map(names::getString),s.getString("kind"))
            }
            require(parsed.map { it.key }.toSet() == setOf("poster","fanart","movie.nfo") &&
                parsed.size == 3 && parsed.last().kind == "nfo" &&
                parsed.all { it.kind == if (it.key == "movie.nfo") "nfo" else it.key })
            val actions = r.getJSONObject("actions")
            val matrix = actions.keys().asSequence().associateWith { ScrapeAction.valueOf(actions.getString(it)) }
            // Closed ABI safety: no unselected replacement, no NFO replacement, no deletion/move.
            require(matrix.keys == setOf("existingSelected","existing","missingGenerated","missingAvailable","missingUnavailable") &&
                matrix.getValue("existingSelected") in setOf(ScrapeAction.REPLACE, ScrapeAction.RETAIN) &&
                matrix.getValue("existing") == ScrapeAction.RETAIN &&
                matrix.getValue("missingGenerated") in setOf(ScrapeAction.GENERATE,ScrapeAction.UNAVAILABLE) &&
                matrix.getValue("missingAvailable") in setOf(ScrapeAction.DOWNLOAD,ScrapeAction.UNAVAILABLE) &&
                matrix.getValue("missingUnavailable") == ScrapeAction.UNAVAILABLE)
            return ScrapePlanRules(scope,root,Regex(r.getString("identity")),parsed,matrix,hash)
        }
    }
}

internal enum class ScrapeAction { RETAIN, REPLACE, DOWNLOAD, GENERATE, UNAVAILABLE }
internal data class ScrapeStep(val key: String, val label: String, val action: ScrapeAction,
    val name: String?, val replace: ScannedCloudItem?, val url: String?, val reason: String?)
internal data class ScrapePlan(val subject: ScrapePlanRules.Subject, val item: MediaAutoItem,
    val steps: List<ScrapeStep>, val packageHash: String)
