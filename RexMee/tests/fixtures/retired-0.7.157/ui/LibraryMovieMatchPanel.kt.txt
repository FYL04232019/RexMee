package com.rexmee.app.ui

import com.rexmee.app.core.extensions.FilenameAnalysis
import com.rexmee.app.core.plugins.filenameAnalysisFailure

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.LinearLayout
import com.rexmee.app.core.*
import com.rexmee.app.storage.DiscoverySettingsStore
import com.rexmee.app.storage.LibraryMovieBindingStore

/**
 * Explicit human-confirmed TMDB association; no cloud writes or publication.
 */
internal class LibraryMovieMatchPanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors,
    private val posterRows: MovieCandidatePosterRows,
    private val analyze: (String) -> FilenameAnalysis,
    private val onReviewed: (Boolean) -> Unit,
    private val onChanged: () -> Unit,
    private val onBusyChanged: (Boolean) -> Unit = {}
) {
    private val settings = DiscoverySettingsStore(activity.applicationContext)
    private val bindings = LibraryMovieBindingStore(activity.applicationContext)
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var loading = false
    private var selected: ScannedCloudItem? = null
    val view = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val info = ui.caption("未选择电影")
    private val feedback = ui.caption("").apply { visibility = View.GONE }
    private val searchButton = ui.action("预览审核") { start() }
    private val manageButton = ui.text("管理 TMDB 绑定", 13f).apply {
        setTextColor(colors.accent)
        PageTextRoles.markBareBlueAction(this)
        gravity = android.view.Gravity.CENTER_VERTICAL
        minHeight = activity.rexDp(48f).toInt()
        isFocusable = true
        setOnClickListener {
            val match = selected?.let { bindings.read(it) } ?: return@setOnClickListener
            RexMeeDialogs.actions(activity, "TMDB #" + match.id, listOf(
                RexMeeDialogs.Action("重新搜索电影") { start() },
                RexMeeDialogs.Action("解除本机 TMDB 绑定") { clear() }
            ))
        }
    }
    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()

    init {
        view.addView(info.apply { setPadding(0, dp(5), 0, dp(4)) })
        view.addView(searchButton, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(manageButton, LinearLayout.LayoutParams(-1, -2))
        view.addView(feedback.apply { setPadding(0, dp(8), 0, dp(8)) })
        render()
    }

    fun dispose() { generation++; disposed = true; onBusyChanged(false) }

    fun selectSource(file: ScannedCloudItem?) {
        generation++ // Discard responses/dialogs for the previous source.
        loading = false
        onBusyChanged(false)
        selected = file
        feedback.text = ""
        feedback.visibility = View.GONE
        render()
    }

    private fun render() {
        val file = selected
        val inferred = file?.let { MediaNaming.movieIdentity(it.name) }
        val match = file?.let { bindings.read(it) }
        info.text = when {
            file == null -> ""
            match != null -> match.title + "（" + match.year + "） · 已绑定 TMDB"
            inferred == null -> ""
            else -> "未绑定 TMDB"
        }
        info.visibility = if (info.text.isEmpty()) View.GONE else View.VISIBLE
        searchButton.visibility = if (file != null && match == null) View.VISIBLE else View.GONE
        searchButton.isEnabled = !disposed && !loading && file != null
        manageButton.visibility = if (match != null) View.VISIBLE else View.GONE
        manageButton.isEnabled = !disposed && !loading && match != null
    }

    fun start(cancel: () -> Unit = {}) {
        val file = selected ?: return
        if (disposed || loading) return
        val ticket = ++generation
        val bound = bindings.read(file)
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
        }
        val summary = if (bound == null) "待审核 1 项" else
            "已绑定 TMDB #" + bound.id + " · " + bound.title
        val spinner = inlineLoadingSpinner(activity, colors)
        body.addView(spinner, LinearLayout.LayoutParams(-1, dp(48)))
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW)
            .setCustomTitle(flowHeading(activity,"预览审核",FlowTone.PREVIEW,summary))
            .setView(body).setNegativeButton("取消", null)
            .setNeutralButton("剧集", null)
            .setPositiveButton("确认", null).create()
        var picker: TmdbCandidateReview? = null
        var accepted = false
        val valid = { !disposed && ticket == generation && selected == file &&
            dialog.isShowing && !activity.isFinishing && !activity.isDestroyed }
        loading = true
        onBusyChanged(true)
        render()
        dialog.setOnDismissListener {
            picker?.close()
            if (!disposed && ticket == generation && selected == file) {
                loading = false
                if (!accepted) onBusyChanged(false)
                render()
                if (!accepted) cancel()
            }
        }
        fun advance(movie: Boolean) {
            accepted = true
            loading = false
            onBusyChanged(false)
            dialog.dismiss()
            render()
            onReviewed(movie)
        }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            if (valid()) advance(false)
        }
        val confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        confirm.isEnabled = false
        fun warn(message: String) {
            android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_SHORT).show()
        }
        confirm.setOnClickListener {
            if (!valid()) return@setOnClickListener
            if (picker?.namingPending == true) {
                warn("正在读取片名，请稍候")
                return@setOnClickListener
            }
            val movie = picker?.selected
            if (movie == null || movie.mediaType != "movie" || movie.id <= 0 ||
                (movie.year.toIntOrNull() ?: 0) !in 1900..2099) {
                warn("请选择有有效年份的 TMDB 电影")
                return@setOnClickListener
            }
            val choice = picker?.namingChoice
            val chosen = if (choice == null) movie else movie.copy(title = choice.title)
            if (bindings.read(file) != bound) {
                warn("绑定已变化，请重新审核")
                return@setOnClickListener
            }
            if (chosen.id != bound?.id || choice != null) {
                try {
                    bindings.save(file, chosen)
                    onChanged()
                } catch (_: Exception) {
                    warn("保存绑定失败，请重新核对")
                    return@setOnClickListener
                }
            }
            advance(true)
        }
        Thread {
            val token = runCatching { settings.token() }.getOrNull()
            val result = runCatching { analyze(file.name) }
            val hints = result.getOrNull()?.let { MediaAutoMovieQuery.fromPlugin(it) }
            val candidates = runCatching {
                when {
                    bound != null -> listOf(DiscoveryTitle(bound.id, bound.title,
                        bound.originalTitle, "", bound.year, null, null, "movie"))
                    hints == null || token.isNullOrBlank() -> emptyList()
                    else -> MetadataCapabilityHost.searchMovie(
                        MovieIdentity(hints.primaryTitle, hints.year), token)
                }
            }
            activity.runOnUiThread {
                if (!valid()) return@runOnUiThread
                onBusyChanged(false)
                body.removeView(spinner)
                val review = TmdbCandidateReview(activity, ui, posterRows, file.path,
                    hints, candidates.getOrDefault(emptyList()), token, valid)
                picker = review
                body.addView(review.view, LinearLayout.LayoutParams(-1, -2))
                if (token.isNullOrBlank()) body.addView(ui.caption("请先配置 TMDB Token"))
                else if (candidates.isFailure) body.addView(ui.caption("TMDB 查询失败，请重新搜索"))
                result.exceptionOrNull()?.let { error ->
                    body.addView(ui.caption(filenameAnalysisFailure(error)))
                }
                if (result.isSuccess && hints == null)
                    body.addView(ui.caption("Media Intelligence 未识别出片名，请手动搜索"))
                confirm.isEnabled = true
            }
        }.start()
    }

    private fun clear() {
        val file = selected ?: return
        if (disposed || loading || bindings.read(file) == null) return
        val ticket = generation
        RexMeeAlertBuilder(activity).setTitle("解除本机电影绑定")
            .setMessage("仅清除当前文件的本机元数据；云盘不变。")
            .setNegativeButton("取消", null)
            .setPositiveButton("解除绑定") { _, _ ->
                if (disposed || ticket != generation || selected != file)
                    return@setPositiveButton
                feedback.text = try {
                    bindings.clear(file)
                    onChanged()
                    "已解除本机绑定。"
                } catch (_: Exception) { "解除失败，请重新检查。" }
                render()
            }.show()
    }
}
