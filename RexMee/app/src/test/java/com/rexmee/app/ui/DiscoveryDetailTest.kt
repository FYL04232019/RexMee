package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Color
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

    @Test fun mapsOnlyKnownValues() {
        val data = JSONObject("""{"id":5,"genres":[{"name":"剧情"},{"name":"科幻"}],
            "runtime":93,"number_of_episodes":8,
            "production_countries":[{"name":"中国"},{"name":"法国"}]}""")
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

    @Test @Config(qualifiers = "w320dp-h560dp-night")
    fun narrowDark() = checkCard(true)

    @Test fun light() = checkCard(false)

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
        val movie = DiscoveryTitle(5, "泥面人", "Clayface", "简介\n".repeat(200),
            "2026", 7.7, null, "movie")
        DiscoveryPanel::class.java.getDeclaredMethod("append", List::class.java).apply {
            isAccessible = true
        }.invoke(panel, listOf(movie))
        val grid = views(root)
        assertTrue(grid.filterIsInstance<TextView>().any { it.text.toString() == "7.7" })
        val card = grid.first { it.contentDescription?.toString()?.startsWith("泥面人，") == true }
        assertEquals(3, (card.parent as ViewGroup).childCount)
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
        assertEquals(ImageView.ScaleType.FIT_CENTER, poster.scaleType)
        assertEquals(poster.width * 3, poster.height * 2)
        assertEquals(header.getChildAt(1).left - poster.right, overview.top - header.bottom)
        assertEquals(header.width, overview.width)
        assertEquals(movie.overview, overview.text.toString())
        assertNull(overview.ellipsize)
        assertTrue(overview.maxLines < 0 || overview.maxLines >= 200)
        assertTrue(body.parent is ScrollView)
        assertEquals(if (dark) Color.parseColor("#D1D1D1") else Color.parseColor("#555555"),
            overview.currentTextColor)
        val tags = listOf("电影", "2026", "TMDB 7.7").map { label(it) }
        assertEquals(1, tags.map { it.textSize }.distinct().size)
        assertEquals(1, tags.map { it.height }.distinct().size)
        listOf(poster, overview, body, label("Clayface")).forEach { assertFalse(it.performClick()) }
        assertTrue(queries.isEmpty())
        assertTrue(label(movie.title).performClick())
        assertEquals(listOf(movie.title), queries)
        panel.dispose()
        activity.finish()
    }
}
