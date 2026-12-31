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
    val packageHash: String, private val business: WorkBusinessPolicy
) {
    val directory get() = business.directory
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
        require(folder.path.substringBeforeLast('/') == root && business.directory.movieFolderName(folder.name) &&
            business.ownership.video(movie.name) &&
            business.ownership.movieVideoMatchesFolder(movie.name, folder.name)) {
            "必须选择已经整理到规范目录中的电影正片"
        }
        val match = identity.matchEntire(folder.name) ?: error("作品目录缺少可核实的 TMDB 身份")
        val title = match.groupValues[1]
        val year = match.groupValues[2].toInt()
        val id = match.groupValues[3].toInt()
        require(id > 0 && year in 1900..2099)
        require(business.ownership.ids(movie.name) == setOf(id) &&
            !business.ownership.recognition.excluded.containsMatchIn(movie.name)) { "正片与作品目录身份不一致" }
        val siblings = area.entries.filter { it.parentFid == folder.fid }
        val bundle = business.ownership.classify(movie, siblings, movie.name, id, folder.name, false)
        require(bundle.dedicated) { "当前目录有多部正片，不能确定共享资料归属" }
        return Subject(movie, folder, requireNotNull(area.rootFid), siblings.toSet(), title, year, id,
            bundle.retained.map { it.name })
    }

    fun keys() = slots.map { it.key }
    private fun slot(key: String) = slots.single { it.key == key }

    private fun matches(slot: Slot, filename: String, videoName: String): Boolean {
        val stem = videoName.substringBeforeLast('.')
        return slot.names.any { pattern ->
            Regex(pattern.replace("{stem}",Regex.escape(stem)),RegexOption.IGNORE_CASE).matches(filename)
        }
    }

    fun matches(key: String, filename: String, videoName: String) = matches(slot(key),filename,videoName)
    // Carry the existing signed slot identity into the presentation inventory.
    fun materialKind(filename: String, videoName: String): String? =
        slots.firstOrNull { matches(it,filename,videoName) }?.kind?.let {
            if (it == "fanart") "background" else it
        }

    fun imageReference(key: String, filenames: List<String>, videoName: String): String? =
        filenames.firstOrNull { matches(key,it,videoName) }

    private fun selected(slot: Slot, item: MediaAutoItem, poster: String?, fanart: String?): String? {
        val url = when (slot.kind) { "poster" -> poster; "fanart" -> fanart; else -> null }
        val candidates = when(slot.kind) {
            "poster" -> item.gallery?.posters
            "fanart" -> item.gallery?.backdrops
            else -> null
        }
        require(url == null || candidates.orEmpty().any { it.originalUrl == url }) {
            "所选图片不属于已审核的 TMDB 候选，请重新审核"
        }
        return url
    }
    private fun chosenUrl(slot: Slot, item: MediaAutoItem, poster: String?, fanart: String?): String? =
        selected(slot,item,poster,fanart) ?: when(slot.kind) {
            "poster" -> item.scrape?.posterUrl
            "fanart" -> item.scrape?.backdropUrl
            else -> null
        }

    /** All four flows share slot definitions and the signed missing/available table.
     * Mode policy specifies whether unavailable assets stop or are reported, and
     * whether the user's explicit existing-image selection may replace it. */
    private fun missing(slot: Slot, item: MediaAutoItem, action: WorkTransfer.Action,
                        poster: String?, fanart: String?): ScrapeStep {
        val details = item.scrape?.takeIf { it.id == item.tmdbId }
        val url = chosenUrl(slot,item,poster,fanart)
        val extension = url?.let(business.assetRules::imageExtension)
        val condition = when {
            details == null -> "missingUnavailable"
            slot.kind == "nfo" -> "missingGenerated"
            extension != null -> "missingAvailable"
            else -> "missingUnavailable"
        }
        val decision = matrix.getValue(condition)
        if (decision == ScrapeAction.UNAVAILABLE &&
            business.assetRules.mode(action).missingUnavailable == "REJECT")
            error(if (details == null) "缺少刮削资料，未写入" else "图片来源缺失，未开始移动")
        val name = when(decision) {
            ScrapeAction.DOWNLOAD -> slot.key + "." + requireNotNull(extension)
            ScrapeAction.GENERATE -> slot.key
            ScrapeAction.UNAVAILABLE -> null
            else -> error("不支持的缺失资料动作")
        }
        return ScrapeStep(slot.key,slot.label,decision,name,null,
            url.takeIf { decision == ScrapeAction.DOWNLOAD },
            if (decision == ScrapeAction.UNAVAILABLE) "TMDB 没有" + slot.label else null)
    }
    fun placeholderName(key: String): String = slot(key).let {
        if (it.kind == "nfo") it.key else it.key + "." + business.assetRules.defaultImageExtension
    }
    fun missingWorkStep(key: String, item: MediaAutoItem, action: WorkTransfer.Action): ScrapeStep =
        missing(slot(key),item,action,item.selectedPosterUrl,item.selectedBackdropUrl)

    fun requireMetadata(action: WorkTransfer.Action, item: MediaAutoItem) {
        if (business.assetRules.mode(action).requireDetails)
            require(item.scrape?.id == item.tmdbId) { "未取得匹配的 TMDB 资料，请检查配置后重试" }
    }

    fun continueAfterDownloadFailure(action: WorkTransfer.Action) =
        business.assetRules.mode(action).downloadFailure == "continue"

    fun approvedReplacements(action: WorkTransfer.Action, item: MediaAutoItem?,
                             names: Map<String,String>): List<ApprovedArtwork> {
        if (item == null) return emptyList()
        return slots.filter { it.kind != "nfo" }.mapNotNull { slot ->
            val url = selected(slot,item,item.selectedPosterUrl,item.selectedBackdropUrl) ?: return@mapNotNull null
            val existing = names.entries.filter { matches(slot,it.value,item.approvedNaming?.filename ?: item.source.name) }
            if (existing.isEmpty()) return@mapNotNull null
            when (business.assetRules.mode(action).existingSelected) {
                "REJECT" -> error("已选图片与保留素材冲突，上架不会替换已有图片")
                "RETAIN" -> null
                "REPLACE" -> {
                    if (item.scrape?.id != item.tmdbId || matrix.getValue("existingSelected") == ScrapeAction.RETAIN) return@mapNotNull null
                    val file = existing.singleOrNull() ?: error("图片存在多个版本，请重新审核")
                    ApprovedArtwork(file.key,file.value,url)
                }
                else -> error("不支持的资料动作")
            }
        }
    }

    fun plan(subject: Subject, item: MediaAutoItem, poster: String?, fanart: String?): ScrapePlan {
        val detail = requireNotNull(item.scrape)
        require(item.source == subject.movie && item.tmdbId == subject.tmdbId && detail.id == subject.tmdbId)
        val steps = slots.map { slot ->
            val existing = subject.inventory.filter { !it.folder && matches(slot,it.name,subject.movie.name) }
            val selected = selected(slot,item,poster,fanart)
            if (existing.isEmpty()) return@map missing(slot,item,WorkTransfer.Action.SCRAPE,poster,fanart)
            val action = if (selected == null) matrix.getValue("existing") else when (
                business.assetRules.mode(WorkTransfer.Action.SCRAPE).existingSelected) {
                "RETAIN" -> ScrapeAction.RETAIN
                "REJECT" -> error("已有资料不允许替换")
                else -> matrix.getValue("existingSelected")
            }
            val target = when(action) {
                ScrapeAction.RETAIN -> existing.first().name
                ScrapeAction.REPLACE -> existing.single().name
                else -> error("已有资料动作无效")
            }
            ScrapeStep(slot.key,slot.label,action,target,
                if (action == ScrapeAction.REPLACE) existing.single() else null,
                if (action == ScrapeAction.REPLACE) selected else null,null)
        }
        return ScrapePlan(subject,item.copy(selectedPosterUrl=poster,selectedBackdropUrl=fanart),
            steps,packageHash,continueAfterDownloadFailure(WorkTransfer.Action.SCRAPE))
    }

    companion object {
        const val CAPABILITY = "organize.scrape.plan"
        const val ENTRY = "planScrape"
        fun parse(json: String, hash: String, business: WorkBusinessPolicy): ScrapePlanRules {
            require(business.packageHash == hash)
            val r = JSONObject(json)
            require(r.keys().asSequence().toSet() == setOf("schemaVersion","scope","root","identity","ownership","slots","actions") &&
                r.getInt("schemaVersion") == 1 && r.getString("ownership") == "dedicatedMovie") { "独立刮削规则不兼容" }
            val scope = r.getString("scope")
            val root = r.getString("root")
            require(scope == "Media" && root.startsWith("/$scope/") && root.count { it == '/' } == 2)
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
            return ScrapePlanRules(scope,root,Regex(r.getString("identity")),parsed,matrix,hash,business)
        }
    }
}

internal enum class ScrapeAction { RETAIN, REPLACE, DOWNLOAD, GENERATE, UNAVAILABLE }
internal data class ScrapeStep(val key: String, val label: String, val action: ScrapeAction,
    val name: String?, val replace: ScannedCloudItem?, val url: String?, val reason: String?)
internal data class ScrapePlan(val subject: ScrapePlanRules.Subject, val item: MediaAutoItem,
    val steps: List<ScrapeStep>, val packageHash: String, val continueAfterDownloadFailure: Boolean)
