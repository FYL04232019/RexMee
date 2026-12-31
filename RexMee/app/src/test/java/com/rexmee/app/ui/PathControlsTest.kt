package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.rexmee.app.core.ExecutionStage
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=android.app.Application::class,qualifiers="w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PathControlsTest {
    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()
    private fun View.fit(width: Int) {
        measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        layout(0,0,width,measuredHeight)
    }
    private fun View.pixels() = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    @Test fun realHeaderUsesVisibleInkAndKeepsTouchArea() {
        val host = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val chrome = host.javaClass.getDeclaredMethod("showOrganizeSelectionChrome",
            Boolean::class.javaPrimitiveType,Int::class.javaPrimitiveType,Boolean::class.javaPrimitiveType,String::class.java)
            .apply { isAccessible = true }
        val res = host.resources
        val init = android.content.res.Configuration(res.configuration)
        for (scale in listOf(1f,1.6f)) {
            @Suppress("DEPRECATION")
            res.updateConfiguration(android.content.res.Configuration(init).apply { fontScale = scale },res.displayMetrics)
            for (checked in listOf(false,true)) {
                chrome.invoke(host,true,8,checked,"Media")
                val views = host.window.decorView.tree()
                val exit = views.single { it.contentDescription=="退出多选" }
                val header = exit.parent as LinearLayout
                val title = header.getChildAt(1) as TextView
                val pill = header.tree().filterIsInstance<LinearLayout>().single { it.contentDescription?.endsWith("全选当前目录")==true }
                val mark = pill.getChildAt(1) as CompoundButton
                val caption = pill.getChildAt(0) as TextView
                title.textSize = 21f
                header.fit(host.rexDp(320f).toInt())
                assertTrue(exit.right < title.left && title.right < (pill.parent as View).left)
                assertTrue(pill.width >= host.rexDp(48f))
                assertTrue(pill.height >= host.rexDp(64f))
                assertEquals(exit.height,title.height)
                assertEquals(title.height,pill.height)
                // The narrow header can require two full title lines even at
                // default font scale. Grow only for actual text/drawable content.
                val required = maxOf(host.rexDp(64f).toInt(),
                    title.layout.height + title.compoundPaddingTop + title.compoundPaddingBottom,
                    caption.layout.height + caption.compoundPaddingTop + caption.compoundPaddingBottom,
                    mark.height)
                assertEquals(required,pill.height)
                assertTrue(mark.width >= host.rexDp(24f) && mark.isChecked == checked)
                assertTrue(abs(exit.top + exit.bottom - title.top - title.bottom) <= 2)
                for (v in listOf(title,caption)) {
                    assertEquals(v.text.length,v.layout.getLineEnd(v.lineCount-1))
                    assertEquals(0,v.layout.getEllipsisCount(v.lineCount-1))
                    assertTrue(v.height >= v.layout.height)
                }
                fun ink(v: View): IntRange {
                    v.jumpDrawablesToCurrentState()
                    val b = v.pixels()
                    val columns = (0 until b.width).filter { x ->
                        (0 until b.height).any { y -> Color.alpha(b.getPixel(x,y)) > 16 }
                    }
                    return v.left + columns.first()..v.left + columns.last()
                }
                val text = ink(caption)
                val icon = ink(mark)
                for (distance in listOf(text.first,icon.first-text.last-1,pill.width-icon.last-1))
                    assertEquals("scale=$scale checked=$checked",host.rexDp(12f).toDouble(),distance.toDouble(),2.0)
                assertTrue(icon.first > mark.left && icon.last < mark.right-1)
                assertTrue(pill.performClick())
            }
        }
        chrome.invoke(host,false,0,false,"Media")
        @Suppress("DEPRECATION")
        res.updateConfiguration(init,res.displayMetrics)
        host.finish()
    }

    @Test fun renderedProgressAndActionHaveDistinctAccessibleFields() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val task = ExecutionProgress(host,"预览中",ExecutionStage("正在处理")) {}
        val card = ShadowDialog.getShownDialogs().single { it.isShowing }.window!!.decorView.tree()
            .filterIsInstance<FlowStatusCard>().single()
        card.fit(host.rexDp(288f).toInt())
        val bar = card.tree().filterIsInstance<ProgressBar>().single()
        assertEquals(host.rexDp(4f).toInt(),bar.height)
        val moving = bar.indeterminateDrawable as MovingTrack
        fun frame(level: Int): Bitmap {
            moving.level = level
            return Bitmap.createBitmap(bar.width,bar.height,Bitmap.Config.ARGB_8888).also { moving.draw(Canvas(it)) }
        }
        val start = frame(0)
        val end = frame(5000)
        assertFalse(start.sameAs(end))
        task.update(ExecutionStage("下载",completed=1,denominator=4))
        val measured = bar.pixels()
        for (b in listOf(start,end,measured)) {
            assertTrue(Color.alpha(b.getPixel(0,0)) < 128)
            assertTrue(Color.alpha(b.getPixel(b.width-1,b.height-1)) < 128)
            for (y in 0 until b.height) {
                for (x in listOf(b.width/8,b.width/2)) assertEquals(255,Color.alpha(b.getPixel(x,y)))
            }
        }
        val palette = RexMeeDialogs.palette(host)
        val ink = palette.flowInk()
        val rail = if (palette.darkTheme) 0xFF092951.toInt() else 0xFF4C6277.toInt()
        assertEquals(ink,measured.getPixel(bar.width/8,bar.height/2))
        assertEquals(rail,measured.getPixel(bar.width/2,bar.height/2))
        assertTrue(measured.getPixel(bar.width/4-1,0) != ink)
        val stop = card.tree().filterIsInstance<TextView>().single { it.text=="停止" }
        val blue = (card.background as DiffuseDrawable).active
        val stopField = (stop.background as DiffuseDrawable).field
        assertEquals(palette.stopField(),stopField)
        assertEquals(ink,stop.currentTextColor)
        for (state in 0..3) {
            val warm = stopField.state(state)
            assertTrue(warm.pixels().all { GroupColorPool.contrast(it,ink) >= 4.5 })
            assertTrue(warm.pixels().all { Color.red(it) > Color.blue(it) })
            assertTrue(blue.pixels().all { Color.blue(it) > Color.red(it) })
            if (!palette.darkTheme) {
                assertTrue(RenderedColorPolicy.diameter(warm.pixels()) <= RenderedColorPolicy.SEMANTIC_MAX_DISTANCE)
                assertTrue(warm.pixels().all {
                    val tone = PerceptualTone.tone(it)
                    tone.l in 75.0..80.0 && tone.c in 35.0..50.0
                })
            }
        }
        assertTrue(blue.pixels().all { GroupColorPool.contrast(it,ink) >= 3.0 })
        assertTrue(blue.pixels().all { GroupColorPool.contrast(it,rail) >= 3.0 } || palette.darkTheme)
        assertTrue(GroupColorPool.contrast(ink,rail) >= 3.0)
        task.close()
    }
}
