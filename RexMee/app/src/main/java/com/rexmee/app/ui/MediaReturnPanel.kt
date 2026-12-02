package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.DualScanResult
import com.rexmee.app.core.PublishedResource
import com.rexmee.app.core.QuarkLibraryPublisher
import com.rexmee.app.core.QuarkDualLibraryScanner
import com.rexmee.app.core.QuarkMediaReturner
import com.rexmee.app.core.QuarkMoveProbe
import com.rexmee.app.core.QuarkWebSessionReader
import com.rexmee.app.core.ReturnPlan
import com.rexmee.app.core.ScannedCloudItem

/** Controlled local unpublish/revoke then one-file Media -> Library Move. */
internal class MediaReturnPanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors,
    private val onCloudMutation: () -> Unit = {},
    private val embedded: Boolean = false,
    private val onBusyChanged: (Boolean) -> Unit = {}
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var busy = false
    private fun setWriteBusy(value: Boolean) {
        busy = value
        onBusyChanged(value)
    }
    private var snapshot: DualScanResult? = null
    private var selected: PublishedResource? = null
    private var source: ScannedCloudItem? = null
    private var target: ScannedCloudItem? = null
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val sourceText = ui.caption("来源：未选择")
    private val targetText = ui.caption("回库目录：未选择")
    private val status = ui.caption("未选择下架资源。")
    private val targetButton = ui.action("选择 Library 回库目录") { chooseTarget() }
    private val returnButton = ui.action("核对并下架回库", true) { confirm() }
    private val reconcileButton = ui.action("核实未决回库（只读）") { reconcile() }
    private val reason = EditText(activity).apply {
        hint = "下架原因（必填）"
        setSingleLine(true)
        textSize = 13f
        setText("手动下架")
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refresh() }
            override fun afterTextChanged(s: Editable?) {}
        })
    }
    val view = ui.panel()
    private val selectedControls = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
    }
    private fun dp(value: Int) = activity.rexDp(value.toFloat()).toInt()

    init {
        view.addView(ui.subheading("下架回库 · Media → Library"))
        if (!embedded) view.addView(list)
        view.addView(selectedControls)
        selectedControls.addView(sourceText.apply { setPadding(0, dp(8), 0, dp(6)) })
        selectedControls.addView(targetButton, LinearLayout.LayoutParams(-1, dp(48)))
        selectedControls.addView(targetText.apply { setPadding(0, dp(5), 0, dp(8)) })
        selectedControls.addView(reason, LinearLayout.LayoutParams(-1, dp(50)))
        selectedControls.addView(returnButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        view.addView(status.apply { setPadding(0, dp(8), 0, dp(8)) })
        view.addView(reconcileButton, LinearLayout.LayoutParams(-1, dp(48)))
        refresh()
    }

    fun isRunning() = busy

    fun dispose() {
        generation++
        disposed = true
        onBusyChanged(false)
        // The worker continues its single request; pending lock remains persistent.
    }

    fun acceptScan(scanned: DualScanResult) {
        if (disposed || busy) return
        snapshot = scanned
        selected = null
        source = null
        target = null
        list.removeAllViews()
        if (!scanned.jointlyScanned || !scanned.media.complete ||
            !scanned.library.complete) {
            status.text = "请选择当前 Media 文件，再选择回库目录。"
            refresh()
            return
        }
        val records = QuarkMediaReturner.publishedItems(activity.applicationContext)
        var offered = 0
        for (record in records) {
            val found = scanned.media.entries.singleOrNull {
                !it.folder && it.fid == record.fileId &&
                it.name == record.name &&
                it.path == record.mediaFolderPath + "/" + record.name &&
                (record.sizeBytes == null || it.size == record.sizeBytes)
            } ?: continue
            offered++
            val action = ui.action("下架：" + record.name) { select(record, found) }
            list.addView(action, LinearLayout.LayoutParams(-1, dp(48)).apply {
                bottomMargin = dp(6)
            })
            list.addView(ui.caption(found.path))
            if (offered >= 60) break
        }
        status.text = ""
        refresh()
    }

    /** Only a single exact locally published Media file can enter the return workflow. */
    fun canReturn(file: ScannedCloudItem): Boolean =
        file.area == "Media" && !file.folder &&
            QuarkMediaReturner.publishedItems(activity.applicationContext).any {
                it.fileId == file.fid && it.name == file.name &&
                    file.path == it.mediaFolderPath + "/" + it.name &&
                    (it.sizeBytes == null || it.sizeBytes == file.size)
            }

    fun selectSource(file: ScannedCloudItem): Boolean {
        if (disposed || busy || !canReturn(file)) return false
        val snap = snapshot
        if (snap?.media?.readable(file) != true) {
            status.text = "请读取所选 Media 文件所在目录。"
            refresh()
            return false
        }
        val found = snap.media.entries.singleOrNull {
            it.fid == file.fid && it.path == file.path &&
                it.name == file.name && it.size == file.size && !it.folder
        } ?: return false
        val record = QuarkMediaReturner.publishedItems(activity.applicationContext).singleOrNull {
            it.fileId == found.fid && it.name == found.name &&
                found.path == it.mediaFolderPath + "/" + it.name &&
                (it.sizeBytes == null || it.sizeBytes == found.size)
        } ?: return false
        select(record, found)
        return true
    }

    private fun select(record: PublishedResource, file: ScannedCloudItem) {
        if (disposed || busy) return
        selected = record
        source = file
        target = null
        status.text = "已选择已上架文件。请选择回库目标，并填写原因后核对。"
        refresh()
    }

    private fun chooseTarget() {
        if (disposed || busy || selected == null) return
        val file = source ?: return
        val (cookie, ua) = session()
        ScopedOrganizeDestinationPicker(activity, "Library", cookie, ua,
            valid = { !disposed && source == file && !activity.isFinishing && !activity.isDestroyed },
            busy = { setWriteBusy(it); refresh() },
            allowed = { item -> item.path.split('/').none { it == QuarkMoveProbe.FOLDER } },
            onError = { status.text = it; refresh() },
            selected = { candidate -> loadTargetScope(file, candidate) }
        ).open()
    }

    private fun loadTargetScope(file: ScannedCloudItem, candidate: ScannedCloudItem) {
        if (disposed || busy || source != file) return
        val ticket = ++generation
        setWriteBusy(true)
        val (cookie, ua) = session()
        Thread {
            val result = runCatching {
                QuarkDualLibraryScanner.scanOperation(file, candidate, emptySet(), cookie, ua)
            }
            activity.runOnUiThread {
                if (disposed || generation != ticket || activity.isFinishing ||
                    activity.isDestroyed) return@runOnUiThread
                setWriteBusy(false)
                result.fold(onSuccess = { fresh ->
                    val targetMatches = if (candidate.path == "/Library")
                        fresh.library.rootFid == candidate.fid
                    else fresh.library.entries.any { it == candidate }
                    if (!fresh.coversOperation(file, candidate) ||
                        fresh.media.entries.none { it == file } || !targetMatches) {
                        status.text = "来源或回库目录读取失败或已变化：" +
                            fresh.media.message + "；" + fresh.library.message
                    } else {
                        snapshot = fresh
                        target = candidate
                        status.text = "已核对来源及回库目录。"
                    }
                }, onFailure = { status.text = it.message ?: "目录读取失败" })
                refresh()
            }
        }.start()
    }

    private fun prepare(): ReturnPlan? {
        val s = snapshot ?: return null
        val record = selected ?: return null
        val media = source ?: return null
        val library = target ?: return null
        return try {
            QuarkMediaReturner.plan(s, record, media, library, reason.text.toString())
        } catch (_: Exception) { null }
    }

    private fun refresh() {
        selectedControls.visibility = if (selected == null) View.GONE else View.VISIBLE
        sourceText.text = "来源：" + (source?.path ?: "未选择")
        targetText.text = "回库目录：" + (target?.path ?: "未选择")
        targetButton.isEnabled = !disposed && !busy && selected != null
        returnButton.isEnabled = !disposed && !busy && prepare() != null &&
            !QuarkMediaReturner.hasPending(activity.applicationContext) &&
            !QuarkLibraryPublisher.hasPending(activity.applicationContext) &&
            !QuarkMoveProbe.hasPending(activity.applicationContext) &&
            !com.rexmee.app.core.QuarkOrganizeProbe.hasPending(activity.applicationContext) &&
            !com.rexmee.app.core.QuarkMovieOrganizer.hasPending(activity.applicationContext) &&
            !com.rexmee.app.core.QuarkMediaMaintainer.hasPending(activity.applicationContext)
        reconcileButton.isEnabled = !disposed && !busy &&
            QuarkMediaReturner.hasPending(activity.applicationContext)
    }

    private fun session(): Pair<String?, String?> {
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val ua = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        return cookie to ua
    }

    private fun confirm() {
        if (disposed || busy) return
        val request = prepare() ?: run {
            status.text = "目录、文件、发布记录或下架原因没有通过检查。"
            return
        }
        RexMeeAlertBuilder(activity).setTitle("确认撤销发布并回库")
            .setMessage("文件：" + request.source.path +
                "\n回库：" + request.target.path + "/" + request.source.name +
                "\n原因：" + request.reason +
                "\n\n确认后立即在 RexMee 撤销本机发布资格，再发起一次真实 Move。" +
                "未知结果不重试，不能自动删除文件，也不保证已缓存的外部直链失效。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认下架并回库") { _, _ -> submit(request) }
            .show()
    }

    private fun submit(plan: ReturnPlan) {
        if (disposed || busy) return
        onCloudMutation()
        val ticket = ++generation
        setWriteBusy(true)
        refresh()
        status.text = "核对网盘来源和目标；撤销发布后执行单次 Move…"
        val (cookie, ua) = session()
        Thread {
            val outcome = QuarkMediaReturner.execute(
                activity.applicationContext, plan, true, cookie, ua)
            activity.runOnUiThread {
                if (disposed || ticket != generation ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                setWriteBusy(false)
                if (outcome.verified) {
                    snapshot = null
                    selected = null
                    source = null
                    target = null
                    list.removeAllViews()
                    list.addView(ui.caption("已回库。请重新扫描双库获取最新目录。"))
                }
                status.text = outcome.message +
                    if (outcome.verified) "；本地已记录下架，文件不可作为 RexMee 已发布资源。"
                    else "；如处于未决状态，请使用只读核实，切勿重复提交。"
                refresh()
            }
        }.start()
    }

    private fun reconcile() {
        if (disposed || busy || !QuarkMediaReturner.hasPending(activity)) return
        val ticket = ++generation
        setWriteBusy(true)
        refresh()
        status.text = "只读核实上次回库；不会再发 Move 请求。"
        val (cookie, ua) = session()
        Thread {
            val outcome = QuarkMediaReturner.reconcile(activity.applicationContext, cookie, ua)
            activity.runOnUiThread {
                if (disposed || ticket != generation ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                setWriteBusy(false)
                if (outcome.verified) {
                    snapshot = null
                    selected = null
                    source = null
                    target = null
                    list.removeAllViews()
                }
                status.text = outcome.message
                refresh()
            }
        }.start()
    }
}
