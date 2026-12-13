package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.storage.LibraryMovieBindingStore
import com.rexmee.app.storage.MediaMovieBindingStore
import org.json.JSONArray
import org.json.JSONObject

/** Cross-feature lock to prevent simultaneous experimental and production Move. */
internal object QuarkMoveGate {
    val monitor = Any()
    @Volatile var epoch = 0L
        private set
    @Volatile var active = false
        set(value) {
            if (!value && field) epoch++
            field = value
        }
}

/** Manual classification is required; TMDB and actual cloud renaming are not claimed. */
enum class PublishMediaType { MOVIE, SERIES }
data class PublishFolder(val id: String, val name: String)
data class LibraryPublishDraft(
    val source: ScannedCloudItem,
    val target: ScannedCloudItem,
    val type: PublishMediaType,
    val from: List<PublishFolder>,
    val to: List<PublishFolder>,
    val namingPreview: String,
    val organizerPackageHash: String? = null,
    val drivePluginVersion: String? = null,
    val organizerEpoch: Long? = null,
    val driveEpoch: Long? = null,
    // Only used by the live, confirmed review. Recovery never issues another write.
    val reviewedName: ScrapeReadyMovieName? = null
)
data class LibraryPublishResult(val published: Boolean, val message: String, val uncertain: Boolean = false)
internal class LibraryPublishBlocked(val description: String) : Exception()

/**
 * Media Organizer owns the plan and invokes these operations after confirmation.
 */
object QuarkLibraryPublisher {
    private const val PREF = "rexmee_quark_publication_v1"
    private const val MAX_PAGE = 100
    @Volatile private var moving = false

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)


    private fun need(condition: Boolean, message: String) {
        if (!condition) throw LibraryPublishBlocked(message)
    }

    private fun pathOf(parts: List<PublishFolder>) =
        parts.joinToString(separator = "/", prefix = "/") { it.name }

    /** Read legacy published records too: old Media files must remain returnable. */
    fun targetMatches(type: PublishMediaType, path: String): Boolean {
        val segments = MediaDirectoryRules.segments(path)
        if (segments.firstOrNull() != "Media" || segments.size < 2) return false
        if (segments.any { it.startsWith("RexMee-") }) return false
        val category = if (type == PublishMediaType.MOVIE)
            MediaCollectionType.MOVIE else MediaCollectionType.SERIES
        var parent = path
        repeat(4) {
            if (MediaDirectoryRules.legacyCollectionRoot(parent, category)) return true
            parent = MediaDirectoryRules.parentPath(parent)
        }
        return false
    }

    /** Bounded, COMPLETE GET listing; never trust a partial source or target result. */
    private fun list(fid: String, cookie: String?, ua: String?): List<QuarkDriveEntry> {
        need(QuarkDriveBrowser.validFolderId(fid), "无效目录 ID")
        val found = ArrayList<QuarkDriveEntry>()
        val seen = HashSet<String>()
        for (page in 1..MAX_PAGE) {
            val chunk = QuarkDriveBrowser.listFolder(fid, page, cookie, ua)
            need(chunk.status == QuarkWebReadStatus.VERIFIED_READ,
                "云端目录读取失败：" + chunk.status)
            for (item in chunk.entries) {
                need(seen.add(item.fid), "分页出现重复 ID，不能确认文件列表")
                found.add(item)
            }
            if (!chunk.hasMore) {
                need(chunk.total == null || found.size == chunk.total,
                    "分页项目数与云端总数不符")
                return found
            }
        }
        throw LibraryPublishBlocked("目录分页超过上限，禁止上架")
    }

    private fun verifyChain(route: List<PublishFolder>, cookie: String?, ua: String?) {
        need(route.isNotEmpty() && route.size <= 33, "目录层级无效")
        need(route.first().name == "Library" || route.first().name == "Media",
            "非允许的资源库路径")
        var current = "0"
        for (folder in route) {
            val entries = list(current, cookie, ua)
            need(entries.count {
                it.isDirectory && it.fid == folder.id && it.name == folder.name
            } == 1 && entries.count { it.isDirectory && it.name == folder.name } == 1,
                "云端目录层级或 ID 已变化，禁止继续")
            current = folder.id
        }
    }

    internal fun inspect(draft: LibraryPublishDraft, cookie: String?, ua: String?,
                        after: Boolean): LibraryPublishResult {
        verifyChain(draft.from, cookie, ua)
        verifyChain(draft.to, cookie, ua)
        val origin = list(draft.from.last().id, cookie, ua)
        val destination = list(draft.to.last().id, cookie, ua)
        val id = draft.source.fid
        val name = draft.source.name
        val atOrigin = origin.count {
            it.fid == id && it.name == name && !it.isDirectory &&
                it.sizeBytes == draft.source.size
        } == 1
        val atTarget = destination.count {
            it.fid == id && it.name == name && !it.isDirectory &&
                it.sizeBytes == draft.source.size
        } == 1
        val conflict = origin.any { it.name == name && it.fid != id } ||
            destination.any { it.name == name && it.fid != id }
        if (!after && atTarget && !conflict && origin.none { it.fid == id })
            return LibraryPublishResult(true, "已核实正片在目标位置，未重复移动")
        return if (!after) {
            need(atOrigin && !atTarget && !conflict && destination.none { it.fid == id },
                "来源文件属性已变化、目标存在同名资源或 ID 冲突")
            LibraryPublishResult(false, "提交前已核实")
        } else if (!atOrigin && atTarget && !conflict && origin.none { it.fid == id }) {
            LibraryPublishResult(true, "文件已上架核实：Library 来源消失，Media 目标存在同一 ID")
        } else {
            LibraryPublishResult(false,
                "移动状态未核实或存在重复项；请刷新查看网盘现状，不能再次上架")
        }
    }


    internal fun publishRecord(ctx: Context, draft: LibraryPublishDraft): Boolean {
        // The same confirmed TMDB ID accompanies the FID from Library to Media.
        // This method is invoked only after an independent successful cloud GET.
        if (draft.type == PublishMediaType.MOVIE) {
            val match = LibraryMovieBindingStore(ctx).read(draft.source) ?: return false
            val moved = ScannedCloudItem("Media", draft.source.fid, draft.target.fid,
                draft.target.path + "/" + draft.source.name,
                draft.source.name, false, draft.source.size)
            if (!MediaMovieBindingStore(ctx).importVerifiedPublication(
                draft.source, moved, match)) return false
        }
        val summary = JSONObject()
            .put("fileId", draft.source.fid)
            .put("fileName", draft.source.name)
            .put("location", draft.target.path)
            .put("originalLibraryPath", draft.source.path.substringBeforeLast('/'))
            .put("originalLibraryFolderId", draft.from.last().id)
            .put("sizeBytes", draft.source.size)
            .put("type", draft.type.name)
            .put("state", "MEDIA_PUBLISHED_VERIFIED")
            .put("verifiedAt", System.currentTimeMillis())
        return prefs(ctx).edit()
            .putString("published:" + draft.source.fid, summary.toString())
            .commit()
    }


    internal fun reserveMove(expectedEpoch: Long,
                             authorizationIsCurrent: () -> Boolean,
                             checkPublication: () -> Unit): LibraryPublishResult? =
        synchronized(QuarkMoveGate.monitor) {
            if (moving || QuarkMoveGate.active || expectedEpoch != QuarkMoveGate.epoch)
                return@synchronized LibraryPublishResult(false, "已有 Move 操作在进行或网盘状态已变化")
            try {
                checkPublication()
            } catch (_: Exception) {
                return@synchronized LibraryPublishResult(false, "文件目前不处于普通状态，Move 已被业务层拒绝")
            }
            if (!authorizationIsCurrent())
                return@synchronized LibraryPublishResult(false, "上架插件状态已变化，请重新预览并确认")
            moving = true
            QuarkMoveGate.active = true
            null
        }

    internal fun releaseMove() = synchronized(QuarkMoveGate.monitor) {
        moving = false
        QuarkMoveGate.active = false
    }

}
