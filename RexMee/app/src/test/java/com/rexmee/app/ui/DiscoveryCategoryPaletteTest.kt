package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.rexmee.app.core.DiscoveryCategory
import com.rexmee.app.storage.DiscoverySettingsStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w320dp-h568dp")
class DiscoveryCategoryPaletteTest {
    @Test fun categoryIdentityContrastAndContinuousTransition() {
        val categories = DiscoveryCategory.entries
        for (dark in listOf(false,true)) {
            val fields = categories.associateWith { DiscoveryPalette.field(it,dark) }
            assertEquals(categories.size,fields.values.toSet().size)
            for (category in categories) {
                val f = fields.getValue(category)
                assertEquals(f,DiscoveryPalette.field(category,dark))
                assertTrue(f.multi)
                assertTrue(f.pixels().all { Color.alpha(it) == 255 })
                assertTrue(f.pixels().distinct().size > 40)
                val palette = RexMeeColors.forDark(dark)
                assertTrue(SurfaceInk.limits(f).contrast(palette.text) >= 4.5)
                assertTrue(SurfaceInk.limits(f).contrast(DiscoveryPalette.accent(category,dark)) >= 3)
                val badge = DiscoveryPalette.categoryBadge(category)
                assertTrue(SurfaceInk.limits(badge).contrast(Color.WHITE) >= 4.5)
                assertTrue(SurfaceInk.limits(DiscoveryPalette.ratingBadge()).contrast(Color.WHITE) >= 4.5)
            }
            for (from in categories) for (to in categories) {
                if (from == to) continue
                val a = fields.getValue(from); val b = fields.getValue(to)
                assertTrue(GroupColorPool.distance(a.stops.last(),b.stops.last()) >= 12)
                for (i in 0..10) {
                    val t = i/10f
                    val field = DiscoveryPalette.blend(a,b,t)
                    val accent = DiscoveryPalette.blendColor(DiscoveryPalette.accent(from,dark),
                        DiscoveryPalette.accent(to,dark),t)
                    assertTrue("page contrast during $from/$to: $t",
                        SurfaceInk.limits(field).contrast(field.ink) >= 4.5)
                    assertTrue("indicator contrast during $from/$to: $t",
                        SurfaceInk.limits(field).contrast(accent) >= 3)
                }
            }
        }
    }

    @Test fun actualCategoryClickUpdatesPageAndBarAndLeavingCancelsTransition() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (dark in listOf(false,true)) {
            val palette = RexMeeColors.forDark(dark)
            val root = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
            val body = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
            val overlay = View(host)
            val scroll = ScrollView(host).apply { addView(body) }
            root.addView(scroll)
            host.setContentView(root)
            val controller = PageBackdrop(palette,root,scroll,body,overlay)
            controller.show(PageRoute.DISCOVER)
            val panel = DiscoveryPanel(host,palette,DiscoverySettingsStore(host),{},viewport = scroll,
                onCategoryChanged = controller::showDiscovery)
            try {
                panel.attach(body)
                fun tree(v: View): List<View> = listOf(v) + if (v is ViewGroup)
                    (0 until v.childCount).flatMap { tree(v.getChildAt(it)) } else emptyList()
                val chip = DiscoveryCategory.entries.associateWith { c -> tree(body).filterIsInstance<TextView>()
                    .single { it.text == c.label } }
                for (c in DiscoveryCategory.entries) {
                    assertTrue(chip.getValue(c).performClick())
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
                    assertEquals(DiscoveryPalette.field(c,dark),(root.background as DiffuseDrawable).field)
                    assertEquals((root.background as DiffuseDrawable).field,(overlay.background as DiffuseDrawable).field)
                    for ((identity, tabView) in chip) {
                        val exact = View.MeasureSpec.EXACTLY
                        root.measure(View.MeasureSpec.makeMeasureSpec(320,exact),View.MeasureSpec.makeMeasureSpec(568,exact))
                        root.layout(0,0,320,568)
                        root.viewTreeObserver.dispatchOnPreDraw()
                        val ink = tabView.assertTextPixels()
                        val cy = (tabView.compoundPaddingTop + tabView.height - tabView.compoundPaddingBottom) / 2f
                        val cx = (tabView.compoundPaddingLeft + tabView.width - tabView.compoundPaddingRight) / 2f
                        assertTrue("actual category ink: $ink",kotlin.math.abs(ink.exactCenterY()-cy)<=2f)
                        assertTrue("actual category ink: $ink",kotlin.math.abs(ink.exactCenterX()-cx)<=2f)
                        val badge = tabView.background as DiffuseDrawable
                        assertEquals(DiscoveryPalette.categoryBadge(identity),badge.field)
                        assertEquals(badge.field,badge.active)
                        assertEquals(Color.WHITE,tabView.currentTextColor)
                    }
                    val tab = chip.getValue(c).parent as LinearLayout
                    assertEquals(View.VISIBLE,tab.getChildAt(1).visibility)
                    assertEquals(DiscoveryPalette.accent(c,dark),(tab.getChildAt(1).background as android.graphics.drawable.GradientDrawable).color!!.defaultColor)
                    assertTrue(chip.filterKeys { it != c }.values.none { it.isSelected })
                }
                chip.getValue(DiscoveryCategory.TRENDING).performClick()
                controller.show(PageRoute.SOURCES)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
                assertEquals(Diffusion.page(PageRoute.SOURCES,dark),(root.background as DiffuseDrawable).field)
            } finally { panel.dispose() }
        }
    }
}
