package com.rexmee.app.ui

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Insets
import android.graphics.Rect
import android.os.Looper
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.TextView
import com.rexmee.app.core.AiApiProtocol
import com.rexmee.app.core.AiPolicy
import com.rexmee.app.core.NavigationConfig
import com.rexmee.app.core.RexMeeDestinations
import com.rexmee.app.core.RexMeeThemeMode
import com.rexmee.app.storage.AiSettingsStore
import com.rexmee.app.storage.NavigationPreferences
import kotlin.math.abs
import kotlin.math.roundToInt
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AiComposerTest {
    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()

    private fun View.box(): Rect {
        val p = IntArray(2)
        getLocationInWindow(p)
        return Rect(p[0], p[1], p[0] + width, p[1] + height)
    }

    private fun layout(root: View, w: Int, h: Int) {
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)
        repeat(3) {
            root.measure(exact(w), exact(h))
            root.layout(0, 0, w, h)
            root.viewTreeObserver.dispatchOnPreDraw()
        }
    }

    @Test fun flash() = entry(360, 720, false, 1f, "deepseek-flash")
    @Test @Config(qualifiers = "w320dp-h568dp-hdpi")
    fun longModel() = entry(320, 568, true, 1.6f, "model-" + "x".repeat(120))
    @Test @Config(qualifiers = "w411dp-h820dp-xhdpi")
    fun shortModel() = entry(411, 820, false, 1.6f, "a")

    private fun entry(w: Int, h: Int, dark: Boolean, scale: Float, model: String) {
        val app = RuntimeEnvironment.getApplication()
        val prefs = NavigationPreferences(app)
        val saved = prefs.load()
        val store = AiSettingsStore(app)
        val profile = store.save(null, "Test", AiApiProtocol.OPENAI_CHAT, AiPolicy.DEFAULT_BASE_URL, model, "")
        store.select(profile.id, model)
        val res = app.resources
        val original = Configuration(res.configuration)
        @Suppress("DEPRECATION")
        res.updateConfiguration(Configuration(original).apply { fontScale = scale }, res.displayMetrics)
        prefs.save(NavigationConfig(startTab = RexMeeDestinations.SOURCES,
            theme = if (dark) RexMeeThemeMode.DARK else RexMeeThemeMode.LIGHT))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val host = controller.get()
            val root = host.window.decorView
            val shell = requireNotNull(host.findViewById<ViewGroup>(android.R.id.content)).getChildAt(0)
            fun dp(n: Int) = host.rexDp(n.toFloat()).roundToInt()
            fun resize() = layout(root, dp(w), dp(h))
            fun keyboard(height: Int) {
                shell.dispatchApplyWindowInsets(WindowInsets.Builder()
                    .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, dp(height)))
                    .setVisible(WindowInsets.Type.ime(), height > 0).build())
                resize()
            }
            resize()
            assertTrue(root.tree().single { it.contentDescription == "AI，切换页面" }.performClick())
            keyboard(0)
            val nav = root.tree().filter { it.contentDescription?.endsWith("，切换页面") == true }
                .flatMap { it.tree() }.filterIsInstance<TextView>()
            assertEquals(4,nav.size)
            nav.forEach { it.assertTextPixels() }
            val composer = root.tree().filterIsInstance<AiComposer>().single()
            val editor = composer.tree().filterIsInstance<EditText>().single()
            val label = composer.tree().filterIsInstance<TextView>().single { it.text.toString() == model }
            val target = label.parent as View
            val send = composer.tree().single { it.contentDescription == "发送" } as ViewGroup
            val disk = send.getChildAt(0)
            val tabs = root.tree().single { it.contentDescription == "AI，当前页面" }.parent as View
            fun checkBounds(expanded: Boolean) {
                assertEquals(dp(4), composer.paddingTop)
                assertEquals(dp(w) - 2 * dp(16), composer.width)
                assertEquals(dp(48), send.width)
                assertEquals(dp(48), send.height)
                assertEquals(dp(36), disk.width)
                assertEquals(dp(36), disk.height)
                assertTrue(editor.height >= dp(48))
                assertFalse(Rect.intersects(editor.box(), send.box()))
                assertTrue(composer.box().contains(send.box()))
                assertEquals(expanded, target.isShown)
                assertEquals(if (expanded) 4 else 1, editor.maxLines)
                assertEquals(!expanded, (composer.background as DiffuseDrawable).face?.capsule)
                if (!expanded) {
                    assertEquals(dp(12), tabs.box().top - composer.box().bottom)
                    assertEquals(dp(52), editor.paddingRight + send.width)
                    return
                }
                assertTrue(target.width >= dp(48) && target.height >= dp(48))
                assertTrue(target.box().contains(label.box()))
                assertTrue(composer.box().contains(target.box()))
                assertTrue(editor.box().bottom <= target.box().top)
                assertTrue(target.box().right + dp(8) <= send.box().left)
                assertTrue(abs(label.box().exactCenterY() - disk.box().exactCenterY()) <= 1f)
                assertEquals(1, label.lineCount)
                val ink = label.assertTextPixels()
                val centerY = (label.compoundPaddingTop + label.height - label.compoundPaddingBottom) / 2f
                assertTrue("actual model ink center: $ink",abs(ink.exactCenterY()-centerY)<=2f)
                if (model.length <= 100) {
                    val centerX = (label.compoundPaddingLeft + label.width - label.compoundPaddingRight) / 2f
                    assertTrue("actual model ink center: $ink",abs(ink.exactCenterX()-centerX)<=2f)
                }
                assertEquals(TextUtils.TruncateAt.END, label.ellipsize)
                assertEquals(model.length > 100, label.layout.getEllipsisCount(0) > 0)
                assertEquals(dp(12), label.paddingLeft)
                assertEquals(label.paddingLeft, label.paddingRight)
                assertEquals(host.rexDp(7f).toInt(), label.paddingTop)
                assertEquals(label.paddingTop, label.paddingBottom)
                assertEquals(label.layout.height + 2 * label.paddingTop, label.height)
                if (scale == 1f) assertTrue(label.height < dp(48))
            }
            checkBounds(false)
            assertTrue(editor.requestFocus())
            resize()
            checkBounds(true)
            val emptyHeight = composer.height
            keyboard(190)
            assertEquals(dp(12), ((composer.parent as View).parent as View).box().bottom - dp(190) - composer.box().bottom)
            val draft = "one\ntwo\nthree\nfour\nfive"
            editor.setText(draft)
            editor.setSelection(2)
            resize()
            assertTrue(composer.height > emptyHeight)
            assertTrue(editor.hasFocus())
            checkBounds(true)
            for (control in listOf(target, send)) {
                val painted = if (control === target) label else disk
                val bg = painted.background as DiffuseDrawable
                val idle = bg.active
                control.isPressed = true
                resize()
                assertNotEquals(idle, bg.active)
                checkBounds(true)
                control.isPressed = false
            }
            keyboard(0)
            checkBounds(false)
            assertFalse(editor.hasFocus())
            assertEquals(draft, editor.text.toString())
            assertEquals(2, editor.selectionStart)
            assertTrue(editor.requestFocus())
            resize()
            checkBounds(true)
            assertTrue(target.performClick())
            assertTrue(requireNotNull(ShadowDialog.getLatestDialog()).isShowing)
            ShadowDialog.getLatestDialog()!!.dismiss()
        } finally {
            controller.pause().stop().destroy()
            prefs.save(saved)
            store.remove(profile.id)
            @Suppress("DEPRECATION")
            res.updateConfiguration(original, res.displayMetrics)
        }
    }

    @Test fun semanticSendAndStopRetainTheirRealActionAndOrdinaryModel() {
        val host=Robolectric.buildActivity(Activity::class.java).setup().get()
        for(dark in listOf(false,true))for(busy in listOf(false,true)){
            val colors=RexMeeColors.forDark(dark)
            val composer=AiComposer(host,colors,"model","",busy,{},{},{})
            host.setContentView(composer,ViewGroup.LayoutParams(-1,-2))
            val action=composer.tree().single{it.contentDescription == if(busy) "停止" else "发送"}
            val surface=action.tree().firstNotNullOf{it.background as? DiffuseDrawable}
            assertEquals(if(busy && !dark) colors.stopField() else colors.primaryActionField(),surface.field)
            assertEquals(!dark,surface.semanticStatus)
            assertTrue(SurfaceInk.limits(surface.field).contrast(surface.field.ink)>=4.5)
            val model=composer.tree().filterIsInstance<TextView>().first{it.text.toString()=="model"}
            val ordinary=model.background as DiffuseDrawable
            assertNull(ordinary.field.semanticBase)
            assertFalse((composer.background as DiffuseDrawable).field.pageComposite)
        }
    }

    @Test fun hitTargetsRouteBlankDraftModelSendAndStop() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val host = controller.get()
        try {
            for (busy in listOf(false, true)) {
                var models = 0
                val submissions = mutableListOf<String>()
                var draft = ""
                val composer = AiComposer(host, RexMeeColors.forDark(busy), "a", "", busy,
                    { draft = it }, { models++ }, { submissions.add(it) })
                host.setContentView(composer, ViewGroup.LayoutParams(-1, -2))
                val editor = composer.tree().filterIsInstance<EditText>().single()
                val action = composer.tree().single { it.contentDescription == (if (busy) "停止" else "发送") }
                fun tap(v: View) {
                    layout(host.window.decorView, 360, 720)
                    val x = (v.box().centerX() - composer.box().left).toFloat()
                    val y = (v.box().top - composer.box().top) + 1f
                    for (event in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val e = MotionEvent.obtain(0, 10, event, x, y, 0)
                        try { assertTrue(composer.dispatchTouchEvent(e)) } finally { e.recycle() }
                    }
                    shadowOf(Looper.getMainLooper()).idle()
                }
                assertEquals(!busy, editor.isEnabled)
                tap(action)
                if (busy) {
                    assertEquals(listOf(""), submissions)
                } else {
                    assertTrue(submissions.isEmpty())
                    assertTrue(editor.requestFocus())
                    editor.setText("hello")
                    assertEquals("hello", draft)
                    tap(composer.tree().single { it.contentDescription == "a" })
                    assertEquals(1, models)
                    assertTrue(submissions.isEmpty())
                    tap(action)
                    assertEquals(listOf("hello"), submissions)
                    assertTrue(composer.collapse())
                    assertFalse(composer.collapse())
                }
            }
        } finally { controller.pause().stop().destroy() }
    }
}
