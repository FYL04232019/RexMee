package com.rexmee.app.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import java.util.UUID
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/**
 * M6-96: explicitly authorized artwork wash. Quark's ordinary upload is
 * non-overwriting: stage the chosen image, GET-verify, delete the exact old
 * FID once, then rename the staged FID to exactly the old filename.
 *
 * No retained backup or local journal. A lost response triggers observation only.
 */
internal object QuarkSidecarReplacement {
    private const val HOST = "drive-pc.quark.cn"
    private const val API = "https://drive-pc.quark.cn/1/clouddrive/file/"
    private val intent = ThreadLocal<JSONObject>()
    fun matchesStagedIntent(ctx: Context, parent: String, name: String, size: Int): Boolean {
        val j = intent.get() ?: return false
        return try {
            j.optString("stage") == "uploading" && j.optString("parent") == parent &&
                j.optString("stageName") == name && j.optLong("newSize") == size.toLong()
        } catch (_: Exception) { false }
    }

    private fun save(ctx: Context, record: JSONObject, stage: String) {
        record.put("stage", stage)
    }

    private fun snapshot(record: JSONObject, cookie: String?, agent: String?): ScannedArea {
        val area = QuarkDualLibraryScanner.scanPaths("Media",
            setOf(record.getString("folder")), emptySet(), cookie, agent)
        check(area.complete && area.rootFid != null) { area.message }
        return area
    }

    private fun find(area: ScannedArea, record: JSONObject, staged: Boolean): ScannedCloudItem? {
        val fid = record.optString(if (staged) "newFid" else "oldFid")
        val parent = record.getString("parent")
        val name = record.getString(if (staged) "stageName" else "oldName")
        val size = record.getLong(if (staged) "newSize" else "oldSize")
        return area.entries.singleOrNull {
            !it.folder && it.fid == fid && it.parentFid == parent &&
                it.name == name && it.path == record.getString("folder") + "/" + name &&
                it.size == size
        }
    }

    private fun stageFile(area: ScannedArea, record: JSONObject): ScannedCloudItem? {
        val fid = record.optString("newFid")
        val parent = record.getString("parent")
        val name = record.getString("stageName")
        val size = record.getLong("newSize")
        return area.entries.singleOrNull {
            !it.folder && it.parentFid == parent && it.name == name &&
                it.path == record.getString("folder") + "/" + name &&
                it.size == size && (fid.isEmpty() || it.fid == fid)
        }
    }

    private fun checkArea(area: ScannedArea, record: JSONObject) {
        check(area.rootFid == record.getString("root")) { "Media 根目录已变化" }
        val folder = area.entries.singleOrNull {
            it.folder && it.fid == record.getString("parent") &&
                it.path == record.getString("folder")
        }
        check(folder != null && MediaDirectoryRules.movieWorkFolder(folder.path)) {
            "作品目录身份已变化"
        }
        check(area.entries.count { !it.folder &&
            it.fid == record.getString("owner") &&
            it.parentFid == folder.fid &&
            it.name == record.getString("ownerName") &&
            it.size == record.getLong("ownerSize") &&
            MediaDirectoryRules.video(it.name) } == 1) {
            "正片身份发生变化"
        }
    }

    private fun postOnce(endpoint: String, payload: JSONObject,
                         cookie: String?, agent: String?): String? {
        check(!cookie.isNullOrBlank() && cookie.length <= 16_384 &&
            cookie.none { it == '\r' || it == '\n' } &&
            !agent.isNullOrBlank() && agent.contains("X11; Linux x86_64")) {
            "夸克电脑版登录状态无效"
        }
        check(endpoint == "delete" || endpoint == "rename")
        val url = URL(API + endpoint + "?pr=ucpro&fr=pc&uc_param_str=")
        check(url.protocol == "https" && url.host == HOST)
        val payloadBytes = payload.toString().toByteArray(Charsets.UTF_8)
        check(payloadBytes.size in 2..4096)
        val conn = (url.openConnection() as HttpsURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 12_000
            readTimeout = 12_000
            useCaches = false
            setRequestProperty("Cookie", cookie)
            setRequestProperty("User-Agent", agent)
            setRequestProperty("Origin", "https://pan.quark.cn")
            setRequestProperty("Referer", "https://pan.quark.cn/")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            conn.outputStream.use { it.write(payloadBytes) }
            check(conn.responseCode == 200) { "网盘写入 HTTP 响应不明确" }
            val out = ByteArrayOutputStream()
            conn.inputStream.use { stream ->
                val buffer = ByteArray(4096)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    check(out.size() + n <= 65_536) { "网盘写入响应过大" }
                    out.write(buffer, 0, n)
                }
            }
            val json = JSONObject(out.toString("UTF-8"))
            check(json.opt("code")?.toString() == "0") { "网盘未明确确认操作" }
            return json.optJSONObject("data")?.optString("task_id")
                ?.takeIf { QuarkDriveBrowser.validFolderId(it) }
        } finally { conn.disconnect() }
    }

    private fun awaitTask(task: String?, cookie: String?, agent: String?) {
        if (task == null) return
        repeat(12) {
            val state = try { QuarkShareTransfer.task(task, cookie, agent).state }
                catch (_: Exception) { QuarkTransferState.UNKNOWN }
            if (state != QuarkTransferState.PENDING &&
                state != QuarkTransferState.RUNNING) return
            try { Thread.sleep(650) } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
    }

    private fun waitFor(record: JSONObject, cookie: String?, agent: String?,
                        expected: (ScannedArea) -> Boolean): Boolean {
        repeat(6) { attempt ->
            try {
                if (expected(snapshot(record, cookie, agent))) return true
            } catch (_: Exception) { }
            if (attempt < 5) try { Thread.sleep(800) }
            catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return false
    }

    private fun convertForName(bytes: ByteArray, originalName: String,
                               sourceUrl: String): Pair<ByteArray, String> {
        val ext = originalName.substringAfterLast('.').lowercase(Locale.ROOT)
        val src = sourceUrl.substringAfterLast('.').lowercase(Locale.ROOT)
        val mime = when (ext) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        if (ext == src || (ext in setOf("jpeg", "jpg") && src in setOf("jpeg", "jpg")))
            return bytes to mime
        // A real filename is retained; if the selected image has a different
        // extension, transcode to the old extension instead of lying to readers.
        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: throw IllegalArgumentException("TMDB 图片无法解码")
        val out = ByteArrayOutputStream()
        try {
            val format = when (ext) {
                "png" -> Bitmap.CompressFormat.PNG
                "webp" -> Bitmap.CompressFormat.WEBP
                else -> Bitmap.CompressFormat.JPEG
            }
            check(bitmap.compress(format, 95, out)) { "图片转换失败" }
        } finally { bitmap.recycle() }
        return out.toByteArray() to mime
    }

    fun replace(ctx: Context, area: ScannedArea, owner: ScannedCloudItem,
                original: ScannedCloudItem, chosenUrl: String,
                cookie: String?, agent: String?, cancelled: () -> Boolean): ScrapeUploadResult =
        replaceInternal(ctx,area,owner,original,chosenUrl,cookie,agent,cancelled,false)

    fun replaceApproved(ctx: Context, area: ScannedArea, owner: ScannedCloudItem,
        original: ScannedCloudItem, chosenUrl: String, cookie: String?, agent: String?,
        stopped: () -> Boolean): ScrapeUploadResult =
        replaceInternal(ctx,area,owner,original,chosenUrl,cookie,agent,stopped,true)

    private fun replaceInternal(ctx: Context, area: ScannedArea, owner: ScannedCloudItem,
        original: ScannedCloudItem, chosenUrl: String, cookie: String?, agent: String?,
        cancelled: () -> Boolean, approved: Boolean): ScrapeUploadResult {
        try { LibraryResourcePolicy.guard(ctx, owner.path, original.path) }
        catch (e: LibraryCareBlocked) { return ScrapeUploadResult(false, e.detail) }
        if (area.entries.any { it.parentFid == owner.parentFid && it.name.startsWith("__rexmee_swap_") })
            return ScrapeUploadResult(false, "目录中有上次洗版候选图，请先查看网盘现状")
        if (QuarkMoveGate.active)
            return ScrapeUploadResult(false, "网盘操作正在进行")
        val kind = original.name.substringBefore('.', "").lowercase(Locale.ROOT)
        if (owner.size == null || original.size == null ||
            kind !in setOf("poster", "fanart") ||
            original.name.substringAfterLast('.').lowercase(Locale.ROOT) !in
                setOf("jpg", "jpeg", "png", "webp"))
            return ScrapeUploadResult(false, "请选择作品目录中的真实海报或背景图")
        val folder = area.entries.singleOrNull {
            it.folder && it.fid == owner.parentFid &&
                it.path == MediaDirectoryRules.parentPath(owner.path)
        } ?: return ScrapeUploadResult(false, "电影目录已变化，请重新扫描")
        if (!area.complete || !MediaDirectoryRules.movieWorkFolder(folder.path) ||
            area.entries.count { it == owner && !it.folder } != 1 ||
            area.entries.count { it == original && !it.folder && it.parentFid == folder.fid } != 1)
            return ScrapeUploadResult(false, "正片或图片身份已变化，请重新审核")
        val bytes = try { if (approved) MetadataCapabilityHost.downloadImage(chosenUrl)
            else TmdbMovieScraper.downloadImage(chosenUrl) }
            catch (e: Exception) {
                return ScrapeUploadResult(false, "图片下载失败：" + (e.message ?: "网络错误"))
            }
        val prepared = try { convertForName(bytes, original.name, chosenUrl) }
            catch (e: Exception) {
                return ScrapeUploadResult(false, "图片转换失败：" + (e.message ?: "解码异常"))
            }
        if (prepared.first.isEmpty() || prepared.first.size > 15 * 1024 * 1024)
            return ScrapeUploadResult(false, "候选图片超出既有上传大小限制，原图不变")
        if (cancelled()) return ScrapeUploadResult(false, "已取消洗版，未修改云端")
        val stageName = "__rexmee_swap_" +
            UUID.randomUUID().toString().replace("-", "").take(12) +
            "_" + kind + "." + original.name.substringAfterLast('.').lowercase(Locale.ROOT)
        val record = JSONObject().put("root", area.rootFid)
            .put("parent", folder.fid).put("folder", folder.path)
            .put("owner", owner.fid).put("ownerName", owner.name)
            .put("ownerSize", owner.size).put("oldFid", original.fid)
            .put("oldName", original.name).put("oldSize", original.size)
            .put("stageName", stageName).put("newFid", "")
            .put("newSize", prepared.first.size).put("startedAt", System.currentTimeMillis())
        var acquired = false
        return try {
            synchronized(QuarkMoveGate.monitor) {
                check(!QuarkMoveGate.active) { "已有网盘操作正在进行" }
                acquired = true
                QuarkMoveGate.active = true
                intent.set(record)
                save(ctx, record, "uploading")
            }
            val upload = if (approved) QuarkScrapeAssetUploader.uploadApproved(ctx,area,folder,stageName,
                prepared.first,prepared.second,cookie,agent,cancelled,staged = true)
            else QuarkScrapeAssetUploader.upload(ctx, area, folder, stageName,
                prepared.first, prepared.second, cookie, agent, staged = true)
            if (!upload.verified) return ScrapeUploadResult(false,
                "候选图片上传尚未核实，请刷新查看网盘现状：" + upload.message)
            val fresh = snapshot(record, cookie, agent)
            checkArea(fresh, record)
            val staged = stageFile(fresh, record)
                ?: return ScrapeUploadResult(false, "新图片已上传但暂未找到对应 FID，请刷新查看网盘现状")
            if (approved) check(upload.verifiedFid == staged.fid) { "候选图身份已变化，请重新审核" }
            record.put("newFid", staged.fid)
            save(ctx, record, "staged")
            val originalInventory = area.entries.filter { it.parentFid == folder.fid }.toSet()
            finish(ctx, record, cookie, agent, cancelled,
                if (approved) originalInventory + staged else null)
        } catch (e: Exception) {
            ScrapeUploadResult(false, "洗版未完成，请刷新查看网盘现状：" +
                (e.message ?: "云端操作不确定"))
        } finally {
            intent.remove()
            if (acquired) synchronized(QuarkMoveGate.monitor) { QuarkMoveGate.active = false }
        }
    }

    /** Continue only from a recorded, already GET-verified stage. */
    private fun finish(ctx: Context, record: JSONObject, cookie: String?,
                       agent: String?, cancelled: () -> Boolean,
                       inventory: Set<ScannedCloudItem>? = null): ScrapeUploadResult {
        try {
            if (cancelled()) return ScrapeUploadResult(false, "已暂停洗版，请刷新查看网盘现状")
            var area = snapshot(record, cookie, agent)
            checkArea(area, record)
            val stage = record.getString("stage")
            if (stage == "staged") {
                if (inventory != null) check(area.entries.filter { it.parentFid == record.getString("parent") }.toSet() == inventory) {
                    "审核目录已有非计划变化，请重新审核"
                }
                check(find(area, record, staged = true) != null) { "新图片尚未核实" }
                check(find(area, record, staged = false) != null) { "原图片 FID 已变化" }
                check(area.entries.count { it.parentFid == record.getString("parent") &&
                    it.name.equals(record.getString("oldName"), true) } == 1) { "原图存在同名冲突" }
                if (inventory != null && cancelled()) return ScrapeUploadResult(false, "已暂停洗版，原图保持原状")
                save(ctx, record, "deleting_old")
                val id = postOnce("delete", JSONObject().put("action_type", 2)
                    .put("filelist", JSONArray().put(record.getString("oldFid")))
                    .put("exclude_fids", JSONArray()), cookie, agent)
                awaitTask(id, cookie, agent)
            }
            if (record.getString("stage") == "deleting_old") {
                val absent = waitFor(record, cookie, agent) { updated ->
                    updated.rootFid == record.getString("root") &&
                        updated.entries.none { it.fid == record.getString("oldFid") }
                }
                if (!absent) return ScrapeUploadResult(false,
                    "原图删除结果尚未核实，请刷新查看网盘现状；不重复 DELETE")
                area = snapshot(record, cookie, agent)
                checkArea(area, record)
                check(find(area, record, staged = true) != null) { "新图片身份变化" }
                if (inventory != null) check(area.entries.filter { it.parentFid == record.getString("parent") }.toSet() ==
                    inventory.filterNot { it.fid == record.getString("oldFid") }.toSet()) {
                    "审核目录已有非计划变化，请重新审核"
                }
                check(area.entries.none {
                    it.parentFid == record.getString("parent") &&
                    it.name.equals(record.getString("oldName"), true) }) {
                    "同名文件已出现，请重新核对"
                }
                if (cancelled()) return ScrapeUploadResult(false, "已暂停洗版，保留新图待完成")
                save(ctx, record, "renaming_new")
                val id = postOnce("rename", JSONObject()
                    .put("fid", record.getString("newFid"))
                    .put("file_name", record.getString("oldName")), cookie, agent)
                awaitTask(id, cookie, agent)
            }
            if (record.getString("stage") == "renaming_new") {
                val done = waitFor(record, cookie, agent) { updated ->
                    updated.rootFid == record.getString("root") &&
                        updated.entries.none { it.fid == record.getString("oldFid") } &&
                        updated.entries.count { !it.folder &&
                            it.fid == record.getString("newFid") &&
                            it.parentFid == record.getString("parent") &&
                            it.name == record.getString("oldName") &&
                            it.size == record.getLong("newSize") } == 1 &&
                        updated.entries.none { !it.folder &&
                            it.parentFid == record.getString("parent") &&
                            it.name == record.getString("stageName") }
                }
                if (!done) return ScrapeUploadResult(false,
                    "新图同名重命名尚未核实，请刷新查看网盘现状；不重复 RENAME")
                RexMeeDiagnostics.record("sidecar-replace", "get-verified",
                    "asset=" + record.getString("oldName"))
                return ScrapeUploadResult(true, "图片已按原文件名完成洗版："+
                    record.getString("oldName") + "；GET 核对新 FID 与大小，未逐字节回读", record.getString("newFid"))
            }
            return ScrapeUploadResult(false, "当前洗版阶段无法自动继续，请先只读核实")
        } catch (e: Exception) {
            RexMeeDiagnostics.record("sidecar-replace", "pending",
                "reason=" + e.javaClass.simpleName)
            val cloud = runCatching {
                snapshot(record, cookie, agent).also { checkArea(it, record) }
            }.getOrNull()
            if (cloud != null && findFinal(cloud, record))
                return ScrapeUploadResult(true, "已回读核实新图片：" + record.getString("oldName"), record.getString("newFid"))
            val evidence = when {
                cloud == null -> "未能读取作品目录"
                find(cloud, record, false) != null -> "原图片仍在"
                cloud.entries.any { it.fid == record.getString("oldFid") } -> "原图片位置或属性已变化"
                else -> "作品目录中未见原图片"
            }
            val candidate = cloud?.let { find(it, record, true) }?.path
            return ScrapeUploadResult(false, evidence + (candidate?.let { "；候选图：" + it } ?: "") +
                "；洗版未完成，不会重复写入")
        }
    }

    private fun findFinal(area: ScannedArea, record: JSONObject): Boolean =
        area.rootFid == record.optString("root") &&
            area.entries.none { it.fid == record.optString("oldFid") } &&
            area.entries.count { it.parentFid == record.optString("parent") &&
                it.name.equals(record.optString("oldName"), true) } == 1 &&
            area.entries.count { !it.folder && it.fid == record.optString("newFid") &&
                it.parentFid == record.optString("parent") &&
                it.name == record.optString("oldName") &&
                it.size == record.optLong("newSize") } == 1 &&
            area.entries.none { !it.folder &&
                it.parentFid == record.optString("parent") &&
                it.name == record.optString("stageName") }
}
