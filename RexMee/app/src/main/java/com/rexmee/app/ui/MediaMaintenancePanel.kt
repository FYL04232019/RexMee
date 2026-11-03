package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.EditText
import android.widget.LinearLayout
import com.rexmee.app.core.*

/**
 * M6-25: select and explicitly authorize ONE Media write at a time.
 * Can only receive a fresh complete Media scan. Does not batch or auto-continue.
 */
internal class MediaMaintenancePanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var busy = false
    private var media: ScannedArea? = null
    private var selected: ScannedCloudItem? = null
    private var files = emptyList<ScannedCloudItem>()
    private var shown = 0
    private val pageSize = 24
    val view = ui.panel()
    private val status = ui.caption("尚未扫描 Media；请在上方执行完整的只读审计。")
    private val summary = ui.caption("目标标准固定为 /Media/Movies 与 /Media/TV Shows。")
    private val selection = ui.caption("尚未选择要整理的 Media 文件。")
    private val planText = ui.caption("先选择 Media 视频，然后人工核实英文片名及年份。")
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val filter = EditText(activity).apply {
        hint = "按文件名／路径筛选 Media 视频"
        textSize = 13f
        isSingleLine = true
    }
    private val englishName = EditText(activity).apply {
        hint = "已核对的英文电影片名"
        textSize = 14f
        isSingleLine = true
    }
    private val year = EditText(activity).apply {
        hint = "上映年份（4 位）"
        textSize = 14f
        isSingleLine = true
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
    }
    private val createMovies = ui.action("创建标准 Movies 分类目录") {
        confirmRoot(MediaCollectionType.MOVIE)
    }
    private val createSeries = ui.action("创建标准 TV Shows 分类目录") {
        confirmRoot(MediaCollectionType.SERIES)
    }
    private val execute = ui.action("确认单部电影下一步整理", true) { confirmMovie() }
    private val recover = ui.action("只读核实未决 Media 整理") { reconcile() }
    private val more = ui.action("查看更多 Media 视频") { addFiles() }
    private fun dp(x: Int) = activity.rexDp(x.toFloat()).toInt()

    private fun listen(field: EditText, callback: () -> Unit) {
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                callback()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    init {
        view.addView(ui.subheading("Media · 实际标准化整理"))
        view.addView(ui.caption(
            "正式目标：Movies/Title (Year)/Title (Year).mkv，" +
            "TV Shows/Series (Year)/Season 01/Series S01E01.mkv。" +
            "旧 Media 目录只作为来源，不再决定标准。一次只允许人工确认一项 Create Folder / Move / Rename。" +
            "不会复制、删除或自动批量操作。外部播放器历史直链可能需要刷新。"
        ).apply { setPadding(0, dp(8), 0, dp(12)) })
        view.addView(summary)
        view.addView(createMovies, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        view.addView(createSeries, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(6)
        })
        view.addView(status.apply { setPadding(0, dp(12), 0, dp(8)) })
        view.addView(ui.subheading("选择现有 Media 电影文件"))
        view.addView(filter, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(list)
        view.addView(more, LinearLayout.LayoutParams(-1, dp(44)))
        more.visibility = View.GONE
        view.addView(selection.apply { setPadding(0, dp(12), 0, dp(8)) })
        view.addView(englishName, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(year, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        view.addView(planText.apply { setPadding(0, dp(12), 0, dp(10)) })
        view.addView(execute, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(recover, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        listen(filter) { updateCandidates() }
        listen(englishName) { refresh() }
        listen(year) { refresh() }
        refresh()
    }

    fun dispose() {
        generation++
        disposed = true
    }

    fun acceptScan(area: ScannedArea) {
        if (disposed || busy) return
        media = area
        selected = null
        if (area.complete && area.name == "Media") {
            status.text = "已取得本次完整的 Media 扫描。请逐项选择进行规范化。"
        } else status.text = "Media 扫描不完整，正式整理已禁止。"
        englishName.setText("")
        year.setText("")
        updateCandidates()
        refresh()
    }

    private fun updateCandidates() {
        val area = media
        val query = filter.text.toString().trim()
        files = if (area?.complete != true) emptyList() else area.entries
            .filter { !it.folder && MediaDirectoryRules.video(it.name) &&
                (query.isEmpty() || it.path.contains(query, ignoreCase = true)) }
            .sortedBy { it.path.lowercase(java.util.Locale.ROOT) }
        shown = 0
        list.removeAllViews()
        addFiles()
    }

    private fun addFiles() {
        if (disposed) return
        val end = minOf(shown + pageSize, files.size)
        for (i in shown until end) {
            val file = files[i]
            val button = ui.action("选择：" + file.name) {
                if (disposed || busy || media?.entries?.contains(file) != true) return@action
                selected = file
                val inferred = MediaNaming.movieIdentity(file.name)
                val title = inferred?.title?.takeIf {
                    it.all { c -> c.code in 32..126 }
                }.orEmpty()
                englishName.setText(title)
                year.setText(inferred?.year?.toString().orEmpty())
                selection.text = "当前选择：" + file.path +
                    "\nFID：" + file.fid + "；请人工核实片名与年份。"
                refresh()
            }
            list.addView(button, LinearLayout.LayoutParams(-1, dp(44)).apply {
                bottomMargin = dp(5)
            })
        }
        shown = end
        more.visibility = if (shown < files.size) View.VISIBLE else View.GONE
    }

    private fun proposalError(): String? {
        val a = media ?: return null
        val f = selected ?: return null
        val releaseYear = year.text.toString().toIntOrNull() ?: return null
        return try {
            QuarkMediaMaintainer.prepare(activity.applicationContext, a, f,
                englishName.text.toString(), releaseYear)
            null
        } catch (e: MediaMaintainBlocked) { e.reason }
        catch (_: Exception) { "请检查文件、英文标题及年份" }
    }

    private fun proposal(): MediaMaintainStep? {
        val a = media ?: return null
        val f = selected ?: return null
        val movieYear = year.text.toString().toIntOrNull() ?: return null
        return try {
            QuarkMediaMaintainer.prepare(activity.applicationContext, a, f,
                englishName.text.toString(), movieYear)
        } catch (_: Exception) { null }
    }

    private fun refresh() {
        val a = media
        val pending = QuarkMediaMaintainer.hasPending(activity.applicationContext)
        val can = !disposed && !busy && a?.complete == true &&
            a.name == "Media" && !pending
        val movie = a?.let {
            try { QuarkMediaMaintainer.rootStep(it, MediaCollectionType.MOVIE) }
            catch (_: Exception) { null }
        }
        val shows = a?.let {
            try { QuarkMediaMaintainer.rootStep(it, MediaCollectionType.SERIES) }
            catch (_: Exception) { null }
        }
        createMovies.isEnabled = can && movie != null
        createSeries.isEnabled = can && shows != null
        val p = proposal()
        execute.isEnabled = can && p?.operation != null
        recover.isEnabled = !disposed && !busy && pending
        val rootInfo = if (a?.complete == true) {
            "Movies：" + (if (movie == null) "已存在／冲突（请查看审计）" else "待创建") +
            " · TV Shows：" + (if (shows == null) "已存在／冲突（请查看审计）" else "待创建")
        } else "请先完成 Media 只读扫描"
        summary.text = "行业标准目标：/Media/Movies、/Media/TV Shows\n" + rootInfo
        planText.text = if (p == null) {
            "尚无有效整理计划：" + (proposalError()
                ?: "请选择一部 Media 电影，并明确填写英文片名和年份。")
        } else "当前步骤：" + (p.operation ?: "无需修改") +
            "\n来源：" + p.from + "\n目标：" + p.to +
            "\n" + p.summary +
            "\n每次只会执行当前一步；完成后必须重新扫描。"
    }

    private fun session(): Pair<String?, String?> {
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        return cookie to agent
    }

    private fun confirmRoot(type: MediaCollectionType) {
        if (disposed || busy) return
        val a = media ?: return
        val p = try { QuarkMediaMaintainer.rootStep(a, type) }
            catch (_: Exception) { null } ?: return
        AlertDialog.Builder(activity)
            .setTitle("真实创建标准分类目录")
            .setMessage("目标：" + p.to +
                "\n\n仅创建这个目录；不会移动、改名或删除旧目录。" +
                "\n需要真实写入夸克网盘，操作前会重新完整读取 Media。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认创建") { _, _ -> startRoot(a, type) }.show()
    }

    private fun startRoot(area: ScannedArea, type: MediaCollectionType) {
        if (disposed || busy) return
        val ticket = ++generation
        busy = true
        refresh()
        status.text = "正在真实创建唯一标准分类目录并核实…"
        val (cookie, agent) = session()
        Thread {
            val result = QuarkMediaMaintainer.executeRoot(
                activity.applicationContext, area, type, true, cookie, agent)
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                busy = false
                media = null
                selected = null
                status.text = result.message
                updateCandidates()
                refresh()
            }
        }.start()
    }

    private fun confirmMovie() {
        if (disposed || busy) return
        val area = media ?: return
        val file = selected ?: return
        val title = englishName.text.toString()
        val releaseYear = year.text.toString().toIntOrNull() ?: return
        val p = proposal() ?: return
        if (p.operation == null) return
        AlertDialog.Builder(activity)
            .setTitle("确认 Media 真实单步整理")
            .setMessage("已人工确认：\n片名 " + title + " (" + releaseYear + ")" +
                "\n来源：" + p.from + "\n目标：" + p.to +
                "\n本次操作：" + p.operation +
                "\n\n这会真实修改云端路径。已发布资源的本机路径记录将在 GET 核验后同步；" +
                "第三方播放器已缓存的链接可能需要刷新。" +
                "\n禁止批量、复制、覆盖、删除和未确认的自动继续。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认当前一步") { _, _ ->
                startMovie(area, file, title, releaseYear)
            }.show()
    }

    private fun startMovie(area: ScannedArea, file: ScannedCloudItem,
                           title: String, releaseYear: Int) {
        if (disposed || busy) return
        val ticket = ++generation
        busy = true
        refresh()
        status.text = "正在真实整理，提交单次写入并重新验证 FID…"
        val (cookie, agent) = session()
        Thread {
            val result = QuarkMediaMaintainer.executeMovie(activity.applicationContext,
                area, file, title, releaseYear, true, cookie, agent)
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                busy = false
                media = null
                selected = null
                englishName.setText("")
                year.setText("")
                status.text = result.message
                updateCandidates()
                refresh()
            }
        }.start()
    }

    private fun reconcile() {
        if (disposed || busy || !QuarkMediaMaintainer.hasPending(activity.applicationContext))
            return
        val ticket = ++generation
        busy = true
        refresh()
        status.text = "仅使用 GET 核实未决 Media 操作，不会再提交写入…"
        val (cookie, agent) = session()
        Thread {
            val result = QuarkMediaMaintainer.reconcile(
                activity.applicationContext, cookie, agent)
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                busy = false
                media = null
                selected = null
                status.text = result.message
                updateCandidates()
                refresh()
            }
        }.start()
    }
}
