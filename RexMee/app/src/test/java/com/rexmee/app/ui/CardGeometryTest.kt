package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h568dp-mdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardGeometryTest {
    @Test fun groupCardInsetsAndTextSpacing() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val colors = RexMeeColors.forDark(false)
        val ui = HubWidgets(host,colors)
        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(4,5,4,5)
        }
        val artwork = RexMeeArtworkView(host)
        row.addView(artwork,LinearLayout.LayoutParams(72,104))
        val text = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10,0,0,0)
            addView(TextView(host).apply { this.text = "非常长的电影名称"; setPadding(0,3,0,0) })
            addView(TextView(host).apply { this.text = "文件全名不能删减" })
        }
        row.addView(text,LinearLayout.LayoutParams(0,-2,1f))
        val check = row.addSelectionIndicator(colors,true)
        val parent = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        parent.addView(row,ui.groupRow(row,0,1,role=GroupRole.CHOICE))
        parent.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        parent.layout(0,0,320,parent.measuredHeight)
        assertEquals(12,row.paddingLeft)
        assertEquals(11,row.paddingRight)
        assertEquals(12,artwork.top)
        assertEquals(12,row.height-artwork.bottom)
        assertEquals(12,(text.layoutParams as LinearLayout.LayoutParams).topMargin)
        assertEquals(12,(text.layoutParams as LinearLayout.LayoutParams).bottomMargin)
        assertEquals(12,text.left-artwork.right)
        assertEquals(0,text.paddingLeft)
        assertEquals(4,(text.getChildAt(1).layoutParams as LinearLayout.LayoutParams).topMargin)
        assertTrue(check.width <= 26 && check.height >= check.compoundDrawables[2].intrinsicHeight)
        assertTrue(row.height >= 48)
        assertEquals(12,row.width-(check.parent as View).right+1)
        assertTrue(check.isChecked)
    }

    @Test fun artworkRoundClipsActualFitCenterAndCrop() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val sample = Bitmap.createBitmap(120,60,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        for (scale in listOf(ImageView.ScaleType.FIT_CENTER,ImageView.ScaleType.CENTER_CROP)) {
            val view = RexMeeArtworkView(host).apply { scaleType=scale; setImageBitmap(sample) }
            val spec = View.MeasureSpec.makeMeasureSpec(120,View.MeasureSpec.EXACTLY)
            view.measure(spec,spec)
            view.layout(0,0,120,120)
            val bounds = view.visibleArtworkBounds()
            assertEquals(0f,bounds.left,.01f)
            assertEquals(if (scale==ImageView.ScaleType.FIT_CENTER) 30f else 0f,bounds.top,.01f)
            val rendered = Bitmap.createBitmap(120,120,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(rendered))
            val y = bounds.top.toInt()
            assertEquals(0,Color.alpha(rendered.getPixel(0,y)))
            assertEquals(Color.RED,rendered.getPixel(60,y+8))
            assertEquals(Color.RED,rendered.getPixel(8,y+8))
        }
    }

    @Test fun foldUsesOneIconAndPreservesRealVisibility() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val colors = RexMeeColors.forDark(false)
        val ui = HubWidgets(host,colors)
        val details = TextView(host).apply { text="完整路径" }
        val shell = ui.collapsible("查看完整详情",details)
        val header = shell.getChildAt(0) as LinearLayout
        val icon = header.getChildAt(1) as OpticalFoldIndicator
        assertEquals(90f,icon.foldAngle,.01f)
        assertEquals(View.GONE,details.visibility)
        assertTrue(icon.layoutParams.width < 24)
        header.performClick()
        assertEquals(-90f,icon.foldAngle,.01f)
        assertEquals(View.VISIBLE,details.visibility)
        assertTrue(header.contentDescription.toString().contains("已展开"))
        header.performClick()
        assertEquals(View.GONE,details.visibility)
    }
}
