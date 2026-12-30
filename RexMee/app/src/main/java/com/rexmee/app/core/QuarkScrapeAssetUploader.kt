package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.core.extensions.HierarchyApproval
import com.rexmee.app.core.extensions.listedFolder
import com.rexmee.app.core.extensions.HierarchyStep
import com.rexmee.app.core.extensions.WorkTransfer
import org.json.JSONObject

internal data class ScrapeUploadResult(val verified: Boolean, val message: String, val verifiedFid: String? = null,
    val verifiedSize: Long? = null)

/**
 * Small TMDB artwork / NFO upload to Quark's PC service.
 * All uploads need an explicit reviewed batch, one in-memory intent,
 * and a fresh complete GET proving the new file. Unknown responses NEVER retry POST.
 */
/** Scoped to a single already-authorized WorkTransfer supply step. The ordinary
 * upload entry still rejects arbitrary Media folders and staged replacement. */
internal object ReviewedStagedSupply {
    private data class Permit(val folder: ScannedCloudItem, val name: String)
    private val permit = ThreadLocal<Permit>()
    fun <T> run(folder: ScannedCloudItem, name: String, action: () -> T): T {
        check(permit.get() == null && folder.area == "Media" && folder.folder &&
            com.rexmee.app.core.extensions.VerifiedDirectoryScope.current().movieFolderName(folder.name))
        permit.set(Permit(folder,name))
        try { return action() } finally { permit.remove() }
    }
    fun accepts(folder: ScannedCloudItem, name: String): Boolean = permit.get() == Permit(folder,name)
}

internal object QuarkScrapeAssetUploader {
    /** Only an allowlisted OSS XML code is retained, never a raw error body. */
    internal fun safeOssErrorCode(raw: String): String =
        Regex("<Code>\\s*([A-Za-z][A-Za-z0-9_]{0,63})\\s*</Code>")
            .find(raw.take(4096))?.groupValues?.get(1) ?: "unreported"

    private fun snapshot(folderPath: String, cookie: String?, agent: String?): ScannedArea {
        val media = QuarkDualLibraryScanner.scanPaths(if (folderPath.startsWith("/Library/")) "Library" else "Media", setOf(folderPath),
            emptySet(), cookie, agent)
        check(media.complete && !media.rootFid.isNullOrBlank()) { media.message }
        return media
    }
    internal fun verifiedIdentity(media: ScannedArea, record: JSONObject): String {
        val path = record.getString("path")
        check(media.complete && !media.rootFid.isNullOrBlank() && media.rootFid == record.getString("root")) {
            "Media 根目录身份发生变化"
        }
        val parent = record.getString("parent")
        val name = record.getString("name")
        val bytes = record.getLong("size")
        val folder = media.listedFolder(path.substringBeforeLast('/'))?.takeIf { it.fid == parent } ?: throw IllegalStateException("未找到上传时记录的目标目录 FID")
        check(path == folder.path + "/" + name) {
            "记录的目标路径与当前目标目录不一致"
        }
        val siblings = media.entries.filter {
            it.parentFid == parent &&
                it.name.equals(name, ignoreCase = true)
        }
        val exact = siblings.filter {
            !it.folder && it.name == name && it.path == path && it.size == bytes
        }
        check(exact.size == 1 && siblings.size == 1) {
            when {
                siblings.isEmpty() -> "目标目录 GET 未发现同名文件（并不证明上传请求未发生）"
                siblings.any { it.size != bytes } ->
                    "GET 发现同名文件，但大小与上传记录不一致"
                siblings.any { it.name != name } ->
                    "GET 发现名称大小写不同的文件，需人工核对"
                else -> "GET 未能确认唯一的同名同大小文件"
            }
        }
        val actual = exact.single().fid
        check(actual != "0" && QuarkDriveBrowser.validFolderId(actual) && media.entries.count { it.fid == actual } == 1)
        check(!record.optBoolean("invalidIdentity")) { "完成响应中的文件身份无效" }
        val expectedFid = record.optString("fid")
        check(expectedFid.isBlank() || exact.single().fid == expectedFid) {
            "GET 发现同名同大小文件，但 FID 与上传完成记录不同"
        }
        return actual
    }

    /** GET-only verification for the current upload. */
    private fun verify(ctx: Context, record: JSONObject,
                       cookie: String?, agent: String?): ScrapeUploadResult {
        val stage = record.optString("stage").ifBlank { "旧版记录（阶段未知）" }
        val path = record.optString("path")
        return try {
            val media = snapshot(MediaDirectoryRules.parentPath(record.getString("path")), cookie, agent)
            val actual = verifiedIdentity(media, record)
            val name = record.getString("name")
            RexMeeDiagnostics.record("scrape-upload", "get-verified", "asset=" + name)
            ScrapeUploadResult(true,
                "云端 GET 已核对目录、文件名、FID 和大小：" + name + "（未逐字节回读）", actual, record.getLong("size"))
        } catch (e: Exception) {
            RexMeeDiagnostics.record("scrape-upload", "get-pending",
                "stage=" + stage + " cause=" + e.javaClass.simpleName)
            ScrapeUploadResult(false,
                "未决文件：" + path.take(350) + "\n上传阶段：" + stage +
                    "\n核实结果：" + (e.message ?: "云端读取或本地状态异常") +
                    "\n请刷新作品目录，不自动重传或覆盖")
        }
    }


    fun uploadApproved(ctx: Context, area: ScannedArea, folder: ScannedCloudItem,
        name: String, data: ByteArray, mime: String, cookie: String?, agent: String?,
        stopped: () -> Boolean, staged: Boolean = false): ScrapeUploadResult =
        uploadInternal(ctx,area,folder,name,data,mime,cookie,agent,staged,stopped)

    internal fun uploadStage(ctx: Context, area: ScannedArea, folder: ScannedCloudItem,
        name: String, data: ByteArray, mime: String, cookie: String?, agent: String?,
        stopped: () -> Boolean, planned: HierarchyStep?): ScrapeUploadResult {
        require(planned == null || planned.asset?.replace?.let { reviewed ->
            area.entries.singleOrNull { it.fid == reviewed.fid && it.path == planned.target &&
                it.size == reviewed.size && !it.folder }?.parentFid == folder.fid
        } == true)
        return uploadInternal(ctx,area,folder,name,data,mime,cookie,agent,true,stopped,planned)
    }

    internal fun uploadPlanned(ctx: Context, area: ScannedArea, folder: ScannedCloudItem,
        approval: HierarchyApproval, step: HierarchyStep, data: ByteArray, cookie: String?, agent: String?,
        stopped: () -> Boolean): ScrapeUploadResult {
        val source = requireNotNull(step.asset)
        val mime = requireNotNull(source.mime)
        val staged = step.finalTarget != null && approval.plan.reviewedFolder &&
            approval.plan.review.action in setOf(WorkTransfer.Action.ORGANIZE,WorkTransfer.Action.PUBLISH,WorkTransfer.Action.RETURN) &&
            source.replace == null && folder.area == approval.plan.review.before.name && area.rootFid == approval.plan.review.before.rootFid &&
            (step.stagedFolderId == folder.fid &&
                approval.plan.snapshot.entries.any { it.fid == folder.fid && it.folder && it.area == folder.area } ||
             step.createdSource == folder.path && approval.steps.takeWhile { it !== step }.any {
                 it.kind == WorkTransfer.Kind.CREATE && it.target == folder.path
             })
        val ordinary = step.stagedFolderId == null && step.finalTarget == null && folder.area == "Media" &&
            area.rootFid == approval.plan.snapshot.rootFid && (folder.path.startsWith("/Media/") ||
                folder.path == "/Media" && source.level == "leaf" && folder.fid == area.rootFid)
        require(step.kind == WorkTransfer.Kind.SUPPLY && approval.steps.any { it === step } &&
            folder.path == step.parent && step.reviewedTarget in source.paths && (ordinary || staged))
        require(when (mime) {
            "application/xml" -> step.name.endsWith(".nfo") && data.contentEquals(source.xml?.toByteArray())
            "image/jpeg" -> source.url != null && step.name.endsWith(".jpg")
            "image/png" -> source.url != null && step.name.endsWith(".png")
            "image/webp" -> source.url != null && step.name.endsWith(".webp")
            else -> false
        })
        return uploadInternal(ctx,area,folder,step.name,data,mime,cookie,agent,false,stopped,step)
    }

    private fun uploadInternal(ctx: Context, area: ScannedArea, folder: ScannedCloudItem,
        name: String, data: ByteArray, mime: String, cookie: String?, agent: String?,
        staged: Boolean, stopped: () -> Boolean, planned: HierarchyStep? = null): ScrapeUploadResult {
        val spec = DriveUploadHost.currentSpec() ?: return ScrapeUploadResult(false, DriveUploadHost.PLUGIN_REQUIRED)
        fun active() = !stopped() && DriveUploadHost.currentSpec() == spec
        if (!active()) return ScrapeUploadResult(false, "已取消或插件授权变化")
        val readEpoch = QuarkMoveGate.epoch
        LibraryResourcePolicy.publicationBlockReason(ctx, folder)?.let { return ScrapeUploadResult(false, it) }
        val directory = com.rexmee.app.core.extensions.VerifiedDirectoryScope.current()
        val ordinary = directory.canWriteName(name) || planned != null
        val stageName = staged && Regex("^__rexmee_swap_[a-f0-9]{12}_[a-z0-9_-]+\\.[a-z0-9]+$")
            .matches(name) && (planned?.asset?.replace != null ||
                directory.replacementName(name.removePrefix("__rexmee_swap_").substringAfter('_'))) && QuarkSidecarReplacement.matchesStagedIntent(
                ctx, folder.fid, name, data.size)
        if (data.isEmpty() || data.size > 15 * 1024 * 1024 ||
            !(if (staged) stageName else ordinary) ||
            mime !in setOf("application/xml", "image/jpeg", "image/png", "image/webp"))
            return ScrapeUploadResult(false, "刮削文件不符合限定格式")
        if (!area.complete || area.name !in setOf("Media","Library") || area.name != folder.area || !folder.folder ||
            area.listedFolder(folder.path) != folder ||
            !(folder.path.startsWith(directory.movieRoot + "/") || planned != null ||
                (!staged && ReviewedStagedSupply.accepts(folder,name)) ||
                (!staged && folder.path.startsWith("/Library/") && directory.movieFolderName(folder.name))) ||
            area.entries.any { it.parentFid == folder.fid &&
                it.name.equals(name, ignoreCase = true) })
            return ScrapeUploadResult(false, "目标作品目录不存在或已有同名资料")
        val fresh = try { snapshot(folder.path, cookie, agent) } catch (e: Exception) {
            return ScrapeUploadResult(false, "Media 无法完整核对：" + e.message)
        }
        if (fresh.rootFid != area.rootFid || fresh.listedFolder(folder.path) != folder ||
            fresh.entries.filter { it.parentFid == folder.fid }.toSet() !=
                area.entries.filter { it.parentFid == folder.fid }.toSet())
            return ScrapeUploadResult(false, "网盘状态已变化，请重新扫描")
        val record = JSONObject().put("root", area.rootFid)
            .put("parent", folder.fid).put("name", name)
            .put("path", folder.path + "/" + name)
            .put("size", data.size).put("startedAt", System.currentTimeMillis())
            .put("stage", "upload_intent")
        val existingIds = area.entries.mapTo(hashSetOf()) { it.fid }
        fun verifiedNew(result: ScrapeUploadResult) = result.verified && result.verifiedFid != null &&
            result.verifiedFid !in existingIds && active()
        synchronized(QuarkMoveGate.monitor) {
            if (!active()) return ScrapeUploadResult(false, "操作已取消或授权已变化，未提交")
            if (QuarkMoveGate.active && !staged || readEpoch != QuarkMoveGate.epoch)
                return ScrapeUploadResult(false, "有另一项网盘写入正在执行")
            if (!staged) QuarkMoveGate.active = true
        }
        try {
            DriveUploadSession(spec, guard = { !stopped() }).execute(folder.fid, name, data, mime, cookie, agent, record)
            RexMeeDiagnostics.record("scrape-upload", "finish-accepted", "asset=" + name)
            for (attempt in 0..2) {
                if (!active()) return ScrapeUploadResult(false, "插件或授权已变化，请刷新核实")
                val verified = verify(ctx, record, cookie, agent)
                if (verifiedNew(verified)) return verified
                if (attempt < 2) Thread.sleep(800)
            }
            RexMeeDiagnostics.record("scrape-upload", "get-not-verified", "asset=" + name)
            return ScrapeUploadResult(false, "上传返回成功，但尚未在云端读取到文件；请刷新查看网盘现状")
        } catch (e: Exception) {
            if (e is OssRejected) {
                // Persist an evidence-only server rejection; do not retry this task.
                record.put("lastFailureKind", "oss_http_rejected")
                    .put("lastHttpStatus", e.httpStatus)
                    .put("lastOssCode", e.ossCode)
                RexMeeDiagnostics.record("scrape-upload", "oss-http-rejected",
                    "status=" + e.httpStatus + " code=" + e.ossCode +
                    " stage=" + record.optString("stage"))
            }
            RexMeeDiagnostics.record("scrape-upload", "upload-exception", "cause=" + e.javaClass.simpleName)
            if (!active()) return ScrapeUploadResult(false, "插件或授权已变化，停止操作，请刷新核实")
            val result = verify(ctx, record, cookie, agent)
            return if (verifiedNew(result)) result else ScrapeUploadResult(false,
                (if (result.verified) "文件身份或授权不匹配" else result.message) + if (e is OssRejected) "；" + e.message else "；上传响应不明确，不重复提交")
        } finally {
            if (!staged) synchronized(QuarkMoveGate.monitor) { QuarkMoveGate.active = false }
        }
    }
}
