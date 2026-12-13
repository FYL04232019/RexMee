package com.rexmee.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * M6-19: strictly local Library preservation / restriction policy.
 * No account tokens, cookies, cloud writes or deletion.
 *
 * Protected and restricted files are blocked from publication at the CORE
 * Move boundary. Malformed or mismatched records fail closed.
 */
enum class LibraryCareState { NORMAL, PROTECTED, RESTRICTED }

data class LibraryCareInfo(
    val state: LibraryCareState,
    val reason: String,
    val updatedAt: Long,
    val returned: Boolean
)
data class LibraryCareChange(val saved: Boolean, val message: String)
internal class LibraryCareBlocked(val detail: String) : Exception()

object LibraryResourcePolicy {
    private const val PREF = "rexmee_library_resource_policy_v1"
    private const val POLICY = "policy:"
    private const val HISTORY = "audit"
    private const val NEXT_SEQUENCE = "audit_seq"
    private const val MAX_HISTORY = 120
    private const val MAX_REASON = 200

    private fun preferences(ctx: Context) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    private fun deny(condition: Boolean, reason: String) {
        if (!condition) throw LibraryCareBlocked(reason)
    }

    private fun identity(file: ScannedCloudItem) {
        deny(file.area == "Library" && !file.folder &&
            QuarkDriveBrowser.validFolderId(file.fid) &&
            QuarkDriveBrowser.validFolderId(file.parentFid) &&
            file.name.isNotBlank() && !file.name.contains('/') &&
            file.path.startsWith("/Library/") &&
            file.path.endsWith("/" + file.name) &&
            (file.size == null || file.size >= 0L),
            "只能修改已扫描的 Library 单个文件")
    }

    private fun matching(j: JSONObject, fid: String, name: String, size: Long?): Boolean {
        if (j.optString("fid") != fid || j.optString("name") != name ||
            !j.has("state") || !j.has("size")) return false
        if (size != null && !j.isNull("size") && j.optLong("size") != size) return false
        return true
    }

    private fun stateOf(j: JSONObject): LibraryCareState =
        try { LibraryCareState.valueOf(j.getString("state")) }
        catch (_: Exception) { throw LibraryCareBlocked("未知的 Library 状态，禁止继续") }

    private fun load(ctx: Context, fid: String, name: String, size: Long?): LibraryCareInfo {
        deny(QuarkDriveBrowser.validFolderId(fid) && name.isNotBlank(), "文件标识不合法")
        val raw = preferences(ctx).getString(POLICY + fid, null)
        val returned = returnHistory(ctx, fid, name)
        if (raw == null) return LibraryCareInfo(LibraryCareState.NORMAL, "", 0L, returned)
        val json = try { JSONObject(raw) }
            catch (_: Exception) { throw LibraryCareBlocked("本地状态损坏，拒绝上架") }
        deny(matching(json, fid, name, size), "文件 ID、名称或大小与本地管理记录不一致")
        val value = stateOf(json)
        val reason = json.optString("reason")
        deny(reason.length <= MAX_REASON && (value == LibraryCareState.NORMAL ||
            reason.isNotBlank()), "状态记录的说明不完整")
        return LibraryCareInfo(value, reason, json.optLong("updatedAt"), returned)
    }

    private fun returnHistory(ctx: Context, fid: String, name: String): Boolean {
        val raw = ctx.getSharedPreferences("rexmee_quark_publication_v1",
            Context.MODE_PRIVATE).getString("returned:" + fid, null) ?: return false
        val record = try { JSONObject(raw) } catch (_: Exception) { return false }
        return record.optString("fileId") == fid &&
            record.optString("fileName") == name &&
            record.optString("state") == "LIBRARY_RETURNED_VERIFIED"
    }

    fun inspect(ctx: Context, file: ScannedCloudItem): LibraryCareInfo {
        identity(file)
        return load(ctx, file.fid, file.name, file.size)
    }

    /** This is a core authorization check; cannot be bypassed by clicking around UI. */
    fun requirePublishable(ctx: Context, file: ScannedCloudItem) {
        identity(file)
        val policy = load(ctx, file.fid, file.name, file.size)
        if (policy.state != LibraryCareState.NORMAL)
            throw LibraryCareBlocked("资源处于" +
                (if (policy.state == LibraryCareState.PROTECTED) "保全" else "受限") +
                "状态，必须先在 Library 中明确解除，禁止上架")
    }

    /**
     * Rename must not silently rewrite a protection/restriction/audit identity.
     * Even a NORMAL explicit state record or a returned-resource record needs
     * separate lifecycle migration, so reject such files in M6-23.
     */
    fun requireRenameSafe(ctx: Context, file: ScannedCloudItem) {
        requirePublishable(ctx, file)
        deny(!preferences(ctx).contains(POLICY + file.fid),
            "文件已有 Library 状态管理记录，本版禁止更名以免破坏保全审计")
        deny(!ctx.getSharedPreferences("rexmee_quark_publication_v1",
            Context.MODE_PRIVATE).contains("returned:" + file.fid),
            "此文件存在已下架历史，禁止更名破坏回库追踪")
    }

    fun publicationBlockReason(ctx: Context, file: ScannedCloudItem): String? = try {
        requirePublishable(ctx, file)
        null
    } catch (error: LibraryCareBlocked) {
        error.detail
    } catch (_: Exception) {
        "无法读取这份文件的本地管理记录，暂时无法上架。"
    }

    fun canPublish(ctx: Context, file: ScannedCloudItem): Boolean =
        publicationBlockReason(ctx, file) == null

    /** Bounded audit history, shared preference transaction with the status change. */
    fun history(ctx: Context, fid: String): List<String> {
        val raw = preferences(ctx).getString(HISTORY, null) ?: return emptyList()
        val array = try { JSONArray(raw) }
            catch (_: Exception) { return listOf("审计记录不可解析，请勿更改资源状态") }
        return (0 until array.length()).asSequence().mapNotNull { i ->
            val row = array.optJSONObject(i) ?: return@mapNotNull null
            if (row.optString("fid") != fid) return@mapNotNull null
            val state = row.optString("to")
            val reason = row.optString("reason")
            val stamp = row.optLong("at")
            "$stamp · $state · $reason"
        }.toList().takeLast(8).asReversed()
    }

    /**
     * Requires a selected Library file and a fresh read of its actual parent
     * from the logged-in Quark account before changing local state.
     * Must be called from a worker thread. No cloud mutation occurs.
     */
    fun change(ctx: Context, snapshot: DualScanResult, file: ScannedCloudItem,
               newState: LibraryCareState, reason: String,
               explicitlyClearRestriction: Boolean,
               cookie: String?, ua: String?): LibraryCareChange {
        val clean = reason.trim()
        try {
            identity(file)
            deny(snapshot.library.readable(file),
                "Library 扫描不完整或选中文件不属于当前结果")
            deny(clean.isNotBlank() && clean.length <= MAX_REASON &&
                clean.none { it.isISOControl() }, "请输入不超过 200 字的状态变更原因")
            deny(!cookie.isNullOrBlank() && !ua.isNullOrBlank(),
                "网盘未登录，禁止仅凭旧扫描修改状态")
            val fresh = QuarkDualLibraryScanner.scanPaths("Library",
                setOf(MediaDirectoryRules.parentPath(file.path)), emptySet(), cookie, ua)
            deny(fresh.complete && fresh.rootFid == snapshot.library.rootFid &&
                fresh.entries.count {
                    it.fid == file.fid && it.name == file.name &&
                        it.size == file.size && it.parentFid == file.parentFid &&
                        it.path == file.path && !it.folder
                } == 1, "真实云盘文件已变化或扫描不完整，禁止修改本地状态")
            synchronized(QuarkMoveGate.monitor) {
                deny(!QuarkMoveGate.active &&
                    !QuarkLibraryPublisher.hasPending(ctx) &&
                    !QuarkMediaReturner.hasPending(ctx) &&
                    !QuarkMoveProbe.hasPending(ctx) &&
                    !QuarkOrganizeProbe.hasPending(ctx) &&
                    !QuarkMovieOrganizer.hasPending(ctx) &&
                    !QuarkMediaMaintainer.hasPending(ctx),
                    "存在进行中或待核实的 Move，请先处理后再改状态")
                val previous = load(ctx, file.fid, file.name, file.size)
                deny(previous.state != newState, "新旧状态相同，无需重复写入")
                deny(previous.state != LibraryCareState.RESTRICTED ||
                    explicitlyClearRestriction || newState == LibraryCareState.RESTRICTED,
                    "解除受限资源必须再次明确确认")
                val prefs = preferences(ctx)
                val historyString = prefs.getString(HISTORY, null)
                val existing = try {
                    if (historyString == null) JSONArray() else JSONArray(historyString)
                } catch (_: Exception) {
                    throw LibraryCareBlocked("审计记录异常，状态变更已阻止")
                }
                deny(existing.length() <= MAX_HISTORY, "审计存储异常，状态变更已阻止")
                val seq = prefs.getLong(NEXT_SEQUENCE, 0L)
                deny(seq < Long.MAX_VALUE, "审计序列已达到上限")
                val at = System.currentTimeMillis()
                val item = JSONObject().put("fid", file.fid)
                    .put("name", file.name).put("path", file.path)
                    .put("from", previous.state.name).put("to", newState.name)
                    .put("reason", clean).put("at", at).put("seq", seq + 1L)
                val next = JSONArray()
                for (i in maxOf(0, existing.length() - MAX_HISTORY + 1) until existing.length())
                    next.put(existing.get(i))
                next.put(item)
                val stateRecord = JSONObject().put("fid", file.fid)
                    .put("name", file.name).put("size", file.size ?: JSONObject.NULL)
                    .put("state", newState.name).put("reason", clean)
                    .put("updatedAt", at)
                val persisted = prefs.edit()
                    .putString(POLICY + file.fid, stateRecord.toString())
                    .putString(HISTORY, next.toString())
                    .putLong(NEXT_SEQUENCE, seq + 1L)
                    .commit()
                return if (persisted) LibraryCareChange(true, "状态与审计记录已保存到本机")
                    else LibraryCareChange(false, "无法持久化状态与审计；未确认修改")
            }
        } catch (e: Exception) {
            return LibraryCareChange(false, (e as? LibraryCareBlocked)?.detail
                ?: "状态操作异常，未确认修改")
        }
    }
}
