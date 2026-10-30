package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.rexmee.app.core.*
import com.rexmee.app.storage.DiscoverySettingsStore
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/** Three-column native TMDB poster wall. Source search is a separate explicit action. */
internal class DiscoveryPanel(private val activity: Activity,
    private val colors: RexMeeColors, private val store: DiscoverySettingsStore,
    private val searchResource: (String) -> Unit
) {
    private val ui = SearchWidgets(activity, colors)
    private val images = Executors.newFixedThreadPool(4)
    private var disposed = false
    private var ticket = 0
    private var loading = false
    private var page = 1
    private var maxPage = 1
    private var category = DiscoveryCategory.TRENDING
    private lateinit var status: TextView
    private lateinit var results: LinearLayout
    private lateinit var more: View
    private fun dp(n: Int) = (n * activity.resources.displayMetrics.density + .5f).toInt()
    private fun valid(id: Int) = !disposed && id == ticket &&
        !activity.isFinishing && !activity.isDestroyed
    fun dispose() { disposed = true; ticket++; images.shutdownNow() }

    fun attach(parent: LinearLayout) {
        val panel = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        parent.addView(panel)
        val head = ui.row()
        head.addView(ui.heading("发现"), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(ui.action("搜索资源") { searchResource("") },
            LinearLayout.LayoutParams(dp(100), dp(44)))
        panel.addView(head)
        panel.addView(ui.caption("影视发现 · 点击海报可搜索对应资源站资源").apply {
            setPadding(0, 0, 0, dp(9))
        })
        val strip = android.widget.HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false }
        val categories = ui.row()
        DiscoveryCategory.entries.forEach { c ->
            val chip = ui.chip(c.label, c == category).apply {
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (category != c) {
                        category = c
                        page = 1; maxPage = 1
                        ticket++; loading = false
                        results.removeAllViews()
                        for (i in 0 until categories.childCount) {
                            val v = categories.getChildAt(i) as TextView
                            val active = DiscoveryCategory.entries[i] == category
                            v.background = roundedFill(activity, if (active) colors.selected else colors.subtle, 8f)
                            v.setTextColor(if (active) colors.accent else colors.secondaryText)
                        }
                        fetch()
                    }
                }
            }
            categories.addView(chip, LinearLayout.LayoutParams(-2, dp(36)).apply { rightMargin = dp(8) })
        }
        strip.addView(categories)
        panel.addView(strip)
        status = ui.caption("").apply { visibility = View.GONE }
        panel.addView(status, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(10); bottomMargin = dp(8)
        })
        results = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(results)
        more = ui.action("加载更多") { fetch() }
        panel.addView(more, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        if (store.configured()) fetch() else setup()
    }

    private fun setup() {
        // No configuration controls in Discover: all TMDB management is under drawer Settings.
        status.text = "暂无影视内容，可使用「搜索资源」继续查找资源。"
        status.visibility = View.VISIBLE
        results.removeAllViews()
        more.visibility = View.GONE
    }

    private fun fetch() {
        if (disposed || loading || !store.configured() || page > maxPage || page > 20) return
        val token = try { store.token() } catch (_: Exception) { setup(); return }
        val p = page; val c = category; val id = ++ticket
        loading = true
        status.text = "正在加载 ${c.label}…"
        status.visibility = View.VISIBLE
        more.visibility = View.GONE
        Thread {
            try {
                val response = DiscoveryCatalog.load(c, p, token)
                activity.runOnUiThread {
                    if (!valid(id)) return@runOnUiThread
                    loading = false
                    maxPage = response.totalPages; page = p + 1
                    append(response.titles, id)
                    val empty = response.titles.isEmpty() && p == 1
                    status.text = if (empty) "当前没有可展示的影视" else ""
                    status.visibility = if (empty) View.VISIBLE else View.GONE
                    more.visibility = if (page <= maxPage) View.VISIBLE else View.GONE
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (!valid(id)) return@runOnUiThread
                    loading = false
                    status.text = when ((e as? DiscoveryException)?.type) {
                        DiscoveryFailure.AUTH -> "TMDB 令牌无效或未授权"
                        DiscoveryFailure.RATE_LIMIT -> "TMDB 请求过于频繁，请稍后再试"
                        DiscoveryFailure.UNEXPECTED -> "TMDB 数据格式不支持"
                        else -> "影视数据加载失败，请检查网络后重试"
                    }
                    more.visibility = View.VISIBLE
                }
            }
        }.start()
    }

    /** Rounded native poster card. Source metadata is unchanged; only presentation moves into overlays. */
    private fun append(items: List<DiscoveryTitle>, id: Int) {
        val width = ((activity.resources.displayMetrics.widthPixels - dp(64)) / 3)
            .coerceAtLeast(dp(70))
        items.chunked(3).forEach { titles ->
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (i in 0..2) {
                val col = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(2), dp(4), dp(2), dp(10))
                }
                if (i < titles.size) {
                    val movie = titles[i]
                    val posterFrame = FrameLayout(activity).apply {
                        background = roundedFill(activity, colors.subtle, 12f)
                        outlineProvider = ViewOutlineProvider.BACKGROUND
                        clipToOutline = true
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    }
                    val poster = ImageView(activity).apply {
                        setImageResource(com.rexmee.app.R.drawable.ms_image)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                    }
                    posterFrame.addView(poster, FrameLayout.LayoutParams(-1, -1))

                    // Keep actual TMDB media type; the label is not inferred from the title.
                    val isSeries = movie.mediaType == "tv"
                    val typeBadge = ui.text(if (isSeries) "剧集" else "电影", 10f, true).apply {
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        background = roundedFill(activity,
                            if (isSeries) Color.rgb(129, 56, 169) else Color.rgb(20, 111, 208), 7f)
                        setPadding(dp(6), 0, dp(6), 0)
                    }
                    posterFrame.addView(typeBadge,
                        FrameLayout.LayoutParams(-2, dp(23), Gravity.TOP or Gravity.START).apply {
                            leftMargin = dp(6)
                            topMargin = dp(6)
                        })

                    // Numeric rating only. The native Android star is not a custom-drawn icon.
                    movie.rating?.let { score ->
                        val ratingBadge = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(dp(5), 0, dp(6), 0)
                            background = roundedFill(activity, Color.argb(215, 18, 21, 28), 7f).apply {
                                setStroke(dp(1), Color.rgb(194, 148, 36))
                            }
                        }
                        val star = ImageView(activity).apply {
                            setImageResource(android.R.drawable.btn_star_big_on)
                            setColorFilter(Color.rgb(255, 204, 50))
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        }
                        ratingBadge.addView(star, LinearLayout.LayoutParams(dp(13), dp(13)).apply {
                            rightMargin = dp(3)
                        })
                        ratingBadge.addView(
                            ui.text(String.format(Locale.US, "%.1f", score), 10f, true).apply {
                                setTextColor(Color.WHITE)
                                gravity = Gravity.CENTER_VERTICAL
                            }
                        )
                        posterFrame.addView(ratingBadge,
                            FrameLayout.LayoutParams(-2, dp(23), Gravity.TOP or Gravity.END).apply {
                                rightMargin = dp(6)
                                topMargin = dp(6)
                            })
                    }

                    if (movie.year.isNotBlank()) {
                        val yearBadge = ui.text(movie.year, 10f, true).apply {
                            setTextColor(Color.WHITE)
                            gravity = Gravity.CENTER
                            background = roundedFill(activity, Color.argb(171, 0, 0, 0), 6f)
                            setPadding(dp(5), dp(2), dp(5), dp(2))
                        }
                        posterFrame.addView(yearBadge,
                            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
                                rightMargin = dp(6)
                                bottomMargin = dp(6)
                            })
                    }

                    col.addView(posterFrame,
                        LinearLayout.LayoutParams(-1, (width * 1.5f).toInt()))
                    col.addView(ui.text(movie.title, 13f, true).apply {
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, dp(6), 0, 0)
                    })
                    col.contentDescription = buildString {
                        append(movie.title)
                        append(if (isSeries) "，剧集" else "，电影")
                        if (movie.year.isNotBlank()) append("，").append(movie.year)
                        movie.rating?.let { append("，评分 ").append(String.format(Locale.US, "%.1f", it)) }
                    }
                    col.isClickable = true
                    col.isFocusable = true
                    col.setOnClickListener { detail(movie) }
                    loadPoster(movie.posterPath, poster, id)
                }
                row.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (i > 0) leftMargin = dp(8)
                })
            }
            results.addView(row)
        }
    }

    private fun detail(movie: DiscoveryTitle) {
        val text = buildString {
            append(if (movie.mediaType == "tv") "剧集" else "电影")
            if (movie.year.isNotBlank()) append(" · ").append(movie.year)
            movie.rating?.let { append(" · TMDB ").append(String.format(Locale.US, "%.1f", it)) }
            if (movie.originalTitle.isNotBlank() && movie.originalTitle != movie.title)
                append("\n原名：").append(movie.originalTitle)
            if (movie.overview.isNotBlank()) append("\n\n").append(movie.overview)
        }
        AlertDialog.Builder(activity).setTitle(movie.title).setMessage(text)
            .setNegativeButton("关闭", null)
            .setPositiveButton("搜索资源") { _, _ -> searchResource(movie.title) }.show()
    }

    private fun loadPoster(path: String?, target: ImageView, id: Int) {
        val url = DiscoveryCatalog.posterUrl(path) ?: return
        images.execute {
            var conn: HttpsURLConnection? = null
            try {
                conn = (url.openConnection() as HttpsURLConnection).apply {
                    requestMethod = "GET"; instanceFollowRedirects = false
                    connectTimeout = 9000; readTimeout = 9000; useCaches = false
                }
                if (conn.responseCode != 200) return@execute
                val bitmap = conn.inputStream.use { input ->
                    val buffer = ByteArray(4096)
                    val out = ByteArrayOutputStream()
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (out.size() + n > 2 * 1024 * 1024) return@execute
                        out.write(buffer, 0, n)
                    }
                    val data = out.toByteArray()
                    BitmapFactory.decodeByteArray(data, 0, data.size)
                }
                if (bitmap != null) activity.runOnUiThread {
                    if (valid(id)) target.setImageBitmap(bitmap)
                }
            } catch (_: Exception) {} finally { conn?.disconnect() }
        }
    }
}
