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
                ui.action(label) {})) {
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
}
