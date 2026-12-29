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
import android.widget.TextView
import kotlin.math.roundToInt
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
                    assertEquals(64,button.width)
                    assertEquals(64,button.height)
                    assertEquals(0f,button.elevation,0f)
                    assertNull(button.stateListAnimator)
                    for (i in -31..31) for (j in -31..31) if (i*i+j*j < 30*30)
                        assertEquals(base.getPixel(x+i,y+j),painted.getPixel(x+i,y+j))
                    val sign = if (button === ai) -1 else 1
                    // The ring inside the View is present even without projection.
                    assertEquals(base.getPixel(x,y+sign*29), painted.getPixel(x,y+sign*29))
                    assertNotEquals(base.getPixel(x,y+sign*33), painted.getPixel(x,y+sign*33))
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

    @Test @Config(qualifiers = "w320dp-h568dp-hdpi")
    fun narrowLargeText() = navigation(320,568,true,1.6f)

    @Test @Config(qualifiers = "w411dp-h820dp-xhdpi")
    fun wideLight() = navigation(411,820,false,1f)

    private fun navigation(w: Int, h: Int, dark: Boolean, scale: Float) {
        val app = RuntimeEnvironment.getApplication() as android.app.Application
        val prefs = NavigationPreferences(app)
        val saved = prefs.load()
        val res = app.resources
        val original = android.content.res.Configuration(res.configuration)
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(original).apply { fontScale = scale },res.displayMetrics)
        prefs.save(NavigationConfig(startTab = RexMeeDestinations.SOURCES,
            theme = if (dark) RexMeeThemeMode.DARK else RexMeeThemeMode.LIGHT))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val root = activity.window.decorView
            fun dp(v: Int) = activity.rexDp(v.toFloat()).roundToInt()
            layout(root,dp(w),dp(h))
            val selected = root.tree().single { it.background is NavigationIndicator }
            val nav = selected.parent as LinearLayout
            val ai = root.tree().single { it.contentDescription?.startsWith("AI，") == true }
            val menu = root.tree().single { it.contentDescription == "打开主菜单" }
            val header = menu.parent as LinearLayout
            val title = header.getChildAt(1) as TextView
            assertEquals(dp(16),menu.left)
            assertEquals(dp(12),title.left-menu.right)
            assertEquals(dp(12),header.getChildAt(2).left-title.right)
            assertEquals(dp(16),header.width-header.getChildAt(2).right)
            assertEquals(dp(16),nav.left)
            assertEquals(dp(12),ai.left-nav.right)
            assertEquals(dp(16),(ai.parent as View).width-ai.right)
            assertTrue(ai.width >= dp(64))
            if (scale == 1f) assertEquals(dp(64),ai.width)
            assertEquals(ai.width,ai.height)
            assertEquals(nav.height,ai.height)
            assertTrue(nav.height >= dp(64))
            assertEquals(dp(4)+dp(3),selected.top)
            assertEquals(selected.top,nav.height-selected.bottom)
            if (scale == 1f) assertEquals(dp(64),nav.height)
            assertTrue(selected.isSelected && selected.isClickable && selected.contentDescription.endsWith("当前页面"))
            val label = selected.tree().filterIsInstance<TextView>().single()
            assertTrue(label.typeface.isBold)
            val glyph = selected.tree().filterIsInstance<RexMeeTabIcon>().single()
            assertEquals(dp(24),glyph.width)
            assertEquals(dp(24),glyph.height)
            for (v in nav.tree() + ai.tree() + header.tree()) {
                if (v.isClickable) assertTrue("target ${v.contentDescription} ${v.width}x${v.height}",
                    v.height >= dp(48) && v.width >= dp(48))
                if (v is TextView) {
                    assertTrue(v.layout.height + v.compoundPaddingTop + v.compoundPaddingBottom <= v.height)
                    for (i in 0 until v.lineCount) assertEquals(0,v.layout.getEllipsisCount(i))
                }
            }
            val material = if (dark) Color.argb(23,148,163,184) else Color.argb(97,255,255,255)
            val bg = nav.background as DiffuseDrawable
            assertEquals(Diffusion.panel(Diffusion.Panel.NAVIGATION,dark),bg.field)
            val layer = Bitmap.createBitmap(selected.width,selected.height,Bitmap.Config.ARGB_8888)
            frame(nav)
            selected.background.draw(Canvas(layer))
            assertEquals(0,Color.alpha(layer.getPixel(0,0)))
            for (x in 1 until selected.width-1)
                assertEquals(Color.alpha(material),Color.alpha(layer.getPixel(x,layer.height/2)))
            for (pressed in listOf(false,true,false)) {
                selected.isPressed = pressed
                root.viewTreeObserver.dispatchOnPreDraw()
                val background = Bitmap.createBitmap(nav.width,nav.height,Bitmap.Config.ARGB_8888)
                val canvas = Canvas(background)
                bg.draw(canvas)
                canvas.translate(selected.left.toFloat(),selected.top.toFloat())
                selected.background.draw(canvas)
                val icon = frame(glyph)
                val pixels = IntArray(icon.width*icon.height)
                icon.getPixels(pixels,0,icon.width,0,0,icon.width,icon.height)
                val ink = pixels.maxBy { Color.alpha(it) }
                assertEquals(255,Color.alpha(ink))
                val actual = frame(nav)
                for (y in 2 until selected.height-2) for (x in 2 until selected.width-2) {
                    if (Color.alpha(layer.getPixel(x,y)) != Color.alpha(material)) continue
                    val pixel = background.getPixel(selected.left+x,selected.top+y)
                    assertTrue(GroupColorPool.contrast(pixel,label.currentTextColor) >= 4.5)
                    assertTrue(GroupColorPool.contrast(pixel,ink) >= 3.0)
                }
                val y = selected.top + selected.height/2
                assertEquals(background.getPixel(selected.left+3,y),actual.getPixel(selected.left+3,y))
            }
            val next = nav.tree().single { it.contentDescription?.startsWith("整理，") == true }
            assertTrue(next.performClick())
            layout(root,dp(w),dp(h))
            assertTrue(root.tree().single { it.background is NavigationIndicator }
                .contentDescription.startsWith("整理，"))
        } finally {
            controller.pause().stop().destroy()
            prefs.save(saved)
            @Suppress("DEPRECATION")
            res.updateConfiguration(original,res.displayMetrics)
        }
    }

    @Test fun searchReflowsAboveMeasuredNavigationAndKeyboard() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val palette = RexMeeColors.forDark(false)
            var submitted = ""
            val search = RexMeeFloatingSearch(activity,palette)
            activity.setContentView(search.view)
            search.configure(RexMeeFloatingSearch.Spec("搜索",scopeLabel = "所有来源") { submitted = it })
            val host = search.view
            fun settle() {
                repeat(3) {
                    layout(host,320,568)
                    host.viewTreeObserver.dispatchOnGlobalLayout()
                    SurfaceInk.reconcile(host,palette)
                }
            }
            settle()
            val button = host.tree().single { it.contentDescription == "展开当前页面搜索" }
            assertEquals(64,button.width)
            val viewport = host.getChildAt(0)
            assertEquals(16,host.width-viewport.right)
            assertEquals(88,host.height-viewport.bottom)
            search.onNavigationHeight(96)
            search.onSystemNavigationInset(20)
            settle()
            assertEquals(116,host.height-viewport.bottom)
            assertTrue(button.performClick())
            settle()
            val controls = host.tree().filter { (it.background as? DiffuseDrawable)?.face != null }
            assertEquals(3,controls.size)
            for ((first,second) in controls.zipWithNext()) {
                assertEquals(12,second.top-first.bottom)
                assertTrue(first.height >= 48)
                assertEquals(first.right,second.right)
            }
            for (item in controls) {
                val b = frame(item)
                // The tangent pixel has partial coverage at the curved edge.
                assertTrue(Color.alpha(b.getPixel(0,b.height/2)) in 86..97)
                for (x in 1..3) assertEquals(97,Color.alpha(b.getPixel(x,b.height/2)))
                assertEquals(255,Color.alpha(b.getPixel(5,b.height/2)))
            }
            search.onImeInsets(true,220)
            settle()
            val bottom = activity.window.decorView.height
            val pos = IntArray(2)
            host.getLocationOnScreen(pos)
            val obscured = (pos[1]+host.height-bottom+220).coerceAtLeast(0)
            assertEquals(obscured+12,host.height-viewport.bottom)
            search.onImeInsets(false,0)
            settle()
            assertEquals(116,host.height-viewport.bottom)
            host.tree().filterIsInstance<android.widget.EditText>().single().setText("作品")
            assertTrue(controls.last().performClick())
            assertEquals("作品",submitted)
        } finally { controller.pause().stop().destroy() }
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
        stack.addView(right,LinearLayout.LayoutParams(96,56).apply { leftMargin = 12 })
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
        for (y in listOf(50,51,52,53,102,103,104,105)) {
            assertEquals(97,a(light,y))
            assertEquals(23,a(dark,y))
        }
        for (y in 54..101) assertEquals(255,a(light,y))
        assertTrue(a(light,106) in 1..64)
        assertTrue(a(light,108) < a(light,106))
        assertTrue(a(light,109) > a(light,120) && a(light,120) > a(light,133))
        assertTrue(a(light,133) > 0)
        assertTrue(a(card,107) in 1 until a(light,109))
        assertEquals(0,a(card,133))
        assertTrue(Color.alpha(light.getPixel(50,50)) < 24)
        for (x in 146..157) assertTrue(Color.alpha(light.getPixel(x,78)) < 64)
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
