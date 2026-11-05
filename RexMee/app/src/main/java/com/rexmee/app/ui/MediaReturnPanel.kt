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
    private val embedded: Boolean = false
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var busy = false
    private var snapshot: DualScanResult? = null
    private var selected: PublishedResource? = null
    private var source: ScannedCloudItem? = null
    private var target: ScannedCloudItem? = null
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val sourceText = ui.caption("来源：仅支持由 RexMee 上架并验证的 Media 文件")
    private val targetText = ui.caption("回库目录：等待选择实际存在的 Library 目录")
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
        view.addView(ui.caption("从 Media 资源列表选择已由 RexMee 上架的文件；下架前需扫描全部。" +
            "下架前先撤销 RexMee 本地发布状态，然后把该文件移动到你选定的现有 Library 目录。" +
            "不会删除、复制、重命名、创建文件夹，也不能撤销外部播放器已缓存的直链。")
            .apply { setPadding(0, dp(8), 0, dp(10)) })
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
            list.addView(ui.caption("下架需要同次扫描全部；分次缓存只能浏览，不能执行 Move。"))
            status.text = "请点击上方「扫描全部」取得同次双库扫描。"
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
        if (offered == 0)
            list.addView(ui.caption("没有符合条件的已发布记录。现有 Media 文件不会被自动视为 RexMee 已上架文件。"))
        status.text = "找到 " + offered + " 项可供核对的已发布视频（最多显示 60 项）。"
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
        if (snap?.jointlyScanned != true || !snap.media.complete || !snap.library.complete) {
            status.text = "下架前必须点击「扫描全部」取得同次双库结果；不会使用旧缓存授权移动。"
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
        val snap = snapshot ?: return
        if (!snap.library.complete || !snap.media.complete) return
        val rootId = snap.library.rootFid ?: return
        val root = ScannedCloudItem("Library", rootId, "0", "/Library", "Library", true, null)
        val options = listOf(root) + snap.library.entries
            .filter { it.folder && it.path.split('/').none { name ->
                name == QuarkMoveProbe.FOLDER
            }}.sortedBy { it.path.lowercase(java.util.Locale.ROOT) }
        val wrapper = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val filter = EditText(activity).apply {
            hint = "搜索 Library 目录"
            textSize = 14f
            isSingleLine = true
        }
        val names = ArrayList<String>()
        val matches = ArrayList<ScannedCloudItem>()
        val adapter = ArrayAdapter(activity, android.R.layout.simple_list_item_1, names)
        val entries = ListView(activity).apply { this.adapter = adapter }
        fun update(query: String) {
            names.clear()
            matches.clear()
            for (candidate in options) {
                if (query.isBlank() || candidate.path.contains(query, ignoreCase = true)) {
                    matches.add(candidate)
                    names.add(candidate.path)
                    if (matches.size >= 90) break
                }
            }
            adapter.notifyDataSetChanged()
        }
        filter.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                update(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        wrapper.addView(filter, LinearLayout.LayoutParams(-1, dp(50)))
        wrapper.addView(entries, LinearLayout.LayoutParams(-1, dp(370)))
        val dialog = AlertDialog.Builder(activity)
            .setTitle("选择真实 Library 回库目录")
            .setView(wrapper)
            .setNegativeButton("取消", null).create()
        entries.setOnItemClickListener { _, _, index, _ ->
            target = matches.getOrNull(index)
            status.text = "已选择回库目录；云端操作前还会重新验证目录 ID 和目标冲突。"
            refresh()
            dialog.dismiss()
        }
        update("")
        dialog.show()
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
        targetButton.isEnabled = !disposed && !busy && selected != null &&
            snapshot?.library?.complete == true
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
        AlertDialog.Builder(activity).setTitle("确认撤销发布并回库")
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
        busy = true
        refresh()
        status.text = "核对网盘来源和目标；撤销发布后执行单次 Move…"
        val (cookie, ua) = session()
        Thread {
            val outcome = QuarkMediaReturner.execute(
                activity.applicationContext, plan, true, cookie, ua)
            activity.runOnUiThread {
                if (disposed || ticket != generation ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                busy = false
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
        busy = true
        refresh()
        status.text = "只读核实上次回库；不会再发 Move 请求。"
        val (cookie, ua) = session()
        Thread {
            val outcome = QuarkMediaReturner.reconcile(activity.applicationContext, cookie, ua)
            activity.runOnUiThread {
                if (disposed || ticket != generation ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                busy = false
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
