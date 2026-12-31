package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=android.app.Application::class,qualifiers="w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VisualAlignmentTest {
    private fun View.fit(width: Int, height: Int? = null) {
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height ?: 0,
                if (height == null) View.MeasureSpec.UNSPECIFIED else View.MeasureSpec.EXACTLY))
        layout(0,0,width,measuredHeight)
    }
    private fun TextView.ink(): Rect {
        val old = background
        background = null
        val bitmap = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
        background = old
        val r = Rect(width,height,0,0)
        for (y in 0 until height) for (x in 0 until width) if (Color.alpha(bitmap.getPixel(x,y)) > 32) {
            r.left = minOf(r.left,x); r.top = minOf(r.top,y)
            r.right = maxOf(r.right,x+1); r.bottom = maxOf(r.bottom,y+1)
        }
        assertFalse("Missing ink: ${text}",r.isEmpty)
        return r
    }

    @Test fun sharedTextFactoriesAndActionGroupAlignVisibleInk() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val palette = RexMeeColors.forDark(false)
        val ui = HubWidgets(activity,palette)
        fun px(value: Float) = activity.rexDp(value).toInt()
        for (label in listOf("deepseek-flash","gy 3.7", "选择海报与背景图", "TMDB 4.5")) {
            for (v in listOf(ui.text(label,14f), SearchWidgets(activity,palette).text(label,14f),
                ui.action(label, ActionRole.ORDINARY) {})) {
                v.gravity = Gravity.CENTER
                v.setTextColor(Color.BLACK)
                v.setPadding(px(12f),0,px(12f),0)
                v.fit(px(260f),px(48f))
                val ink = v.ink()
                assertTrue("vertical ${v.text}: $ink",abs(ink.exactCenterY()-v.height/2f)<=2f)
                assertTrue("horizontal ${v.text}: $ink",abs(ink.exactCenterX()-v.width/2f)<=2f)
            }
        }
        val host = LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }
        val row = ui.text("选择海报与背景图（各最多15张）",14f,true).apply { isClickable=true }
        ui.group(host,listOf(row),GroupRole.ACTION)
        host.fit(px(300f))
        val ink = row.ink()
        assertTrue(abs(ink.exactCenterY()-row.height/2f)<=2f)
        assertTrue(ink.left < row.width/4)
        assertTrue(row.isClickable)
    }

    @Test fun nativeSingleLinesPathsHintsAndMixedScriptsKeepTheirViewport() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        activity.setContentView(root)
        fun layout() {
            root.fit(640)
            root.viewTreeObserver.dispatchOnPreDraw()
        }
        for (dark in listOf(false,true)) {
            val colors = RexMeeColors.forDark(dark)
            val ui = HubWidgets(activity,colors)
            val bar = RexMeePathBar(activity,colors)
            root.addView(bar)
            bar.showPath(listOf("Media","电影","مسار 2026")) {}
            layout()
            val segments = (bar.getChildAt(0) as android.widget.HorizontalScrollView).getChildAt(0) as LinearLayout
            for (i in 0 until segments.childCount) (segments.getChildAt(i) as TextView).assertTextPixels()
            root.removeAllViews()
            for (scale in listOf(1f,1.6f)) {
                val label = RexMeeTextView(activity).apply {
                    gravity = Gravity.CENTER
                    textSize = 14 * scale
                    setPadding(16,8,12,8)
                    setTextColor(colors.text)
                    setHintTextColor(colors.secondaryText)
                    isSingleLine = true
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
                root.addView(label,LinearLayout.LayoutParams(320,128))
                for (value in listOf("模型 Gy","本周热门","مرحبا 2026","ABC אבג","长标题".repeat(40))) {
                    label.text = value
                    layout()
                    val visible = label.assertTextPixels()
                    if (value == "模型 Gy" || value == "本周热门") {
                        val cy = (label.compoundPaddingTop + label.height - label.compoundPaddingBottom) / 2f
                        val cx = (label.compoundPaddingLeft + label.width - label.compoundPaddingRight) / 2f
                        assertTrue("actual vertical ink: $value $visible",abs(visible.exactCenterY()-cy)<=2f)
                        assertTrue("actual horizontal ink: $value $visible",abs(visible.exactCenterX()-cx)<=2f)
                    }
                    assertTrue(visible.top > 0 && visible.bottom < label.height)
                    assertTrue(visible.left >= 0 && visible.right <= label.width)
                }
                label.text = ""
                label.hint = "提示"
                layout()
                label.assertTextPixels()
                label.hint = ""
                layout()
                assertEquals(0f to 0f, VisualAlignment.correction(label))
                label.isSingleLine = false
                label.text = android.text.SpannableString("重音 é").apply {
                    setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD),0,2,0)
                }
                layout()
                label.assertTextPixels()
                assertEquals(0f to 0f,VisualAlignment.correction(label))
                label.text = "abc"
                label.isAllCaps = true
                layout()
                label.assertTextPixels()
                assertEquals(0f to 0f,VisualAlignment.correction(label))
                label.isAllCaps = false
                label.setTextIsSelectable(true)
                layout()
                label.assertTextPixels()
                assertEquals(0f to 0f,VisualAlignment.correction(label))
                root.removeAllViews()
                val check = android.widget.CheckBox(activity).trailingChoice(colors).apply {
                    text = "跳过此作品"
                    textSize = 14 * scale
                }
                ui.group(root,listOf(check),GroupRole.CHOICE)
                for (state in listOf(true,false)) {
                    check.isChecked = state
                    layout()
                    check.assertTextPixels()
                }
                root.removeAllViews()
            }
        }
    }
}
