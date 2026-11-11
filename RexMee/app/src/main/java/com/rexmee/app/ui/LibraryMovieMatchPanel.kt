package com.rexmee.app.ui

import com.rexmee.app.core.MetadataCapabilityHost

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
    private val searchButton = ui.action("TMDB · 搜索电影（只读）") { start() }
    private val clearButton = ui.action("解除本机 TMDB 绑定") { clear() }
    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()

    init {
        view.addView(ui.subheading("作品识别 · TMDB"))
        view.addView(info.apply { setPadding(0, dp(7), 0, dp(8)) })
        view.addView(searchButton, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(clearButton, LinearLayout.LayoutParams(-1, dp(44)).apply {
            topMargin = dp(8)
        })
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

    fun previewFor(file: ScannedCloudItem): String? {
        val match = bindings.read(file) ?: return null
        val folder = try {
            MediaScrapeNaming.propose(file.name,
                match.originalTitle.ifBlank { match.title },
                match.year.toInt(), match.id).folder
        } catch (_: IllegalArgumentException) {
            "源文件名需要人工复核，暂不允许正式整理"
        }
        return "TMDB 人工确认：#" + match.id + " · " + match.title + " (" + match.year +
            ")\n整理预览：" + folder + "（仅预览，不修改网盘）"
    }

    private fun render() {
        val file = selected
        val inferred = file?.let { MediaNaming.movieIdentity(it.name) }
        val match = file?.let { bindings.read(it) }
        info.text = when {
            file == null -> "先扫描两库，再选择 Library 电影文件。"
            inferred == null -> "文件名缺少电影标题和年份；本版不自动改名或猜测绑定。"
            match == null -> "文件名推测：" + inferred.title + " (" + inferred.year + ") · 未绑定 TMDB"
            else -> "已确认 TMDB #" + match.id + " · " + match.title + " (" + match.year + ")" +
                "\n建议目录：" + (try {
                    MediaScrapeNaming.propose(file.name,
                        match.originalTitle.ifBlank { match.title },
                        match.year.toInt(), match.id).folder
                } catch (_: IllegalArgumentException) { "需人工复核原文件名" })
        }
        searchButton.isEnabled = !disposed && !loading && inferred != null
        clearButton.visibility = if (match != null) View.VISIBLE else View.GONE
        clearButton.isEnabled = !disposed && !loading && match != null
    }

    private fun start() {
        val file = selected ?: return
        val inferred = MediaNaming.movieIdentity(file.name) ?: return
        if (disposed || loading) return
        if (!settings.configured()) {
            feedback.text = "请先配置 TMDB Token"
            feedback.visibility = View.VISIBLE
            return
        }
        val token = try { settings.token() } catch (_: Exception) {
            feedback.text = "TMDB Token 无法读取"
            feedback.visibility = View.VISIBLE
            return
        }
        val ticket = ++generation
        loading = true
        onBusyChanged(true)
        feedback.text = ""
        feedback.visibility = View.GONE
        render()
        Thread {
            val result = try {
                Pair(MetadataCapabilityHost.searchMovie(inferred, token), null)
            } catch (e: DiscoveryException) {
                Pair(emptyList<DiscoveryTitle>(), e.type)
            } catch (_: Exception) {
                Pair(emptyList<DiscoveryTitle>(), DiscoveryFailure.NETWORK)
            }
            activity.runOnUiThread {
                if (disposed || ticket != generation || selected != file ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                loading = false
                render()
                onBusyChanged(false)
                if (result.second != null) {
                    feedback.visibility = View.VISIBLE
                    feedback.text = when (result.second) {
                        DiscoveryFailure.AUTH -> "TMDB Token 无效或未授权。"
                        DiscoveryFailure.RATE_LIMIT -> "TMDB 请求过于频繁。"
                        DiscoveryFailure.UNEXPECTED -> "TMDB 数据格式无法识别。"
                        else -> "TMDB 网络连接失败，未保存匹配。"
                    }
                } else if (result.first.isEmpty()) {
                    feedback.text = "没有匹配候选"
                    feedback.visibility = View.VISIBLE
                } else {
                    choose(file, ticket, inferred.year, result.first)
                }
            }
        }.start()
    }

    private fun choose(file: ScannedCloudItem, ticket: Int, year: Int,
                       matches: List<DiscoveryTitle>) {
        val labels = matches.map {
            it.title + " (" + it.year + ") · TMDB #" + it.id +
                (if (it.year != year.toString()) " · 年份不一致" else "")
        }.toTypedArray()
        RexMeeDialogs.options(activity, "选择电影（不会自动匹配）", labels) { index ->
            if (disposed || ticket != generation || selected != file) return@options
            val chosen = matches[index]
                RexMeeAlertBuilder(activity).setTitle("确认 TMDB #" + chosen.id)
                    .setMessage("来源：" + file.path + "\n电影：" + chosen.title +
                        " (" + chosen.year + ")\nTMDB ID：" + chosen.id +
                        (if (chosen.year != year.toString())
                            "\n警告：年份不一致。" else "") +
                        "\n\n仅保存本机匹配，不改名、不移动、不上架、不解除限制。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认绑定") { _, _ ->
                        if (disposed || ticket != generation || selected != file)
                            return@setPositiveButton
                        feedback.text = try {
                            bindings.save(file, chosen)
                            onChanged()
                            "绑定成功；可重新选择以更换 TMDB ID。"
                        } catch (_: Exception) { "本机保存失败，云端未修改。" }
                        render()
                    }.show()
        }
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
