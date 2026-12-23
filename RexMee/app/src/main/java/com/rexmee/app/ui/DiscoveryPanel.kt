package com.rexmee.app.ui

import com.rexmee.app.core.MetadataCapabilityHost

import android.app.Activity
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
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
    private val viewport: ScrollView,
    private val onCategoryChanged: (DiscoveryCategory, Boolean, (Int) -> Unit) -> Unit =
        { category, _, apply -> apply(DiscoveryPalette.accent(category, colors.darkTheme)) }
) {
    private val ui = SearchWidgets(activity, colors)
    private val images = Executors.newFixedThreadPool(4)
    private var disposed = false
    private var ticket = 0
    private var loading = false
    private var autoLoadPaused = false
    // IDs can overlap between TMDB pages as the popularity order shifts.
    private val seenTitles = HashSet<String>()
    private var openRow: LinearLayout? = null
    private var openRowCount = 0
    // Earlier page posters must stay eligible while the next page is fetched.
    private var posterGeneration = 0
    private var scrollListenerAttached = false
    private val scrollListener = ViewTreeObserver.OnScrollChangedListener { maybeLoadNextPage() }
    private var page = 1
    private var maxPage = 1
    private var category = DiscoveryCategory.TRENDING
    private var titleQuery: String? = null
    private lateinit var searchHeader: LinearLayout
    private lateinit var searchTitle: TextView
    private lateinit var status: TextView
    private lateinit var results: LinearLayout
    private lateinit var more: View
    private lateinit var paginationLoading: View
    private fun dp(n: Int) = (n * activity.resources.displayMetrics.density + .5f).toInt()
    private fun valid(id: Int) = !disposed && id == ticket &&
        !activity.isFinishing && !activity.isDestroyed
    fun dispose() {
        disposed = true
        details.close()
        detailWorkers.shutdownNow()
        ticket++
        posterGeneration++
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
        val strip = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            clipChildren = false
            clipToPadding = false
        }
        val categories = ui.row().apply {
            clipChildren = false
            clipToPadding = false
            setPadding(0, dp(2), dp(2), dp(1))
        }
        val categoriesById = DiscoveryCategory.entries.map {
            GroupColorPool.Key(0,GroupColorPool.hash("category:" + it.name))
        }
        val slots = GroupColorPool.assign(categoriesById)
        val chips = DiscoveryCategory.entries.map { item ->
            val base = colors.groupFill(slots[item.ordinal])
            val chip = ui.text(item.label, 12f).apply {
                includeFontPadding = false
                gravity = Gravity.CENTER
                isSingleLine = true
                minWidth = dp(74)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setTextColor(colors.groupInk(base))
                background = badgeSurface(base, 7, 15)
                isClickable = true
                isFocusable = true
            }
            val indicator = View(activity).apply {
                background = roundedFill(activity, colors.text, 2f)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val tab = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                clipChildren = false
                clipToPadding = false
                addView(chip, LinearLayout.LayoutParams(-2, -2))
                addView(indicator, LinearLayout.LayoutParams(dp(18), dp(2)).apply {
                    topMargin = dp(3)
                })
            }
            categories.addView(tab, LinearLayout.LayoutParams(-2, -2).apply {
                if (item != DiscoveryCategory.entries.last()) marginEnd = dp(8)
            })
            chip to indicator
        }
        fun updateSelectedCategory(animate: Boolean = false) {
            chips.forEachIndexed { index, (chip, indicator) ->
                val selected = DiscoveryCategory.entries[index] == category
                chip.isSelected = selected
                chip.setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
                // Keep the weight change visible when CJK glyphs come from a regular fallback font.
                chip.paint.isFakeBoldText = selected
                chip.invalidate()
                indicator.visibility = if (selected) View.VISIBLE else View.INVISIBLE
                if (!selected) {
                    val base = colors.groupFill(slots[index])
                    chip.background = badgeSurface(base, 7, 15)
                    chip.setTextColor(colors.groupInk(base))
                }
            }
            val selectedCategory = category
            onCategoryChanged(selectedCategory, animate) { accent ->
                if (!disposed && category == selectedCategory) {
                    val (chip, indicator) = chips[selectedCategory.ordinal]
                    chip.background = badgeSurface(accent, 7, 15)
                    chip.setTextColor(colors.groupInk(accent))
                    // Small bar uses the same colour identity, not an unrelated
                    // generic accent. The original size and shape stay intact.
                    indicator.background = roundedFill(activity, accent, 2f)
                }
            }
        }
        chips.forEachIndexed { index, (chip, _) ->
            chip.setOnClickListener {
                val item = DiscoveryCategory.entries[index]
                if (category != item || titleQuery != null) {
                    category = item
                    val wasSearching = titleQuery != null
                    titleQuery = null
                    updateSelectedCategory(animate = true)
                    resetResults()
                    if (wasSearching && !store.configured()) setup() else fetch()
                }
            }
        }
        updateSelectedCategory()
        strip.addView(categories)
        panel.addView(strip, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })
        searchTitle = ui.text("", 16f, true)
        searchHeader = ui.row().apply {
            visibility = View.GONE
            addView(searchTitle, LinearLayout.LayoutParams(0, -2, 1f))
            addView(flatActionButton(activity, "返回榜单", colors, false) {
                clearTitleSearch()
            })
        }
        panel.addView(searchHeader)
        status = ui.caption("").apply { visibility = View.GONE }
        panel.addView(status, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(10); bottomMargin = dp(8)
        })
        results = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(results)
        paginationLoading = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            isClickable = false
            isFocusable = false
            setPadding(0, dp(12), 0, dp(12))
            addView(inlineLoadingSpinner(activity, colors),
                LinearLayout.LayoutParams(dp(24), dp(24)))
        }
        panel.addView(paginationLoading, LinearLayout.LayoutParams(-1, -2))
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

    private fun resetResults() {
        page = 1
        maxPage = 1
        ticket++
        posterGeneration++
        loading = false
        autoLoadPaused = false
        seenTitles.clear()
        openRow = null
        openRowCount = 0
        paginationLoading.visibility = View.GONE
        more.visibility = View.GONE
        status.visibility = View.GONE
        onBusyChanged(false)
        searchHeader.visibility = if (titleQuery == null) View.GONE else View.VISIBLE
        searchTitle.text = titleQuery.orEmpty()
        viewport.scrollTo(0, 0)
        results.removeAllViews()
    }

    fun searchTitles(keyword: String) {
        val query = keyword.trim()
        if (disposed || query.isEmpty()) return
        titleQuery = query
        resetResults()
        fetch()
    }

    fun clearTitleSearch(): Boolean {
        if (titleQuery == null) return false
        titleQuery = null
        resetResults()
        if (store.configured()) fetch() else setup()
        return true
    }

    private fun setup() {
        // No configuration controls in Discover: all TMDB management is under drawer Settings.
        status.text = ""
        status.visibility = View.GONE
        onBusyChanged(false)
        results.removeAllViews()
        paginationLoading.visibility = View.GONE
        more.visibility = View.GONE
    }

    private fun fetch() {
        if (disposed || loading || page > maxPage || page > 20) return
        val query = titleQuery
        if (query != null && query.length > 180) {
            status.text = "搜索关键词不能超过 180 个字符"
            status.visibility = View.VISIBLE
            return
        }
        if (!store.configured()) {
            if (query != null) {
                status.text = "请先在设置中配置 TMDB 读取令牌"
                status.visibility = View.VISIBLE
            }
            return
        }
        val token = try { store.token() } catch (_: Exception) {
            if (query == null) setup()
            else {
                status.text = "无法读取 TMDB 令牌，请检查设置"
                status.visibility = View.VISIBLE
            }
            return
        }
        val p = page; val c = category; val id = ++ticket
        val firstPage = p == 1
        loading = true
        // Keep already visible posters in place during subsequent page loads.
        if (firstPage) onBusyChanged(true)
        else paginationLoading.visibility = View.VISIBLE
        status.text = ""
        status.visibility = View.GONE
        more.visibility = View.GONE
        Thread {
            try {
                val response = if (query == null) MetadataCapabilityHost.discover(c, p, token)
                    else MetadataCapabilityHost.searchTitles(query, p, token)
                activity.runOnUiThread {
                    if (!valid(id)) return@runOnUiThread
                    loading = false
                    paginationLoading.visibility = View.GONE
                    maxPage = response.totalPages; page = p + 1
                    val uniqueTitles = response.titles.filter {
                        seenTitles.add("${it.mediaType}:${it.id}")
                    }
                    append(uniqueTitles)
                    val emptySearch = query != null && seenTitles.isEmpty() && page > maxPage
                    status.text = if (emptySearch) "没有找到匹配的影视条目" else ""
                    status.visibility = if (emptySearch) View.VISIBLE else View.GONE
                    // A fully duplicate response must not trigger an auto-loop.
                    autoLoadPaused = uniqueTitles.isEmpty() && page <= maxPage
                    more.visibility = if (autoLoadPaused) View.VISIBLE else View.GONE
                    if (firstPage) onBusyChanged(false)
                    viewport.post { if (valid(id)) maybeLoadNextPage() }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (!valid(id)) return@runOnUiThread
                    loading = false
                    paginationLoading.visibility = View.GONE
                    status.text = if (e.message.orEmpty().contains("TMDB 插件"))
                        e.message.orEmpty()
                    else when ((e as? DiscoveryException)?.type) {
                        DiscoveryFailure.AUTH -> "TMDB 令牌无效或未授权"
                        DiscoveryFailure.RATE_LIMIT -> "TMDB 请求过于频繁，请稍后再试"
                        DiscoveryFailure.UNEXPECTED -> "TMDB 数据格式不支持"
                        else -> "影视数据加载失败，请检查网络后重试"
                    }
                    status.visibility = View.VISIBLE
                    autoLoadPaused = true
                    more.visibility = View.VISIBLE
                    if (firstPage) onBusyChanged(false)
                }
            }
        }.start()
    }


    private fun badgeSurface(base: Int, smallRadius: Int, largeRadius: Int) =
        DiffuseDrawable(Diffusion.single(base),base,true).apply {
            val small = dp(smallRadius).toFloat()
            val large = dp(largeRadius).toFloat()
            cornerRadii = floatArrayOf(small, small, large, large, small, small, large, large)
        }

    private fun append(items: List<DiscoveryTitle>) {
        val width = ((activity.resources.displayMetrics.widthPixels - dp(64)) / 3)
            .coerceAtLeast(dp(70))
        items.forEach { movie ->
            if (openRow == null) {
                val newRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                // Three stable slots prevent poster widths from jumping when
                // the next page supplies the remaining one or two columns.
                repeat(3) { slot ->
                    newRow.addView(View(activity),
                        LinearLayout.LayoutParams(0, -2, 1f).apply {
                            if (slot > 0) leftMargin = dp(8)
                        })
                }
                results.addView(newRow)
                openRow = newRow
                openRowCount = 0
            }
            val row = openRow ?: return@forEach
            val i = openRowCount
            val col = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(4), dp(2), dp(10))
            }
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
            movie.rating?.let { score ->
                val ratingBadge = ui.text(String.format(Locale.US, "%.1f", score), 9f, true).apply {
                    includeFontPadding = false
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    typeface = Typeface.create("sans-serif", Typeface.BOLD)
                    setLineSpacing(0f, 1f)
                    setPadding(dp(6), dp(1), dp(6), dp(1))
                    background = badgeSurface(colors.posterScore(), 5, 10)
                }
                posterFrame.addView(ratingBadge,
                    FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
                        marginEnd = dp(5)
                        topMargin = dp(5)
                    })
            }
            col.addView(posterFrame, LinearLayout.LayoutParams(-1, (width * 1.5f).toInt()))

            val footer = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val posterTitle = ui.text(movie.title, 11f, true).apply {
                includeFontPadding = false
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
            }
            footer.addView(posterTitle, LinearLayout.LayoutParams(0, -2, 1f))
            if (movie.year.isNotBlank()) {
                val year = ui.text(movie.year, 10f, secondary = true).apply {
                    includeFontPadding = false
                    isSingleLine = true
                    setTextColor(colors.pageSecondaryText())
                }
                footer.addView(year, LinearLayout.LayoutParams(-2, -2).apply {
                    marginStart = dp(4)
                })
            }
            col.addView(footer, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(5)
            })
            col.contentDescription = buildString {
                append(movie.title)
                append(if (movie.mediaType == "tv") "，剧集" else "，电影")
                if (movie.year.isNotBlank()) append("，").append(movie.year)
                movie.rating?.let { append("，评分 ").append(String.format(Locale.US, "%.1f", it)) }
            }
            col.isClickable = true
            col.isFocusable = true
            col.setOnClickListener { detail(movie, poster) }
            loadPoster(movie.posterPath, poster, posterGeneration)
            row.removeViewAt(i)
            row.addView(col, i, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (i > 0) leftMargin = dp(8)
            })
            openRowCount++
            if (openRowCount == 3) {
                openRow = null
                openRowCount = 0
            }
        }
    }

    private var previewSource: ImageView? = null
    private var previewTarget: ImageView? = null

    private val details = DiscoverySession()
    private val detailWorkers = Executors.newFixedThreadPool(2)

    private fun detail(movie: DiscoveryTitle, source: ImageView) {
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        val header = LinearLayout(activity).apply { isBaselineAligned = false }
        val gap = dp(12)
        val oldWidth = dp((activity.resources.configuration.screenWidthDp / 4).coerceIn(64, 96))
        val width = ((oldWidth * .85f + 1) / 2).toInt() * 2
        val thumbnail = ImageView(activity).apply {
            background = roundedFill(activity, colors.subtle, 8f)
            clipToOutline = true
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageDrawable(source.drawable?.constantState?.newDrawable(resources))
        }
        previewSource = source
        previewTarget = thumbnail
        header.addView(thumbnail, LinearLayout.LayoutParams(width, width * 3 / 2))
        val info = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val groupGap = dp(8)
        val rowGap = dp(4)
        // Count the blank space inside each line box towards the visible gap.
        // Keep the entire line box so accents and wrapped lines remain intact.
        fun TextView.inset(above: Boolean): Int {
            val bounds = android.graphics.Rect()
            paint.getTextBounds(text.toString(), 0, text.length, bounds)
            if (bounds.isEmpty) return 0
            // Fallback fonts can change the baseline and descent of the actual TextView.
            measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            return (if (above) baseline + bounds.top else measuredHeight - baseline - bounds.bottom)
                .coerceAtLeast(0)
        }
        fun addRow(view: View, spacing: Int) {
            val previous = info.getChildAt(info.childCount - 1) as? TextView
            val bottom = previous?.inset(false) ?: 0
            val top = (view as? TextView)?.inset(true) ?: 0
            info.addView(view, LinearLayout.LayoutParams(-1, -2).apply {
                // Only blank portions of adjacent line boxes may overlap.
                topMargin = spacing - bottom - top
            })
        }
        val titleLink = ui.text(movie.title, 18f, true).apply { includeFontPadding = false }
        info.addView(titleLink, LinearLayout.LayoutParams(-2, -2).apply {
            // Align the first visible line to the poster, leaving a pixel for antialiasing.
            topMargin = -(titleLink.inset(true) - 1).coerceAtLeast(0)
        })
        if (movie.originalTitle.isNotBlank()) {
            addRow(ui.text(movie.originalTitle, 13f, secondary = true).apply {
                includeFontPadding = false
            }, rowGap)
        }
        val badges = HubWidgets(activity, colors)
        val tags = BadgeRows(activity, dp(5))
        val series = movie.mediaType == "tv"
        tags.addView(badges.badge(if (series) "剧集" else "电影",
            if (series) HubWidgets.Tone.SERIES else HubWidgets.Tone.INFO))
        if (movie.year.isNotBlank()) tags.addView(badges.badge(movie.year, HubWidgets.Tone.YEAR))
        movie.rating?.let { tags.addView(badges.badge(String.format(Locale.US, "TMDB %.1f", it),
            HubWidgets.Tone.SCORE)) }
        addRow(tags, groupGap)
        header.addView(info, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = gap })
        body.addView(header)
        val dark = Color.luminance(colors.surface) < .5f
        if (movie.overview.isNotBlank()) body.addView(ui.text(movie.overview, 14f).apply {
            setTextColor(if (dark) 0xFFD1D1D1.toInt() else 0xFF555555.toInt())
            includeFontPadding = false
            val line = android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, 21f, resources.displayMetrics)
            setLineSpacing(line - paint.getFontMetricsInt(null), 1f)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = gap })
        val dialog = RexMeeAlertBuilder(activity).setView(body)
            .setOnDismissListener {
                if (previewTarget === thumbnail) {
                    details.close()
                    previewSource = null
                    previewTarget = null
                }
            }.show()
        // AlertController still inflates the themed positive button when hidden.
        titleLink.setTextColor(dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
            ?.currentTextColor ?: colors.accent)
        titleLink.isFocusable = true
        titleLink.setOnClickListener {
            dialog.dismiss()
            searchResource(movie.title)
        }

        val key = DiscoveryKey(movie.mediaType, movie.id)
        details.open(key, show = { facts ->
            if (!disposed && dialog.isShowing && previewTarget === thumbnail) {
                listOf(facts.summary, facts.countries).filter { it.isNotBlank() }
                    .forEachIndexed { index, value ->
                        addRow(ui.text(value, 13f, secondary = true).apply {
                            includeFontPadding = false
                            setTextColor(if (dark) 0xFFACB0B6.toInt() else 0xFF777B82.toInt())
                        }, if (index == 0) groupGap else rowGap)
                    }
            }
        }) {
            detailWorkers.execute {
                val facts = try {
                    MetadataCapabilityHost.discoveryDetail(key, store.token())
                } catch (_: Exception) { null }
                activity.runOnUiThread { if (!disposed) details.finish(key, facts) }
            }
        }
    }

    private class BadgeRows(host: Activity, private val gap: Int) : android.view.ViewGroup(host) {
        private val positions = mutableListOf<Pair<Int, Int>>()
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val limit = MeasureSpec.getSize(widthMeasureSpec)
            positions.clear()
            var x = 0
            var y = 0
            var height = 0
            var badgeHeight = 0
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                child.measure(MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                badgeHeight = maxOf(badgeHeight, child.measuredHeight)
            }
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child.measuredHeight != badgeHeight) {
                    child.measure(MeasureSpec.makeMeasureSpec(child.measuredWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(badgeHeight, MeasureSpec.EXACTLY))
                }
                if (x > 0 && x + child.measuredWidth > limit) {
                    y += height + gap
                    x = 0
                    height = 0
                }
                positions.add(x to y)
                x += child.measuredWidth + gap
                height = maxOf(height, child.measuredHeight)
            }
            setMeasuredDimension(limit, y + height)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            positions.forEachIndexed { i, (x, y) ->
                val child = getChildAt(i)
                child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
            }
        }
    }

    private fun validPoster(generation: Int) = !disposed &&
        generation == posterGeneration && !activity.isFinishing && !activity.isDestroyed

    private fun loadPoster(path: String?, target: ImageView, generation: Int) {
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
                    if (validPoster(generation)) {
                        target.setImageBitmap(bitmap)
                        if (target === previewSource) previewTarget?.setImageBitmap(bitmap)
                    }
                }
            } catch (_: Exception) {} finally { conn?.disconnect() }
        }
    }
}
