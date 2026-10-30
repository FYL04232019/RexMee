package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.text.TextUtils
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.QuarkDriveBrowser
import com.rexmee.app.core.QuarkDriveEntry
import com.rexmee.app.core.QuarkWebReadStatus
import com.rexmee.app.core.QuarkWebSessionReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Native file/folder explorer; browser WebView is only used elsewhere for website login. */
internal class QuarkNativeBrowserPanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val enabled: () -> Boolean,
    private val colors: RexMeeColors
) {
    private data class Folder(val fid: String, val title: String)
    private val stack = mutableListOf(Folder("0", "根目录"))
    private val entries = mutableListOf<QuarkDriveEntry>()
    private var generation = 0
    private var disposed = false
    private var loading = false
    private var nextPage = 1
    private var hasMore = false
    private var total: Int? = null
    private val dates = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    val view = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val path = ui.caption("根目录")
    private val status = ui.caption("准备读取文件…")
    private val items = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val backButton: Button = ui.action("‹ 上一级") { back() }
    private val refreshButton: Button = ui.action("刷新") { refresh() }
    private val moreButton: Button = ui.action("加载更多") { loadNext() }

    private fun dp(value: Int) =
        (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    init {
        val toolbar = ui.row()
        toolbar.addView(backButton, LinearLayout.LayoutParams(0, dp(44), 1f))
        toolbar.addView(refreshButton, LinearLayout.LayoutParams(0, dp(44), 1f))
        view.addView(toolbar)
        view.addView(path.apply { setPadding(0, dp(8), 0, dp(8)) })
        view.addView(status.apply { setPadding(0, dp(4), 0, dp(8)) })
        view.addView(items)
        view.addView(moreButton, LinearLayout.LayoutParams(-1, dp(44)).apply {
            topMargin = dp(8)
        })
        updateControls()
    }

    fun dispose() {
        generation++
        disposed = true
        loading = false
    }

    fun back(): Boolean {
        if (disposed || stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        reload()
        return true
    }

    fun loadRoot() {
        if (disposed) return
        stack.clear()
        stack.add(Folder("0", "根目录"))
        reload()
    }

    private fun enter(entry: QuarkDriveEntry) {
        if (disposed || !entry.isDirectory || !QuarkDriveBrowser.validFolderId(entry.fid)) return
        stack.add(Folder(entry.fid, entry.name))
        reload()
    }

    private fun refresh() {
        if (!disposed) reload()
    }

    private fun updateControls() {
        backButton.isEnabled = !disposed && stack.size > 1
        refreshButton.isEnabled = !disposed
        path.text = stack.joinToString(" / ") { it.title }
        moreButton.visibility =
            if (!disposed && hasMore && !loading) View.VISIBLE else View.GONE
    }

    private fun reload() {
        generation++
        loading = false
        entries.clear()
        nextPage = 1
        total = null
        hasMore = false
        items.removeAllViews()
        status.text = "正在加载 " + stack.last().title + "…"
        updateControls()
        loadNext()
    }

    private fun loadNext() {
        if (disposed || loading || nextPage !in 1..1000) return
        if (nextPage > 1 && !hasMore) return
        if (!enabled()) {
            status.text = "网盘插件已停用。请启用后刷新。"
            return
        }
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val ua = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        val fid = stack.last().fid
        val page = nextPage
        val ticket = ++generation
        loading = true
        status.text = if (page == 1) "正在加载文件…" else "正在加载第 $page 页…"
        updateControls()
        Thread {
            val result = QuarkDriveBrowser.listFolder(fid, page, cookie, ua)
            activity.runOnUiThread {
                if (disposed || ticket != generation || activity.isFinishing || activity.isDestroyed) {
                    return@runOnUiThread
                }
                loading = false
                if (result.status == QuarkWebReadStatus.VERIFIED_READ) {
                    val known = entries.mapTo(HashSet<String>()) { it.fid }
                    for (entry in result.entries) {
                        if (known.add(entry.fid)) {
                            entries.add(entry)
                            addEntry(entry)
                        }
                    }
                    total = result.total ?: total
                    nextPage = page + 1
                    hasMore = result.hasMore
                    status.text = if (entries.isEmpty()) "当前文件夹为空"
                        else "已加载 " + entries.size + " 项" +
                            (total?.let { " / 共 " + it + " 项" } ?: "") +
                            (if (hasMore) " · 可继续加载" else " · 已全部加载")
                } else {
                    status.text = when (result.status) {
                        QuarkWebReadStatus.NO_DOMAIN_COOKIE ->
                            "缺少夸克网盘文件接口的登录会话。请先通过电脑版网页登录，再刷新。"
                        QuarkWebReadStatus.DESKTOP_UA_UNAVAILABLE ->
                            "当前设备无法提供电脑版浏览器标识。"
                        QuarkWebReadStatus.LOGIN_REQUIRED ->
                            "登录会话失效或接口拒绝访问，请重新登录。"
                        QuarkWebReadStatus.HTTP_FAILURE ->
                            "接口请求失败（HTTP " + (result.httpStatus ?: 0) + "）。请点击刷新。"
                        QuarkWebReadStatus.REJECTED ->
                            "夸克接口拒绝读取。请检查登录状态。"
                        QuarkWebReadStatus.UNEXPECTED_RESPONSE ->
                            "文件列表格式异常，未能展示结果。"
                        QuarkWebReadStatus.NETWORK_FAILURE ->
                            "网络请求失败，请点击刷新。"
                        QuarkWebReadStatus.VERIFIED_READ -> "读取完成"
                    }
                    hasMore = page > 1
                }
                updateControls()
            }
        }.start()
    }

    private fun fileSize(value: Long?): String {
        if (value == null) return "大小未知"
        if (value < 1024) return "$value B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var scaled = value.toDouble()
        var i = -1
        do {
            scaled /= 1024.0
            i++
        } while (scaled >= 1024 && i < units.lastIndex)
        return String.format(Locale.getDefault(), "%.1f %s", scaled, units[i])
    }

    private fun date(value: Long?): String? = value?.let {
        try { dates.format(Date(it)) } catch (_: Exception) { null }
    }

    private fun addEntry(entry: QuarkDriveEntry) {
        val row = ui.row().apply {
            setPadding(0, dp(11), 0, dp(11))
            minimumHeight = dp(60)
            isClickable = true
            isFocusable = true
            contentDescription = (if (entry.isDirectory) "文件夹 " else "文件 ") + entry.name
        }
        val icon: View = if (entry.isDirectory) {
            // Preserve the already accepted folder glyph exactly.
            QuarkFileGlyph(activity, true, colors.accent)
        } else {
            ImageView(activity).apply {
                // Official Lucide vector assets packaged locally. Never loaded from the network.
                setImageResource(QuarkFileTypeIcons.resourceFor(entry.name))
                setColorFilter(colors.secondaryText)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "文件类型"
            }
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)).apply {
            rightMargin = dp(12)
        })
        val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(ui.text(entry.name, 14f, entry.isDirectory).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        val detail = if (entry.isDirectory) "文件夹" else fileSize(entry.sizeBytes)
        texts.addView(ui.caption(detail + (date(entry.updatedAtMillis)?.let { " · " + it } ?: "")))
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        if (entry.isDirectory) {
            row.addView(ui.text("›", 20f, secondary = true).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(20), dp(32)))
            row.setOnClickListener { enter(entry) }
        } else {
            row.setOnClickListener {
                AlertDialog.Builder(activity).setTitle(entry.name)
                    .setMessage("文件大小：" + fileSize(entry.sizeBytes) +
                        (date(entry.updatedAtMillis)?.let { "\n更新时间：" + it } ?: "") +
                        "\n本版仅支持原生文件浏览，不执行下载或转存。")
                    .setPositiveButton("确定", null).show()
            }
        }
        items.addView(row, LinearLayout.LayoutParams(-1, -2))
        items.addView(ui.divider(), LinearLayout.LayoutParams(-1, dp(1)))
    }
}


/** Folder and document icons use the same 24-unit / 1.8-stroke system as RexMee tabs. */
internal class QuarkFileGlyph(context: Context, private val folder: Boolean, ink: Int) :
    android.view.View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        strokeWidth = 1.8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val unit = minOf(width, height) / 24f
        if (unit <= 0f) return
        val saved = canvas.save()
        canvas.translate((width - 24 * unit) / 2f, (height - 24 * unit) / 2f)
        canvas.scale(unit, unit)
        if (folder) {
            val outline = Path().apply {
                moveTo(3f, 7.5f)
                cubicTo(3f, 6.2f, 4f, 5.2f, 5.3f, 5.2f)
                lineTo(9.2f, 5.2f)
                lineTo(11.7f, 7.7f)
                lineTo(18.7f, 7.7f)
                cubicTo(20f, 7.7f, 21f, 8.7f, 21f, 10f)
                lineTo(21f, 18.1f)
                cubicTo(21f, 19.4f, 20f, 20.4f, 18.7f, 20.4f)
                lineTo(5.3f, 20.4f)
                cubicTo(4f, 20.4f, 3f, 19.4f, 3f, 18.1f)
                close()
            }
            canvas.drawPath(outline, stroke)
        } else {
            val sheet = Path().apply {
                moveTo(6f, 2.8f)
                lineTo(14f, 2.8f)
                lineTo(19f, 7.8f)
                lineTo(19f, 19f)
                cubicTo(19f, 20.2f, 18.2f, 21f, 17f, 21f)
                lineTo(6f, 21f)
                cubicTo(4.8f, 21f, 4f, 20.2f, 4f, 19f)
                lineTo(4f, 5f)
                cubicTo(4f, 3.8f, 4.8f, 2.8f, 6f, 2.8f)
                close()
            }
            canvas.drawPath(sheet, stroke)
            val corner = Path().apply {
                moveTo(14f, 3f)
                lineTo(14f, 8f)
                lineTo(19f, 8f)
            }
            canvas.drawPath(corner, stroke)
            canvas.drawLine(8f, 12.5f, 15f, 12.5f, stroke)
            canvas.drawLine(8f, 16.5f, 14f, 16.5f, stroke)
        }
        canvas.restoreToCount(saved)
    }
}


/** Exact Lucide standard file-type vectors, selected by extension (case-insensitive). */
internal object QuarkFileTypeIcons {
    fun resourceFor(filename: String): Int {
        val extension = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (extension) {
            "mkv", "mp4", "avi", "mov", "wmv", "flv", "webm", "m4v", "m2ts", "mts", "mpg", "mpeg", "3gp" ->
                com.rexmee.app.R.drawable.lucide_file_play
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg", "tif", "tiff" ->
                com.rexmee.app.R.drawable.lucide_file_image
            "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "zst", "tgz", "iso" ->
                com.rexmee.app.R.drawable.lucide_file_archive
            "apk", "aab", "apks", "xapk" ->
                com.rexmee.app.R.drawable.lucide_package
            "exe", "msi", "msix", "appimage", "dmg" ->
                com.rexmee.app.R.drawable.lucide_app_window
            "mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "wma", "ape" ->
                com.rexmee.app.R.drawable.lucide_file_music
            "csv", "xls", "xlsx", "ods" ->
                com.rexmee.app.R.drawable.lucide_file_spreadsheet
            "json", "xml", "yaml", "yml", "js", "ts", "py", "sh", "bat", "cmd", "kt",
            "java", "html", "css", "php", "go", "rs", "strm" ->
                com.rexmee.app.R.drawable.lucide_file_code
            "txt", "md", "pdf", "doc", "docx", "odt", "rtf", "srt", "ass", "ssa", "vtt",
            "epub", "mobi" ->
                com.rexmee.app.R.drawable.lucide_file_text
            else -> com.rexmee.app.R.drawable.lucide_file
        }
    }
}
