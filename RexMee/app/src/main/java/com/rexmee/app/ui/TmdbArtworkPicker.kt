package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.rexmee.app.core.TmdbArtworkChoice
import com.rexmee.app.core.TmdbArtworkGallery
import com.rexmee.app.storage.DefaultMovieTitle
import java.io.ByteArrayOutputStream
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection

/**
 * Review-only TMDB image picker. The display limit does not truncate or
 * disqualify the gallery. A blank selection always uses M6-95 behavior.
 */
internal class TmdbArtworkPicker(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val gallery: TmdbArtworkGallery?,
    initialLocale: String,
    private val originalLanguage: String,
    private var existingPoster: Boolean,
    private var existingBackdrop: Boolean,
    private val missingOnly: Boolean = false,
    private val onSelectionChanged: () -> Unit = {}
) {
    private val executor = Executors.newFixedThreadPool(3)
    private val bitmapCache = ConcurrentHashMap<String, Bitmap>()
    @Volatile private var closed = false
    private var locale = initialLocale
    private var posterPath: String? = null
    private var backdropPath: String? = null
    val view = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    val candidateGallery: TmdbArtworkGallery? get() = gallery
    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()
    fun selectedPosterUrl(): String? =
        gallery?.posters?.firstOrNull { it.filePath == posterPath }?.originalUrl
    fun selectedBackdropUrl(): String? =
        gallery?.backdrops?.firstOrNull { it.filePath == backdropPath }?.originalUrl
    fun hasSelection(): Boolean = selectedPosterUrl() != null || selectedBackdropUrl() != null

    init { render() }

    fun restore(poster: String?, backdrop: String?) {
        posterPath = gallery?.posters?.firstOrNull { it.originalUrl == poster }?.filePath
        backdropPath = gallery?.backdrops?.firstOrNull { it.originalUrl == backdrop }?.filePath
        if (hasSelection()) render()
    }

    fun setLocale(key: String) {
        if (closed) return
        locale = key
        render()
    }

    // Publication may change its reviewed source companions before confirmation.
    fun updateExisting(poster: Boolean, backdrop: Boolean) {
        if (closed || (poster == existingPoster && backdrop == existingBackdrop)) return
        existingPoster = poster
        existingBackdrop = backdrop
        if (missingOnly && poster) posterPath = null
        if (missingOnly && backdrop) backdropPath = null
        render()
    }

    private var choicesDialog: android.app.Dialog? = null

    /** Separate bottom sheet; existing selection callbacks still refresh the original approval. */
    fun showChoices(onDone: () -> Unit = {}) {
        if (closed || choicesDialog?.isShowing == true || activity.isFinishing || activity.isDestroyed) return
        val dialog = RexMeeDialogs.bottomDialog(activity)
        choicesDialog = dialog
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        val scroll = ScrollView(activity).apply { addView(view) }
        val done = ui.action("完成", ActionRole.PRIMARY) { dialog.dismiss(); onDone() }
        dialog.setOnDismissListener {
            scroll.removeView(view)
            if (choicesDialog === dialog) choicesDialog = null
        }
        RexMeeDialogs.showBottomReview(activity, dialog, ui.heading("选择海报与背景图"),
            scroll, flowActions(ui.rowPalette(), done to ActionRole.PRIMARY))
    }

    fun close() {
        closed = true
        choicesDialog?.dismiss()
        executor.shutdownNow()
        bitmapCache.clear()
    }

    private fun fetchImage(path: String, large: Boolean, backdrop: Boolean,
                           target: ImageView) {
        if (closed) return
        val size = if (large) {
            if (backdrop) "w1280" else "w780"
        } else if (backdrop) "w300" else "w185"
        val key = size + path
        val cached = bitmapCache[key]
        if (cached != null) { target.setImageBitmap(cached); return }
        try {
            executor.execute {
                val url = try { URL("https://image.tmdb.org/t/p/" + size + path) }
                    catch (_: Exception) { return@execute }
                if (url.host != "image.tmdb.org" || url.protocol != "https") return@execute
                var conn: HttpsURLConnection? = null
                try {
                    conn = (url.openConnection() as HttpsURLConnection).apply {
                        requestMethod = "GET"
                        instanceFollowRedirects = false
                        connectTimeout = 10000
                        readTimeout = 12000
                    }
                    if (conn.responseCode != 200) return@execute
                    val out = ByteArrayOutputStream()
                    conn.inputStream.use { stream ->
                        val chunk = ByteArray(8192)
                        while (true) {
                            val n = stream.read(chunk)
                            if (n < 0) break
                            if (out.size() + n > 3 * 1024 * 1024) return@execute
                            out.write(chunk, 0, n)
                        }
                    }
                    val bytes = out.toByteArray()
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = if (large) 2 else 1
                    }
                    val bitmap = BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.size, options) ?: return@execute
                    bitmapCache[key] = bitmap
                    activity.runOnUiThread {
                        if (!closed && !activity.isDestroyed && !activity.isFinishing &&
                            target.tag == key) target.setImageBitmap(bitmap)
                    }
                } catch (_: Exception) {
                    // A failed thumbnail GET is never an eligibility gate.
                } finally { conn?.disconnect() }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) { }
    }

    private fun imageView(item: TmdbArtworkChoice, backdrop: Boolean,
                          large: Boolean): ImageView {
        val iv = RexMeeArtworkView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "TMDB " + (if (backdrop) "背景图" else "海报")
            setImageResource(com.rexmee.app.R.drawable.ms_image)
            tag = (if (large) { if (backdrop) "w1280" else "w780" }
                else if (backdrop) "w300" else "w185") + item.filePath
        }
        fetchImage(item.filePath, large, backdrop, iv)
        return iv
    }

    private fun showLarger(item: TmdbArtworkChoice, backdrop: Boolean,
                           choose: () -> Unit) {
        if (closed) return
        val holder = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        holder.addView(imageView(item, backdrop, true), LinearLayout.LayoutParams(
            -1, if (backdrop) dp(200) else dp(360)))
        holder.addView(ui.caption(
            "语言：" + (item.language ?: "无语言") +
                " · " + item.width + "×" + item.height +
                " · TMDB评分：" + String.format(java.util.Locale.US, "%.1f", item.rating)))
        RexMeeAlertBuilder(activity,
            actions = AlertActions(positive = ActionRole.PRIMARY)).setTitle(if (backdrop) "背景图预览" else "海报预览")
            .setView(holder)
            .setPositiveButton("选择这张") { _, _ -> if (!closed) choose() }.show()
    }

    private fun section(backdrop: Boolean) {
        val items = gallery?.visible(backdrop, locale, originalLanguage).orEmpty()
        val existing = if (backdrop) existingBackdrop else existingPoster
        if (existing && missingOnly) return
        val selected = if (backdrop) backdropPath else posterPath
        val label = if (backdrop) "背景图" else "海报"
        // Presentation only: the header describes the existing selection state,
        // not an execution result or an additional confirmation.
        val action = if (!existing) "补齐" else if (selected == null) "保留" else "替换"
        val heading = ui.businessActionRow("${label}候选", null, action, GroupRole.CHOICE, heading = true)
            .apply { colorKey("tmdb-artwork-heading:$backdrop"); tag = "artwork_heading" }
        val clear = radioChoice(activity, RexMeeDialogs.palette(activity), if (existing) "保留已有" else "使用默认", selected == null).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isClickable = true
            isFocusable = true
            setTextColor(RexMeeDialogs.palette(activity).accent)
        }
        clear.setOnClickListener {
            if (backdrop) backdropPath = null else posterPath = null
            render()
            onSelectionChanged()
        }
        clear.colorKey("tmdb-artwork-default:$backdrop")
        clear.isSelected = selected == null
        val rows = mutableListOf<android.view.View>(heading, clear)
        if (items.isEmpty()) {
            rows.add(ui.groupText("TMDB 暂无可展示的候选", GroupRole.CHOICE, 12f).apply {
                applyCardGeometry()
                colorKey("tmdb-artwork-empty:$backdrop")
                tag = "artwork_empty"
            })
            ui.group(view, rows, GroupRole.CHOICE)
            return
        }
        for (item in items) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                applyCardGeometry()
                isClickable = true
                isFocusable = true
            }
            val iv = imageView(item, backdrop, false)
            iv.setOnClickListener {
                showLarger(item, backdrop) {
                    if (backdrop) backdropPath = item.filePath else posterPath = item.filePath
                    render()
                    onSelectionChanged()
                }
            }
            row.addView(iv, LinearLayout.LayoutParams(
                if (backdrop) dp(116) else dp(72), if (backdrop) dp(72) else dp(104)))
            val desc = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, 0)
            }
            val picked = selected == item.filePath
            row.isSelected = picked
            desc.addView(ui.text(item.language ?: "无语言", 13f, picked))
            desc.addView(ui.caption(item.width.toString() + "×" + item.height +
                " · 评分 " + String.format(java.util.Locale.US, "%.1f", item.rating) +
                " · " + item.votes + " 票"))
            desc.addView(ui.caption("点图片看大图，点此行选择"))
            row.addView(desc, LinearLayout.LayoutParams(0, -2, 1f))
            row.addSelectionIndicator(RexMeeDialogs.palette(activity), picked)
            row.setOnClickListener {
                if (backdrop) backdropPath = item.filePath else posterPath = item.filePath
                render()
                onSelectionChanged()
            }
            row.colorKey("tmdb-artwork:$backdrop:" + item.filePath)
            rows.add(row)
        }
        ui.group(view, rows, GroupRole.CHOICE)
    }

    private fun render() {
        if (closed) return
        view.removeAllViews()
        val language = DefaultMovieTitle.languages[locale] ?: locale
        val languageValue = ui.groupText(language, GroupRole.LIST).apply { gravity = Gravity.END }
        ui.group(view, listOf(ui.field("图片语言", languageValue, GroupRole.LIST, short = true).apply {
            tag = "artwork_language"
            colorKey("tmdb-artwork-language")
        }), GroupRole.LIST)
        section(false)
        section(true)
    }
}
