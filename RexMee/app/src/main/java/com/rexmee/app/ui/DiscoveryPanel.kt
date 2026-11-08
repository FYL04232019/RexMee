package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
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
    private val searchResource: (String) -> Unit,
    private val onBusyChanged: (Boolean) -> Unit = {},
    private val viewport: ScrollView
) {
    private val ui = SearchWidgets(activity, colors)
    private val images = Executors.newFixedThreadPool(4)
    private var disposed = false
    private var ticket = 0
    private var loading = false
    private var autoLoadPaused = false
    private var scrollListenerAttached = false
    private val scrollListener = ViewTreeObserver.OnScrollChangedListener { maybeLoadNextPage() }
    private var page = 1
    private var maxPage = 1
    private var category = DiscoveryCategory.TRENDING
    private lateinit var status: TextView
    private lateinit var results: LinearLayout
    private lateinit var more: View
    private fun dp(n: Int) = (n * activity.resources.displayMetrics.density + .5f).toInt()
    private fun valid(id: Int) = !disposed && id == ticket &&
        !activity.isFinishing && !activity.isDestroyed
    fun dispose() {
        disposed = true
        ticket++
        if (scrollListenerAttached) {
            val observer = viewport.viewTreeObserver
            if (observer.isAlive) observer.removeOnScrollChangedListener(scrollListener)
            scrollListenerAttached = false
        }
        images.shutdownNow()
        onBusyChanged(false)
    }

    /**
     * Trigger only when the real shared page scroll approaches its end.
     * An empty viewport may fill itself, but normal pagination waits for
     * scrolling; failures pause auto-retries until a deliberate user retry.
     */
    private fun maybeLoadNextPage() {
        if (disposed || loading || autoLoadPaused || page < 2 ||
            page > maxPage || page > 20) return
        val body = viewport.getChildAt(0) ?: return
        if (viewport.height <= 0 || body.height <= 0) return
        val remaining = body.height - viewport.scrollY - viewport.height
        val reachedEnd = remaining <= dp(320)
        val userScrolled = viewport.scrollY > 0
        val listTooShort = body.height <= viewport.height
        if (reachedEnd && (userScrolled || listTooShort)) fetch()
    }

    fun attach(parent: LinearLayout) {
        val panel = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        parent.addView(panel)
        // Discover title and search action are owned by the shared top toolbar.
        val strip = android.widget.HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false }
        val categories = ui.row()
        DiscoveryCategory.entries.forEach { c ->
            val chip = ui.chip(c.label, c == category).apply {
                styleCategoryChip(this, c, c == category)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (category != c) {
                        category = c
                        page = 1; maxPage = 1
                        ticket++; loading = false; autoLoadPaused = false
                        viewport.scrollTo(0, 0)
                        results.removeAllViews()
                        for (i in 0 until categories.childCount) {
                            val v = categories.getChildAt(i) as TextView
                            val active = DiscoveryCategory.entries[i] == category
                            styleCategoryChip(v, DiscoveryCategory.entries[i], active)
                        }
                        fetch()
                    }
                }
            }
            categories.addView(chip, LinearLayout.LayoutParams(-2, dp(36)).apply { rightMargin = dp(8) })
        }
        strip.addView(categories)
        panel.addView(strip, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })
        status = ui.caption("").apply { visibility = View.GONE }
        panel.addView(status, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(10); bottomMargin = dp(8)
        })
        results = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(results)
        // Success uses infinite scroll; only an error exposes manual retry.
        more = ui.action("重试加载") {
            autoLoadPaused = false
            fetch()
        }
        more.visibility = View.GONE
        panel.addView(more, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        viewport.viewTreeObserver.addOnScrollChangedListener(scrollListener)
        scrollListenerAttached = true
        if (store.configured()) fetch() else setup()
    }

    private fun setup() {
        // No configuration controls in Discover: all TMDB management is under drawer Settings.
        status.text = ""
        status.visibility = View.GONE
        onBusyChanged(false)
        results.removeAllViews()
        more.visibility = View.GONE
    }

    private fun fetch() {
        if (disposed || loading || !store.configured() || page > maxPage || page > 20) return
        val token = try { store.token() } catch (_: Exception) { setup(); return }
        val p = page; val c = category; val id = ++ticket
        loading = true
        onBusyChanged(true)
        status.text = ""
        status.visibility = View.GONE
        more.visibility = View.GONE
        Thread {
            try {
                val response = DiscoveryCatalog.load(c, p, token)
                activity.runOnUiThread {
                    if (!valid(id)) return@runOnUiThread
                    loading = false
                    maxPage = response.totalPages; page = p + 1
                    append(response.titles, id)
                    status.text = ""
                    status.visibility = View.GONE
                    // Do not loop indefinitely if a provider sends an empty page.
                    autoLoadPaused = response.titles.isEmpty() && page <= maxPage
                    more.visibility = if (autoLoadPaused) View.VISIBLE else View.GONE
                    onBusyChanged(false)
                    viewport.post { if (valid(id)) maybeLoadNextPage() }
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
                    status.visibility = View.VISIBLE
                    autoLoadPaused = true
                    more.visibility = View.VISIBLE
                    onBusyChanged(false)
                }
            }
        }.start()
    }


    private val movieDotColor = Color.rgb(28, 116, 223)
    private val seriesDotColor = Color.rgb(142, 76, 204)

    /** Four quiet category tints; blue = movie and purple = series across chips and posters. */
    private fun styleCategoryChip(chip: TextView, category: DiscoveryCategory, selected: Boolean) {
        val dark = Color.luminance(colors.background) < 0.3
        val palette = when (category) {
            DiscoveryCategory.TRENDING -> intArrayOf(
                Color.rgb(255, 241, 224), Color.rgb(255, 225, 190), Color.rgb(163, 91, 30),
                Color.rgb(69, 48, 31), Color.rgb(108, 69, 37), Color.rgb(255, 191, 125))
            DiscoveryCategory.MOVIES -> intArrayOf(
                Color.rgb(234, 244, 255), Color.rgb(214, 232, 255), Color.rgb(25, 103, 193),
                Color.rgb(32, 53, 77), Color.rgb(37, 77, 123), Color.rgb(152, 203, 255))
            DiscoveryCategory.SERIES -> intArrayOf(
                Color.rgb(246, 236, 255), Color.rgb(231, 212, 255), Color.rgb(112, 57, 169),
                Color.rgb(54, 41, 72), Color.rgb(81, 53, 116), Color.rgb(222, 187, 255))
            DiscoveryCategory.TOP_RATED -> intArrayOf(
                Color.rgb(255, 247, 225), Color.rgb(255, 232, 173), Color.rgb(142, 104, 24),
                Color.rgb(65, 55, 35), Color.rgb(105, 83, 39), Color.rgb(255, 220, 139))
        }
        val base = if (dark) 3 else 0
        chip.background = roundedFill(activity, palette[base + if (selected) 1 else 0], 8f)
        chip.setTextColor(palette[base + 2])
        chip.contentDescription = category.label + if (selected) "，已选中" else ""
        val dotColor = when (category) {
            DiscoveryCategory.MOVIES, DiscoveryCategory.TOP_RATED -> movieDotColor
            DiscoveryCategory.SERIES -> seriesDotColor
            DiscoveryCategory.TRENDING -> null
        }
        val indicator = dotColor?.let { color ->
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                setBounds(0, 0, dp(7), dp(7))
            }
        }
        chip.setCompoundDrawablesRelative(indicator, null, null, null)
        chip.compoundDrawablePadding = if (indicator == null) 0 else dp(5)
    }

    /** Rating and year share the original compact overlay style. */
    private fun overlayBadge(label: String, fill: Int, goldOutline: Boolean = false): TextView =
        ui.text(label, 9f, true).apply {
            includeFontPadding = false
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundedFill(activity, fill, 4f).apply {
                if (goldOutline) setStroke(dp(1), Color.rgb(194, 148, 36))
            }
            setPadding(dp(3), 0, dp(3), 0)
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
                        background = roundedFill(activity, colors.subtle, 6f)
                        outlineProvider = ViewOutlineProvider.BACKGROUND
                        clipToOutline = true
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    }
                    val poster = ImageView(activity).apply {
                        setImageResource(com.rexmee.app.R.drawable.ms_image)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                    }
                    posterFrame.addView(poster, FrameLayout.LayoutParams(-1, -1))

                    // One colored point replaces the large film/series label.
                    val isSeries = movie.mediaType == "tv"
                    val mediaDot = View(activity).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(if (isSeries) seriesDotColor else movieDotColor)
                            setStroke(dp(1), Color.WHITE)
                        }
                    }
                    posterFrame.addView(mediaDot,
                        FrameLayout.LayoutParams(dp(9), dp(9), Gravity.TOP or Gravity.START).apply {
                            leftMargin = dp(6)
                            topMargin = dp(6)
                        })

                    // The rating is numeric only; no star or TMDB text on the poster.
                    movie.rating?.let { score ->
                        val ratingBadge = overlayBadge(
                            String.format(Locale.US, "%.1f", score),
                            Color.argb(215, 18, 21, 28),
                            goldOutline = true
                        )
                        posterFrame.addView(ratingBadge,
                            FrameLayout.LayoutParams(-2, dp(16), Gravity.TOP or Gravity.END).apply {
                                rightMargin = dp(5)
                                topMargin = dp(5)
                            })
                    }

                    // A clipped bottom gradient keeps white overlay text legible.
                    posterFrame.addView(View(activity).apply {
                        background = GradientDrawable(
                            GradientDrawable.Orientation.BOTTOM_TOP,
                            intArrayOf(
                                Color.argb(224, 0, 0, 0),
                                Color.argb(130, 0, 0, 0),
                                Color.TRANSPARENT
                            )
                        )
                    }, FrameLayout.LayoutParams(-1, dp(48), Gravity.BOTTOM))

                    // Single-line, END-ellipsized title has flexible width.
                    // A separate wrap-content year occupies the right-hand side;
                    // both live in one horizontal row and can never overlap.
                    val footer = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(6), 0, dp(5), dp(5))
                    }
                    val posterTitle = ui.text(movie.title, 11f, true).apply {
                        setTextColor(Color.WHITE)
                        includeFontPadding = false
                        maxLines = 1
                        isSingleLine = true
                        ellipsize = TextUtils.TruncateAt.END
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    footer.addView(posterTitle,
                        LinearLayout.LayoutParams(0, dp(18), 1f))
                    if (movie.year.isNotBlank()) {
                        val yearBadge = overlayBadge(movie.year, Color.argb(171, 0, 0, 0))
                        footer.addView(yearBadge,
                            LinearLayout.LayoutParams(-2, dp(16)).apply {
                                leftMargin = dp(4)
                            })
                    }
                    posterFrame.addView(footer,
                        FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

                    col.addView(posterFrame,
                        LinearLayout.LayoutParams(-1, (width * 1.5f).toInt()))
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
        RexMeeAlertBuilder(activity).setTitle(movie.title).setMessage(text)
            .setNegativeButton("关闭", null)
            .setPositiveButton("搜索") { _, _ -> searchResource(movie.title) }.show()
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
