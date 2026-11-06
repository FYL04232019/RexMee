package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.HorizontalScrollView
import android.widget.TextView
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
    private val colors: RexMeeColors,
    private val onBusyChanged: (Boolean) -> Unit = {},
    private val rootTitle: String = "夸克网盘",
    private val onFolderChanged: (String, Boolean) -> Unit = { _, _ -> }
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
    private var searchExpanded = false

    // The screen keeps its neutral canvas; each section owns one 16dp white card.
    val view = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(8), 0, dp(20))
    }
    private val breadcrumbCard = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedFill(activity, colors.surface, 16f)
        setPadding(dp(16), dp(8), dp(16), dp(8))
        visibility = View.GONE
    }
    private val searchCard = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedFill(activity, colors.surface, 16f)
        setPadding(dp(12), dp(12), dp(12), dp(12))
    }
    private val filesCard = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedFill(activity, colors.surface, 16f)
        setPadding(dp(16), dp(12), dp(16), dp(16))
        minimumHeight = dp(84)
    }
    private val searchRow = ui.row().apply {
        gravity = Gravity.CENTER_VERTICAL
    }
    private val searchField = ui.input("搜索已加载文件").apply {
        contentDescription = "搜索当前文件夹中已加载的文件"
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderEntries()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }
    private val breadcrumbItems = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val breadcrumb = HorizontalScrollView(activity).apply {
        isHorizontalScrollBarEnabled = false
        visibility = View.GONE
        // White path card is the sole path background; no nested grey-blue pill.
        setPadding(0, 0, 0, 0)
        addView(breadcrumbItems)
    }
    private val status = ui.caption("").apply { visibility = View.GONE }
    private val items = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val moreButton: Button = ui.action("加载更多") { loadNext() }

    private fun dp(value: Int) =
        (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    init {
        searchRow.addView(searchField, LinearLayout.LayoutParams(0, dp(48), 1f))
        searchRow.addView(ui.iconAction(
            com.rexmee.app.R.drawable.ms_search, "搜索已加载文件") {
            if (searchField.text.isNullOrBlank()) {
                focusSearch()
            } else {
                renderEntries()
                hideKeyboard()
            }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        breadcrumbCard.addView(breadcrumb, LinearLayout.LayoutParams(-1, dp(44)))
        searchCard.addView(searchRow, LinearLayout.LayoutParams(-1, dp(48)))
        filesCard.addView(status.apply { setPadding(0, dp(4), 0, dp(8)) })
        filesCard.addView(items)
        filesCard.addView(moreButton, LinearLayout.LayoutParams(-1, dp(44)).apply {
            topMargin = dp(8)
        })
        // Root: search + files; child: path + files (search expands only on demand).
        view.addView(breadcrumbCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })
        view.addView(searchCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })
        view.addView(filesCard, LinearLayout.LayoutParams(-1, -2))
        updateFolderChrome()
        updateControls()
    }

    private fun hideKeyboard() {
        val keyboard = activity.getSystemService(Activity.INPUT_METHOD_SERVICE)
            as? InputMethodManager
        keyboard?.hideSoftInputFromWindow(searchField.windowToken, 0)
        searchField.clearFocus()
    }

    private fun focusSearch() {
        searchField.requestFocus()
        searchField.post {
            if (!disposed) {
                val keyboard = activity.getSystemService(Activity.INPUT_METHOD_SERVICE)
                    as? InputMethodManager
                keyboard?.showSoftInput(searchField, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    /** Root has an always-visible search field; folders reveal it from the header icon. */
    fun toggleSearch() {
        if (disposed) return
        if (stack.size == 1) {
            focusSearch()
            return
        }
        searchExpanded = !searchExpanded
        if (!searchExpanded) {
            searchField.setText("")
            hideKeyboard()
        }
        updateFolderChrome()
        if (searchExpanded) focusSearch()
    }

    private fun navigateTo(index: Int) {
        if (disposed || index !in 0 until stack.lastIndex) return
        while (stack.lastIndex > index) stack.removeAt(stack.lastIndex)
        resetSearchForFolderChange()
        updateFolderChrome()
        reload()
    }

    private fun resetSearchForFolderChange() {
        hideKeyboard()
        searchField.setText("")
        searchExpanded = false
    }

    private fun updateFolderChrome() {
        val root = stack.size == 1
        searchCard.visibility = if (root || searchExpanded) View.VISIBLE else View.GONE
        breadcrumbCard.visibility = if (root) View.GONE else View.VISIBLE
        breadcrumb.visibility = breadcrumbCard.visibility
        breadcrumbItems.removeAllViews()
        if (!root) stack.forEachIndexed { index, folder ->
            if (index > 0) {
                breadcrumbItems.addView(ui.caption(" / ").apply {
                    gravity = Gravity.CENTER_VERTICAL
                })
            }
            val label = if (index == 0) rootTitle else folder.title
            val part = ui.text(label, 13f, index == stack.lastIndex).apply {
                setTextColor(if (index == stack.lastIndex) colors.text else colors.secondaryText)
                gravity = Gravity.CENTER_VERTICAL
                maxLines = 1
                isSingleLine = true
                if (index < stack.lastIndex) {
                    isClickable = true
                    isFocusable = true
                    contentDescription = "返回到" + label
                    setOnClickListener { navigateTo(index) }
                }
            }
            breadcrumbItems.addView(part, LinearLayout.LayoutParams(-2, dp(44)))
        }
        if (!root) breadcrumb.post { breadcrumb.fullScroll(View.FOCUS_RIGHT) }
        onFolderChanged(if (root) rootTitle else stack.last().title, root)
    }

    private fun renderEntries() {
        items.removeAllViews()
        val term = searchField.text.toString().trim()
        entries.filter { term.isEmpty() || it.name.contains(term, ignoreCase = true) }
            .forEach(::addEntry)
    }

    fun dispose() {
        generation++
        disposed = true
        loading = false
        onBusyChanged(false)
    }

    fun back(): Boolean {
        if (disposed || stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        resetSearchForFolderChange()
        updateFolderChrome()
        reload()
        return true
    }

    fun loadRoot() {
        if (disposed) return
        stack.clear()
        stack.add(Folder("0", "根目录"))
        resetSearchForFolderChange()
        updateFolderChrome()
        reload()
    }

    private fun enter(entry: QuarkDriveEntry) {
        if (disposed || !entry.isDirectory || !QuarkDriveBrowser.validFolderId(entry.fid)) return
        stack.add(Folder(entry.fid, entry.name))
        resetSearchForFolderChange()
        updateFolderChrome()
        reload()
    }

    fun refreshCurrentFolder(): Boolean {
        if (disposed || loading) return false
        reload() // Keep current folder stack/FID; existing GET-only cloud reader.
        return true
    }

    private fun updateControls() {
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
        status.text = ""
        status.visibility = View.GONE
        updateControls()
        loadNext()
    }

    private fun loadNext() {
        if (disposed || loading || nextPage !in 1..1000) return
        if (nextPage > 1 && !hasMore) return
        if (!enabled()) {
            status.text = "网盘插件已停用"
            status.visibility = View.VISIBLE
            onBusyChanged(false)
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
        onBusyChanged(true)
        status.text = ""
        status.visibility = View.GONE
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
                        if (known.add(entry.fid)) entries.add(entry)
                    }
                    renderEntries()
                    total = result.total ?: total
                    nextPage = page + 1
                    hasMore = result.hasMore
                    // No success or empty-folder explanatory copy.
                    status.visibility = View.GONE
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
                    status.visibility = View.VISIBLE
                }
                updateControls()
                onBusyChanged(false)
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
        val icon: View = ImageView(activity).apply {
            // Official Google Material Symbols Outlined for folders and every file type.
            setImageResource(if (entry.isDirectory)
                com.rexmee.app.R.drawable.ms_folder else QuarkFileTypeIcons.resourceFor(entry.name))
            setColorFilter(if (entry.isDirectory) colors.accent else colors.secondaryText)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = if (entry.isDirectory) "文件夹" else "文件类型"
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)).apply {
            rightMargin = dp(12)
        })
        val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(ui.text(entry.name, 14f, entry.isDirectory).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        val detail = if (entry.isDirectory) {
            date(entry.updatedAtMillis).orEmpty()
        } else {
            fileSize(entry.sizeBytes) +
                (date(entry.updatedAtMillis)?.let { " · " + it } ?: "")
        }
        if (detail.isNotBlank()) texts.addView(ui.caption(detail))
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        if (entry.isDirectory) {
            row.addView(materialSymbolView(activity,
                com.rexmee.app.R.drawable.ms_chevron_right, colors.secondaryText),
                LinearLayout.LayoutParams(dp(20), dp(32)))
            row.setOnClickListener { enter(entry) }
        } else {
            row.setOnClickListener {
                RexMeeAlertBuilder(activity).setTitle(entry.name)
                    .setMessage("文件大小：" + fileSize(entry.sizeBytes) +
                        (date(entry.updatedAtMillis)?.let { "\n更新时间：" + it } ?: "") +
                        "\n本版仅支持原生文件浏览，不执行下载或转存。")
                    .setPositiveButton("确定", null).show()
            }
        }
        items.addView(row, LinearLayout.LayoutParams(-1, -2))
    }
}


/** Official Google Material Symbols Outlined by file extension (case-insensitive). */
internal object QuarkFileTypeIcons {
    fun resourceFor(filename: String): Int {
        val extension = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (extension) {
            "mkv", "mp4", "avi", "mov", "wmv", "flv", "webm", "m4v", "m2ts", "mts", "mpg", "mpeg", "3gp" ->
                com.rexmee.app.R.drawable.ms_video_file
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg", "tif", "tiff" ->
                com.rexmee.app.R.drawable.ms_image
            "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "zst", "tgz", "iso" ->
                com.rexmee.app.R.drawable.ms_folder_zip
            "apk", "aab", "apks", "xapk" ->
                com.rexmee.app.R.drawable.ms_apk_document
            "exe", "msi", "msix", "appimage", "dmg" ->
                com.rexmee.app.R.drawable.ms_terminal
            "mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "wma", "ape" ->
                com.rexmee.app.R.drawable.ms_graphic_eq
            "csv", "xls", "xlsx", "ods" ->
                com.rexmee.app.R.drawable.ms_table_chart
            "json", "xml", "yaml", "yml", "js", "ts", "py", "sh", "bat", "cmd", "kt",
            "java", "html", "css", "php", "go", "rs", "strm" ->
                com.rexmee.app.R.drawable.ms_code
            "txt", "md", "pdf", "doc", "docx", "odt", "rtf", "srt", "ass", "ssa", "vtt",
            "epub", "mobi" ->
                com.rexmee.app.R.drawable.ms_description
            else -> com.rexmee.app.R.drawable.ms_draft
        }
    }
}
