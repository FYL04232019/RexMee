package com.rexmee.app.ui

import android.app.Activity
import android.webkit.CookieManager
import android.webkit.WebSettings
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.QuarkShareRef
import com.rexmee.app.core.QuarkShareEntry
import com.rexmee.app.core.QuarkShareTransfer
import com.rexmee.app.core.QuarkTransferError
import com.rexmee.app.core.QuarkTransferState
import com.rexmee.app.core.QuarkTransferProvider
import com.rexmee.app.core.plugins.HostDispatchException
import com.rexmee.app.core.QuarkWebReadStatus
import com.rexmee.app.core.QuarkWebSessionReader

/** Preview and confirm a whole-share transfer to an existing verified /Library. */
internal class QuarkDirectTransfer(
    private val activity: Activity,
    private val colors: RexMeeColors,
    private val provider: QuarkTransferProvider
) {
    var onLoading: (Boolean) -> Unit = {}

    private data class Preview(
        val ref: QuarkShareRef,
        val stoken: String,
        val entries: List<QuarkShareEntry>,
        val target: String
    )

    private fun failure(e: Exception): String = when (e) {
        is HostDispatchException, is IllegalStateException -> e.message ?: "未发起转存"
        else -> when ((e as? QuarkTransferError)?.reason) {
            QuarkTransferError.Reason.LINK -> "分享链接无效"
            QuarkTransferError.Reason.SESSION -> "夸克电脑版未登录，请先登录后重试"
            QuarkTransferError.Reason.LOGIN -> "夸克登录会话已失效，请重新登录"
            QuarkTransferError.Reason.PASSWORD -> "分享提取码缺失或错误，请在原帖核对"
            QuarkTransferError.Reason.EXPIRED -> "分享已失效或受限制"
            QuarkTransferError.Reason.REJECTED -> "夸克拒绝了本次请求，未确认转存"
            QuarkTransferError.Reason.PLUGIN_UNAVAILABLE -> QuarkShareTransfer.PLUGIN_REQUIRED
            QuarkTransferError.Reason.FORMAT -> "分享数据无法安全解析，未发起转存"
            else -> "网络或接口异常，转存状态未确认"
        }
    }

    fun start(raw: String, onFinished: () -> Unit) {
        val ref = try { QuarkShareTransfer.parseLink(raw) }
        catch (e: Exception) {
            finish(TransferFeedbackState.FAILURE, failure(e), onFinished)
            return
        }
        // CookieManager is read only on the UI thread.
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val ua = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        Thread {
            val result = runCatching { prepare(ref, cookie, ua) }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) {
                    provider.close()
                    onFinished()
                } else result.fold(
                    onSuccess = {
                        try { showPreview(it, cookie, ua, onFinished) }
                        catch (e: Exception) { finish(TransferFeedbackState.FAILURE, failure(e), onFinished) }
                    },
                    onFailure = { error ->
                        finish(TransferFeedbackState.FAILURE, failure(error as? Exception
                            ?: IllegalStateException("未能读取分享")), onFinished)
                    }
                )
            }
        }.start()
    }

    private fun prepare(ref: QuarkShareRef, cookie: String?, ua: String?): Preview {
        val stoken = provider.token(ref, cookie, ua)
        val entries = ArrayList<QuarkShareEntry>()
        var complete = false
        for (page in 1..4) {
            val listing = provider.list(ref, stoken, "0", page, cookie, ua)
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
            val result = provider.folder("0", page, cookie, ua)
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
        return Preview(ref, stoken, entries.toList(), target)
    }

    private fun showPreview(preview: Preview, cookie: String?, ua: String?, onFinished: () -> Unit) {
        try { provider.checkCurrent() } catch (e: HostDispatchException) {
            finish(TransferFeedbackState.FAILURE, failure(e), onFinished)
            return
        }
        onLoading(false)
        var confirmed = false
        RexMeeAlertBuilder(activity,FlowTone.PREVIEW)
            .setCustomTitle(flowHeading(activity,"转存预览",FlowTone.PREVIEW,"待转存 ${preview.entries.size} 项"))
            .setView(transferPreview(activity, colors, "/Library", preview.entries.map { it.name }))
            .setNegativeButton("取消", null)
            .setPositiveButton("确认转存") { _, _ ->
                if (!confirmed) {
                    confirmed = true
                    onLoading(true)
                    try { submit(preview, cookie, ua, onFinished) }
                    catch (e: Exception) { finish(TransferFeedbackState.FAILURE, failure(e), onFinished) }
                }
            }.create().apply {
                setOnDismissListener {
                    if (!confirmed) {
                        confirmed = true
                        provider.close()
                        onFinished()
                    }
                }
                show()
            }
    }

    private fun submit(preview: Preview, cookie: String?, ua: String?, onFinished: () -> Unit) {
        val (ref, stoken, entries, target) = preview
        Thread {
            var saveAttempted = false
            var outcome: String
            var feedback = TransferFeedbackState.FAILURE
            try {
                val taskId = provider.saveBatch(ref, stoken, entries, target, cookie, ua) {
                    saveAttempted = true
                }
                var state = QuarkTransferState.UNKNOWN
                var savedIds = emptyList<String>()
                for (attempt in 0 until 18) {
                    val task = provider.task(taskId, cookie, ua)
                    state = task.state
                    savedIds = task.savedIds
                    if (state !in setOf(QuarkTransferState.PENDING, QuarkTransferState.RUNNING)) break
                    Thread.sleep(800L)
                }
                outcome = when (state) {
                    QuarkTransferState.DONE -> {
                        val verified = provider.verifyBatch(
                            target, entries.size, savedIds, cookie, ua)
                        feedback = if (verified) TransferFeedbackState.SUCCESS
                            else TransferFeedbackState.UNCERTAIN
                        if (verified) "已转存到 /Library：${entries.size} 项，目标文件 ID 已核对"
                        else "任务报告完成，但未能核对所有文件；请检查 /Library，勿重复提交"
                    }
                    QuarkTransferState.FAILED -> {
                        feedback = TransferFeedbackState.FAILURE
                        "夸克报告转存失败，请检查分享和网盘空间"
                    }
                    else -> {
                        feedback = TransferFeedbackState.UNCERTAIN
                        "转存任务未确认完成，请检查 /Library，勿重复提交"
                    }
                }
            } catch (e: Exception) {
                feedback = if (saveAttempted)
                    TransferFeedbackState.UNCERTAIN else TransferFeedbackState.FAILURE
                outcome = if (feedback == TransferFeedbackState.UNCERTAIN)
                    "转存请求可能已经发送，请检查 /Library，勿重复提交"
                else failure(e)
            }
            activity.runOnUiThread { finish(feedback, outcome, onFinished) }
        }.start()
    }

    private fun finish(feedback: TransferFeedbackState, outcome: String, onFinished: () -> Unit) {
        provider.close()
        onFinished()
        if (!activity.isFinishing && !activity.isDestroyed) {
            TransferResultOverlay.show(activity, colors, feedback, outcome)
        }
    }
}
