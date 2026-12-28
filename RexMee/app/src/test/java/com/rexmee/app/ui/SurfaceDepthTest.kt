package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import com.rexmee.app.core.NavigationConfig
import com.rexmee.app.core.RexMeeDestinations
import com.rexmee.app.core.RexMeeThemeMode
import com.rexmee.app.storage.NavigationPreferences
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SurfaceDepthTest {
    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()

    private fun layout(v: View, w: Int = 360, h: Int = 720) {
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(n,View.MeasureSpec.EXACTLY)
        repeat(3) {
            v.measure(exact(w),exact(h))
            v.layout(0,0,w,h)
            v.viewTreeObserver.dispatchOnPreDraw()
        }
    }

    private fun frame(v: View) = Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888)
        .also { v.draw(Canvas(it)) }

    // Suppress only registrations in this test. No product switch, relayout,
    // second palette allocation or drawable substitution between captures.
    @Suppress("UNCHECKED_CAST")
    private fun baseline(v: View): Bitmap {
        val field = ExteriorDepth::class.java.getDeclaredField("bindings").apply { isAccessible = true }
        val map = field.get(ExteriorDepth) as MutableMap<View,Any>
        val saved = map.toMap()
        map.clear()
        return try { frame(v) } finally { map.putAll(saved) }
    }

    @Test fun lightEntry() = entry(false)
    @Test fun darkEntry() = entry(true)
    private fun entry(dark: Boolean) {
        val prefs = NavigationPreferences(RuntimeEnvironment.getApplication())
        val saved = prefs.load()
        prefs.save(NavigationConfig(startTab = RexMeeDestinations.SOURCES,
            theme = if (dark) RexMeeThemeMode.DARK else RexMeeThemeMode.LIGHT))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val root = controller.get().window.decorView
            layout(root)
            val menu = root.tree().single { it.contentDescription == "打开主菜单" }
            val ai = root.tree().single { it.contentDescription?.startsWith("AI，") == true }
            fun checkChrome() {
                val base = baseline(root)
                val painted = frame(root)
                for (button in listOf(menu,ai)) {
                    val pos = IntArray(2)
                    button.getLocationInWindow(pos)
                    val x = pos[0]+button.width/2
                    val y = pos[1]+button.height/2
                    assertEquals(56,button.width)
                    assertEquals(56,button.height)
                    assertEquals(0f,button.elevation,0f)
                    assertNull(button.stateListAnimator)
                    for (i in -27..27) for (j in -27..27) if (i*i+j*j < 26*26)
                        assertEquals(base.getPixel(x+i,y+j),painted.getPixel(x+i,y+j))
                    val sign = if (button === ai) -1 else 1
                    // Outside both the surface and the 56/72dp chrome hosts.
                    assertNotEquals(base.getPixel(x,y+sign*29), painted.getPixel(x,y+sign*29))
                    assertTrue((34..41).any { d ->
                        painted.getPixel(x,y+sign*d) != base.getPixel(x,y+sign*d)
                    })
                }
            }
            checkChrome()
            menu.isPressed = true
            checkChrome()
            menu.isPressed = false
            assertTrue(menu.performClick())
            val dialog = requireNotNull(ShadowDialog.getLatestDialog())
            assertTrue(dialog.isShowing)
            val decor = dialog.window!!.decorView
            layout(decor)
            val sheet = decor.tree().first { it.contentDescription == "收起弹层" }.parent as View
            val overlay = sheet.parent as View
            frame(decor)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(320))
            // Manual bitmap captures have no vsync. Seek the real XML
            // animation to its final frame using the parent drawing clock.
            sheet.animation?.let { it.startTime = overlay.drawingTime - it.duration - 2 }
            frame(decor)
            frame(decor)
            assertTrue(sheet.animation == null || sheet.animation.hasEnded())
            assertTrue(sheet.top > 20)
            val x = overlay.width/2
            fun upward(y: Int) {
                val before = baseline(overlay)
                val after = frame(overlay)
                val old = Color.alpha(before.getPixel(x,y-5))
                val projected = Color.alpha(after.getPixel(x,y-5))
                assertTrue("sheet edge at $y: $old -> $projected, interior=${Color.alpha(after.getPixel(x,y+3))}",
                    projected > old && projected in 1..64)
                assertEquals(255,Color.alpha(after.getPixel(x,y+3)))
                assertEquals(before.getPixel(x,y+3),after.getPixel(x,y+3))
            }
            upward(sheet.top)
            sheet.translationY = 19f
            upward(sheet.top+19)
            sheet.translationY = 0f
            dialog.onBackPressed()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350))
            assertFalse(dialog.isShowing)
            checkChrome()
        } finally {
            controller.pause().stop().destroy()
            prefs.save(saved)
        }
    }

    @Test fun twoLobesRingAndCardFalloff() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val stack = RexMeeShadowHost(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(50,50,0,0)
        }
        val left = View(host)
        val right = View(host)
        stack.addView(left,LinearLayout.LayoutParams(96,56))
        stack.addView(right,LinearLayout.LayoutParams(96,56).apply { leftMargin = 8 })
        layout(stack,300,175)
        fun sample(dark: Boolean, role: SurfaceDepth): Bitmap {
            val colors = RexMeeColors.forDark(dark)
            for (item in listOf(left,right)) {
                item.background = colors.panel(host,Diffusion.Panel.TITLE,28f)
                item.cleanSurfaceShadow(colors,role)
            }
            val plain = baseline(stack)
            val result = frame(stack)
            for (y in 0 until result.height) for (x in 0 until result.width)
                if (Color.alpha(plain.getPixel(x,y)) == 255)
                    assertEquals(plain.getPixel(x,y),result.getPixel(x,y))
            return result
        }
        val light = sample(false,SurfaceDepth.FLOATING)
        val dark = sample(true,SurfaceDepth.FLOATING)
        val card = sample(false,SurfaceDepth.CARD)
        fun a(b: Bitmap, y: Int) = Color.alpha(b.getPixel(98,y))
        assertTrue(a(light,107) in 97..145)
        assertTrue(a(dark,107) in 23..80)
        assertTrue(a(light,108) in (a(light,109)+1) until a(light,107))
        assertTrue(a(light,109) > a(light,120) && a(light,120) > a(light,133))
        assertTrue(a(light,133) > 0)
        assertTrue(a(card,107) in 1 until a(light,109))
        assertEquals(0,a(card,133))
        assertTrue(Color.alpha(light.getPixel(50,50)) < 24)
        for (x in 149..150) assertTrue(Color.alpha(light.getPixel(x,78)) < 64)
        assertEquals(0,a(light,174))
    }

    @Test fun groupMovesAsOneAndSeamsStayClear() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ui = HubWidgets(host,RexMeeColors.forDark(false))
        val list = RexMeeShadowHost(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28,45,28,120)
        }
        repeat(3) { i ->
            val row = ui.text("row $i")
            list.addView(row,ui.groupRow(row,i,3))
        }
        val scroll = ScrollView(host).apply {
            clipChildren = false
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        // Android applies scrollY in the parent drawChild pass.
        val window = android.widget.FrameLayout(host).apply { addView(scroll) }
        layout(window,300,206)
        for (offset in listOf(0,33)) {
            scroll.scrollTo(0,offset)
            assertEquals(offset,scroll.scrollY)
            val rendered = frame(window)
            val first = list.getChildAt(0)
            val shadow = Color.alpha(rendered.getPixel(first.left-2,first.top+30-offset))
            assertTrue("left edge alpha=$shadow scroll=$offset first=${first.left}/${first.top}",shadow in 1..25)
            assertEquals(255, Color.alpha(rendered.getPixel(first.left+30,first.top+30-offset)))
            for (i in 1..2) {
                val bottom = list.getChildAt(i-1).bottom
                assertEquals(2,list.getChildAt(i).top-bottom)
                for (x in 28 until 272) for (y in bottom until bottom+2)
                    assertEquals(0,Color.alpha(rendered.getPixel(x,y-offset)))
            }
        }
    }
}
