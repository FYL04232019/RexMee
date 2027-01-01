package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.rexmee.app.core.*
import com.rexmee.app.storage.DiscoverySettingsStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DiscoveryDetailTest {
    private val film = DiscoveryKey("movie", 5)
    private val series = DiscoveryKey("tv", 5)

    @Test fun localizedRegionsKeepOrderAndSkipUnknowns() {
        val data = JSONObject("""{"id":5,"runtime":109,"number_of_episodes":12,
            "production_countries":[{"name":"United States","iso_3166_1":" us "},
            {"iso_3166_1":"ZZ"},{"iso_3166_1":"JP"},{"iso_3166_1":"US"},
            {"name":"Unknown"},null,{"iso_3166_1":"FR"}]}""")
        assertEquals(DiscoveryFacts("109 分钟", "美国 / 日本 / 法国"), DiscoveryCatalog.parseDetail(film, data))
        assertEquals(DiscoveryFacts("12 集", "美国 / 日本 / 法国"), DiscoveryCatalog.parseDetail(series, data))
        assertEquals("", DiscoveryCatalog.parseDetail(film, JSONObject(
            """{"id":5,"production_countries":[{"iso_3166_1":"XX"},{"name":"United States"}]}""")).countries)
    }

    @Test fun mapsOnlyKnownValues() {
        val data = JSONObject("""{"id":5,"genres":[{"name":"剧情"},{"name":"科幻"}],
            "runtime":93,"number_of_episodes":8,
            "production_countries":[{"iso_3166_1":"CN"},{"iso_3166_1":"FR"}]}""")
        assertEquals(DiscoveryFacts("剧情 / 科幻 · 93 分钟", "中国 / 法国"),
            DiscoveryCatalog.parseDetail(film, data))
        assertEquals("剧情 / 科幻 · 8 集", DiscoveryCatalog.parseDetail(series, data).summary)
        val bad = JSONObject("""{"id":5,"runtime":-1,"number_of_episodes":"8","genres":[null,
            {"name":false},{"name":"未知"}],"production_countries":null}""")
        for (key in listOf(film, series)) {
            assertEquals(DiscoveryFacts("", ""), DiscoveryCatalog.parseDetail(key, bad))
        }
        assertTrue(runCatching { DiscoveryCatalog.parseDetail(film, JSONObject("""{"id":6}""")) }.isFailure)
    }

    @Test fun switchDismissRetryAndReuse() {
        val session = DiscoverySession()
        var requests = 0
        val shown = mutableListOf<String>()
        fun open(key: DiscoveryKey) = session.open(key, { shown.add(it.summary) }) { requests++ }
        open(film)
        open(series)
        open(series)
        session.finish(film, DiscoveryFacts("电影", ""))
        session.close()
        session.finish(series, null)
        assertTrue(shown.isEmpty())
        open(series)
        session.finish(series, DiscoveryFacts("剧集", ""))
        open(film)
        assertEquals(3, requests)
        assertEquals(listOf("剧集", "电影"), shown)
    }

    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup)
        (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "w320dp-h560dp-night-xxhdpi")
    fun narrowDark() = checkCard(true)

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun compact() = checkCard(false)

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "w412dp-h900dp-xxhdpi")
    fun light() = checkCard(false)

    private fun checkCard(dark: Boolean) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        if (dark) {
            val res = activity.resources
            val config = android.content.res.Configuration(res.configuration).apply { fontScale = 1.5f }
            @Suppress("DEPRECATION")
            res.updateConfiguration(config, res.displayMetrics)
        }
        val root = LinearLayout(activity)
        val queries = mutableListOf<String>()
        val panel = DiscoveryPanel(activity, RexMeeColors.forDark(dark), DiscoverySettingsStore(activity),
            { queries.add(it) }, viewport = ScrollView(activity))
        panel.attach(root)
        val movie = DiscoveryTitle(5, if (dark) "泥面人".repeat(20) else "泥面人",
            "Clayface", "简介\n".repeat(200), "2026", 7.7, null, if (dark) "tv" else "movie")
        val facts = if (dark) DiscoveryFacts("剧情 · 12 集", "美国 / 日本 / 法国 / 中国 / 德国 / 意大利 / 加拿大")
            else DiscoveryFacts("恐怖 / 惊悚 / 科幻 · 109 分钟", "美国")
        val session = DiscoveryPanel::class.java.getDeclaredField("details").apply {
            isAccessible = true
        }.get(panel) as DiscoverySession
        session.finish(if (dark) series else film, facts)
        DiscoveryPanel::class.java.getDeclaredMethod("append", List::class.java).apply {
            isAccessible = true
        }.invoke(panel, listOf(movie))
        val grid = views(root)
        assertTrue(grid.filterIsInstance<TextView>().any { it.text.toString() == "7.7" })
        val card = grid.first { it.contentDescription?.toString()?.startsWith(movie.title + "，") == true }
        assertEquals(3, (card.parent as ViewGroup).childCount)
        val gridWidth = activity.resources.displayMetrics.widthPixels
        val row = card.parent as ViewGroup
        row.measure(View.MeasureSpec.makeMeasureSpec(gridWidth,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        row.layout(0,0,gridWidth,row.measuredHeight)
        row.viewTreeObserver.dispatchOnPreDraw()
        for (value in listOf(movie.title,movie.year,"7.7"))
            views(card).filterIsInstance<TextView>().single { it.text.toString() == value }.assertTextPixels()
        val source = views(card).filterIsInstance<ImageView>().single()
        assertEquals(ImageView.ScaleType.CENTER_CROP, source.scaleType)
        fun bitmap(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            density = activity.resources.displayMetrics.densityDpi
        }
        val initial = if (dark) bitmap(120, 180) else bitmap(160, 180)
        source.setImageBitmap(initial)
        assertTrue(card.performClick())
        val dialog = ShadowDialog.getLatestDialog()
        val content = views(dialog.window!!.decorView)
        fun label(s: String) = content.filterIsInstance<TextView>().first { it.text.toString() == s }
        val overview = label(movie.overview)
        val body = overview.parent as LinearLayout
        body.measure(View.MeasureSpec.makeMeasureSpec(activity.resources.displayMetrics.widthPixels,
            View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        body.layout(0, 0, body.measuredWidth, body.measuredHeight)
        val header = body.getChildAt(0) as LinearLayout
        val poster = header.getChildAt(0) as ImageView
        val info = header.getChildAt(1) as LinearLayout
        val region = label(facts.countries)
        val summary = label(facts.summary)
        val metrics = activity.resources.displayMetrics
        fun sp(size: Float) = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP, size, metrics)
        assertEquals(sp(14f), overview.textSize, 1f)
        assertEquals(sp(21f), overview.lineHeight.toFloat(), 1f)
        assertFalse(overview.paint.isFakeBoldText)
        assertEquals((12 * metrics.density).toInt(), info.left - poster.right)
        assertEquals(maxOf(info.bottom, poster.bottom), header.height)
        assertEquals(region.bottom, info.height)
        assertSame(summary, info.getChildAt(3))
        assertEquals(5, info.childCount)
        fun ink(view: View, top: Boolean): Int {
            if (view !is TextView) return if (top) view.top else view.bottom
            val rect = android.graphics.Rect()
            view.paint.getTextBounds(view.text.toString(), 0, view.text.length, rect)
            val line = if (top) 0 else view.lineCount - 1
            return view.top + view.layout.getLineBaseline(line) + if (top) rect.top else rect.bottom
        }
        assertTrue(ink(info.getChildAt(0), true) >= 0)
        for (i in 1 until info.childCount) {
            val gap = ink(info.getChildAt(i), true) - ink(info.getChildAt(i - 1), false)
            val expected = (if (i == 1 || i == 4) 4 else 8) * metrics.density
            assertTrue(gap > 0)
            if (!dark) assertEquals(expected, gap.toFloat(), 1f)
        }
        val positions = "width=${body.width} poster=${poster.bottom} info=${info.bottom} " +
            "intro=${overview.top} line=${overview.lineHeight} scale=${activity.resources.configuration.fontScale} " +
            (0 until info.childCount).joinToString { i -> info.getChildAt(i).let { "${it.top}-${it.bottom}" } }
        println("DiscoveryLayout $positions")
        if (dark) {
            assertTrue(positions, info.bottom > poster.bottom)
            assertTrue(label(movie.title).lineCount > 1 && region.lineCount > 1)
        } else assertTrue(positions, info.bottom <= poster.bottom)
        assertEquals(ImageView.ScaleType.CENTER_CROP, poster.scaleType)
        assertEquals(poster.width * 3, poster.height * 2)
        assertTrue(poster.clipToOutline)
        fun checkCrop(image: Bitmap) {
            val drawable = poster.drawable as android.graphics.drawable.BitmapDrawable
            assertSame(image, drawable.bitmap)
            val mapped = RectF(drawable.bounds)
            poster.imageMatrix.mapRect(mapped)
            val w = poster.width.toFloat()
            val h = poster.height.toFloat()
            val scale = maxOf(w / image.width, h / image.height)
            assertTrue(w > 0 && h > 0)
            assertEquals(image.width * scale, mapped.width(), 0.1f)
            assertEquals(image.height * scale, mapped.height(), 0.1f)
            assertEquals(w / 2, mapped.centerX(), 0.51f)
            assertEquals(h / 2, mapped.centerY(), 0.51f)
            assertTrue(mapped.left <= 0.1f && mapped.top <= 0.1f &&
                mapped.right >= w - 0.1f && mapped.bottom >= h - 0.1f)
        }
        checkCrop(initial)
        // Simulate delivery to the open preview after layout, without network I/O.
        val target = DiscoveryPanel::class.java.getDeclaredField("previewTarget").apply {
            isAccessible = true
        }.get(panel) as ImageView
        assertSame(poster, target)
        val late = bitmap(90, 210)
        source.setImageBitmap(late)
        target.setImageBitmap(late)
        checkCrop(late)
        assertEquals(header.getChildAt(1).left - poster.right, overview.top - header.bottom)
        assertEquals(header.width, overview.width)
        assertEquals(movie.overview, overview.text.toString())
        assertNull(overview.ellipsize)
        assertTrue(overview.maxLines < 0 || overview.maxLines >= 200)
        assertTrue(body.parent is ScrollView)
        assertEquals(if (dark) Color.parseColor("#D1D1D1") else Color.parseColor("#555555"),
            overview.currentTextColor)
        val tags = listOf(if (dark) "剧集" else "电影", "2026", "TMDB 7.7").map { label(it) }
        assertEquals(1, tags.map { it.textSize }.distinct().size)
        assertEquals(1, tags.map { it.height }.distinct().size)
        listOf(poster, overview, body, label("Clayface")).forEach { assertFalse(it.performClick()) }
        assertTrue(queries.isEmpty())
        val titleLink = label(movie.title)
        assertTrue(PageTextRoles.isActionText(titleLink))
        assertNull(titleLink.background)
        val decor = dialog.window!!.decorView
        decor.viewTreeObserver.dispatchOnPreDraw()
        SurfaceInk.reconcile(decor,RexMeeDialogs.palette(activity))
        val field = generateSequence<View>(titleLink) { it.parent as? View }
            .mapNotNull { (it.background as? DiffuseDrawable)?.active }.first()
        assertEquals(field.foreground, overview.currentTextColor)
        assertEquals(field.foreground, label("Clayface").currentTextColor)
        assertEquals(SurfaceInk.blueActionInk(RexMeeDialogs.palette(activity),field),titleLink.currentTextColor)
        assertTrue(SurfaceInk.limits(field).contrast(titleLink.currentTextColor) >= 4.5)
        assertNotEquals(field.ink,titleLink.currentTextColor)
        assertTrue(titleLink.performClick())
        assertEquals(listOf(movie.title), queries)
        panel.dispose()
        activity.finish()
    }
}
