package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.Toast
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.QuarkDriveBrowser
import com.rexmee.app.core.QuarkShareEntry
import com.rexmee.app.core.QuarkShareTransfer
import com.rexmee.app.core.QuarkTransferError
import com.rexmee.app.core.QuarkTransferState
import com.rexmee.app.core.QuarkWebReadStatus
import com.rexmee.app.core.QuarkWebSessionReader

/**
 * One explicit tap saves the entire share root to an existing verified /Library.
 * No picker, repeat POST, invented folder ID, partial selection or root fallback.
 */
internal class QuarkDirectTransfer(private val activity: Activity) {
    private fun failure(e: Exception): String = when ((e as? QuarkTransferError)?.reason) {
        QuarkTransferError.Reason.LINK -> "分享链接无效"
        QuarkTransferError.Reason.SESSION -> "夸克电脑版未登录，请先登录后重试"
        QuarkTransferError.Reason.LOGIN -> "夸克登录会话已失效，请重新登录"
        QuarkTransferError.Reason.PASSWORD -> "分享提取码缺失或错误，请在原帖核对"
        QuarkTransferError.Reason.EXPIRED -> "分享已失效或受限制"
        QuarkTransferError.Reason.REJECTED -> "夸克拒绝了本次请求，未确认转存"
        QuarkTransferError.Reason.FORMAT -> "分享数据无法安全解析，未发起转存"
        else -> "网络或接口异常，转存状态未确认"
    }

    fun start(raw: String, onFinished: () -> Unit) {
        val ref = try { QuarkShareTransfer.parseLink(raw) }
        catch (e: Exception) {
            Toast.makeText(activity, failure(e), Toast.LENGTH_LONG).show()
            onFinished()
            return
        }
        // CookieManager is read only on the UI thread.
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val ua = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        val status = AlertDialog.Builder(activity)
            .setTitle("转存到 Library")
            .setMessage("正在确认分享和目标文件夹…")
            .setNegativeButton("关闭", null).create()
        status.show()

        fun progress(message: String) {
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed && status.isShowing)
                    status.setMessage(message)
            }
        }
        Thread {
            var posted = false
            var taskId = ""
            var outcome: String
            try {
                val stoken = QuarkShareTransfer.token(ref, cookie, ua)
                val entries = ArrayList<QuarkShareEntry>()
                var complete = false
                for (page in 1..4) {
                    val listing = QuarkShareTransfer.list(ref, stoken, "0", page, cookie, ua)
                    entries.addAll(listing.entries)
                    if (entries.size > 200) break
                    if (!listing.more) { complete = true; break }
                }
                if (!complete || entries.size > 200)
                    throw IllegalStateException("分享根目录超过 200 项，请使用手动预览选择转存")
                if (entries.isEmpty()) throw IllegalStateException("分享中没有可转存文件")
                if (entries.map { it.fid }.distinct().size != entries.size)
                    throw IllegalStateException("分享文件列表存在重复 ID，未发起转存")

                var libraryId: String? = null
                var finishedRoot = false
                for (page in 1..1000) {
                    val result = QuarkDriveBrowser.listFolder("0", page, cookie, ua)
                    if (result.status != QuarkWebReadStatus.VERIFIED_READ)
                        throw IllegalStateException("无法验证夸克根目录，请先登录后重试")
                    result.entries.filter { it.isDirectory && it.name == "Library" }
                        .forEach { folder ->
                            if (libraryId != null && libraryId != folder.fid)
                                throw IllegalStateException("存在多个 Library 目录，请手动选择目标")
                            libraryId = folder.fid
                        }
                    if (!result.hasMore) { finishedRoot = true; break }
                }
                if (!finishedRoot)
                    throw IllegalStateException("根目录未能完整读取，未发起转存")
                val target = libraryId ?: throw IllegalStateException(
                    "夸克网盘根目录没有 Library 文件夹，请先创建")
                if (target == "0") throw IllegalStateException("未验证有效目标目录，拒绝转存")

                progress("正在将分享根目录的 ${entries.size} 项转存到 /Library…")
                taskId = QuarkShareTransfer.saveBatch(ref, stoken, "0", entries, target, cookie, ua)
                posted = true
                var state = QuarkTransferState.UNKNOWN
                var savedIds = emptyList<String>()
                for (attempt in 0 until 18) {
                    val task = QuarkShareTransfer.task(taskId, cookie, ua)
                    state = task.state
                    savedIds = task.savedIds
                    if (state !in setOf(QuarkTransferState.PENDING, QuarkTransferState.RUNNING)) break
                    Thread.sleep(800L)
                }
                outcome = when (state) {
                    QuarkTransferState.DONE ->
                        if (QuarkShareTransfer.verifyBatch(target, entries.size, savedIds, cookie, ua))
                            "已转存到 /Library：${entries.size} 项，目标文件 ID 已核对"
                        else "夸克报告转存完成，但无法逐项核对 /Library 中的新文件；请在网盘中检查，勿重复提交"
                    QuarkTransferState.FAILED -> "夸克报告转存失败，请检查分享和网盘空间"
                    else -> "已提交转存任务但未确认完成，请到 /Library 核实，勿重复提交"
                }
            } catch (e: Exception) {
                outcome = if (posted || taskId.isNotBlank())
                    "转存请求可能已经提交，状态查询失败；请到 /Library 核实，勿重复提交"
                else if (e is IllegalStateException) e.message ?: "未发起转存"
                else failure(e) + "；如请求已发送，请先在 /Library 核实，勿重复提交"
            }
            activity.runOnUiThread {
                onFinished()
                if (!activity.isFinishing && !activity.isDestroyed) {
                    if (status.isShowing) status.setMessage(outcome)
                    Toast.makeText(activity, outcome, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
}
