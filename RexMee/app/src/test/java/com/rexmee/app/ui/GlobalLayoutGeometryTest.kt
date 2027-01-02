package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Render the native glyph independently of the label, using the actual
 * installed drawable and real viewport. No nominal drawable box assertions. */
internal fun CheckBox.choicePixels(): Rect {
    val colors = textColors
    val bitmap = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
    val bounds = Rect()
    try {
        setTextColor(Color.TRANSPARENT)
        jumpDrawablesToCurrentState()
        draw(Canvas(bitmap))
        for (y in 0 until height) for (x in 0 until width)
            if (Color.alpha(bitmap.getPixel(x,y)) > 48) bounds.union(x,y,x+1,y+1)
    } finally {
        setTextColor(colors)
        bitmap.recycle()
    }
    assertTrue("native checkbox ink missing",bounds.width() > 1 && bounds.height() > 1)
    return bounds
}

internal fun assertCompactHeaderInk(check: CheckBox) {
    val text = check.assertTextPixels()
    val glyph = check.choicePixels()
    val gap = CardGeometry.px(check.context,CardGeometry.COMPONENT_DP)
    val tolerance = CardGeometry.px(check.context,4)
    assertTrue("全选 visible text to checkbox gap ${glyph.left-text.right}",
        kotlin.math.abs(glyph.left-text.right-gap) <= tolerance)
    assertTrue(kotlin.math.abs(glyph.exactCenterY()-text.exactCenterY()) <= tolerance)
    assertTrue(check.width >= CardGeometry.px(check.context,48))
    assertTrue(check.height >= CardGeometry.px(check.context,48))
}

internal fun assertPanelEdges(decor: ViewGroup, heading: View, body: View, positive: View) {
    fun bounds(view: View): Rect = Rect(0,0,view.width,view.height).also {
        decor.offsetDescendantRectToMyCoords(view,it)
    }
    val h=bounds(heading)
    val b=bounds(body)
    val a=bounds(positive)
    val tolerance = CardGeometry.px(heading.context,1)
    assertTrue("header/body left ${h.left}/${b.left}", kotlin.math.abs(h.left-b.left)<=tolerance)
    assertTrue("header/body right ${h.right}/${b.right}", kotlin.math.abs(h.right-b.right)<=tolerance)
    assertTrue("footer right ${a.right}/${h.right}", kotlin.math.abs(a.right-h.right)<=tolerance)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h568dp-mdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlobalLayoutGeometryTest {
    private fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(n,View.MeasureSpec.EXACTLY)
    private val natural = View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED)
    private fun layout(view: View,w: Int) {
        view.measure(exact(w),natural)
        view.layout(0,0,w,view.measuredHeight)
    }

    @Test fun realReviewAndInformationRowsKeepCompactInkAndTouch() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (dark in listOf(false,true)) {
            val palette = RexMeeColors.forDark(dark)
            host.setTheme(if (dark) com.rexmee.app.R.style.RexMeeThemeDark else com.rexmee.app.R.style.RexMeeThemeLight)
            val ui = HubWidgets(host,palette)
            val card = FlowStatusCard(host,palette,"整理审核",FlowTone.PREVIEW,"已选 1 项 · 7 步 · 跳过 0 项")
            val all = card.selectAll()
            val back = card.backButton {}.apply { visibility = View.VISIBLE }
            val body = ui.column()
            val choice = CheckBox(host).trailingChoice(palette).apply {
                isChecked = true
                contentDescription = "选择正片"
            }
            ui.businessFile(body,"过往人生.mp4","原始正片.mp4","重命名",selection=choice)
            val asset = CheckBox(host).trailingChoice(palette).apply {
                isChecked = true
                contentDescription = "选择海报"
            }
            ui.businessAssets(body,listOf(BusinessAssetRow("海报","poster.jpg","补齐",control=asset)))
            // Check the actual native drawing and natural height of both kinds
            // of business information rows before mounting the alert.
            layout(body,296)
            for (control in listOf(choice,asset)) {
                val row = control.parent as LinearLayout
                assertTrue("row inflated to ${row.height}",row.height in 48..54)
                val glyph = control.choicePixels()
                assertTrue(kotlin.math.abs(row.width-control.left-glyph.right-12) <= 2)
                assertTrue(kotlin.math.abs(control.top+glyph.exactCenterY()-row.height/2f)<=2)
            }
            val alert = RexMeeAlertBuilder(host,FlowTone.PREVIEW,
                AlertActions(positive=ActionRole.PRIMARY,negative=ActionRole.SECONDARY))
                .setCustomTitle(flowHeading(host,card)).setView(body)
                .setNegativeButton("取消",null).setPositiveButton("确认整理",null).show()
            try {
                val decor = alert.window!!.decorView as ViewGroup
                repeat(3) {
                    decor.measure(exact(320),exact(568))
                    decor.layout(0,0,320,568)
                    decor.viewTreeObserver.dispatchOnPreDraw()
                }
                assertPanelEdges(decor,card,choice.parent as View,alert.getButton(AlertDialog.BUTTON_POSITIVE))
                fun bounds(view: View): Rect = Rect(0,0,view.width,view.height).also {
                    decor.offsetDescendantRectToMyCoords(view,it)
                }
                assertTrue("title to body actual visible gap",
                    kotlin.math.abs(bounds(choice.parent as View).top-bounds(card).bottom-12)<=1)
                assertTrue("body to footer actual visible gap",
                    kotlin.math.abs(bounds(alert.getButton(AlertDialog.BUTTON_POSITIVE)).top-
                        bounds(asset.parent as View).bottom-12)<=1)

                // Run the touch against controls mounted in the real dialog;
                // Android posts performClick from ACTION_UP to the UI looper.
                for (control in listOf(choice,asset)) {
                    val row = control.parent as LinearLayout
                    // At the very right of the row, beyond the visible 18dp ink,
                    // the same native checkbox must receive the 48dp touch target.
                    val now = android.os.SystemClock.uptimeMillis()
                    for (event in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
                        val e = MotionEvent.obtain(now,now,event,row.width-2f,row.height/2f,0)
                        try { assertTrue(row.dispatchTouchEvent(e)) } finally { e.recycle() }
                    }
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                    assertFalse("expanded target must toggle the mounted native checkbox",control.isChecked)
                    control.performClick()
                    assertTrue(control.isChecked)
                }
                for (state in ReviewChoice.entries) {
                    all.showChoice(state)
                    layout(card,296)
                    assertCompactHeaderInk(all)
                    assertEquals(state == ReviewChoice.ALL,all.isChecked)
                    assertEquals(state == ReviewChoice.PARTIAL,all.isActivated)
                }
                assertTrue(back.width > 0)
            } finally {
                alert.dismiss()
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            }
        }
    }

    @Test fun largerFontKeepsHeaderAndStackedAssetReadable() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val res = host.resources
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(res.configuration).apply { fontScale=1.6f },res.displayMetrics)
        val palette = RexMeeColors.forDark(false)
        val ui = HubWidgets(host,palette)
        val card = FlowStatusCard(host,palette,"整理审核",FlowTone.PREVIEW,"待确认 0 部 · 已确认 1 项")
        val all = card.selectAll()
        card.backButton {}.visibility=View.VISIBLE
        layout(card,296)
        assertCompactHeaderInk(all)
        val body=ui.column()
        val check=CheckBox(host).trailingChoice(palette).apply { isChecked=true }
        val long="原始名称_"+"very_long_filename.".repeat(10)+"jpg"
        ui.businessAssets(body,listOf(BusinessAssetRow("海报",long,"补齐",control=check)))
        layout(body,296)
        val row=check.parent as InformationColumns
        val value=row.findViewWithTag<TextView>("business_asset_value")
        assertTrue(value.lineCount>2)
        assertEquals(value.text.length,value.layout.getLineEnd(value.lineCount-1))
        assertTrue(value.bottom<=row.height-12)
        assertTrue(check.choicePixels().height()>1)
        assertTrue(check.bottom<=value.top)
    }

    @Test fun invisibleSectionsAndNaturalLongFieldsDoNotDistortRhythm() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ui = HubWidgets(host,RexMeeColors.forDark(false))
        val column = ui.column()
        val hidden = ui.column().apply { visibility = View.GONE }
        ui.addSection(column,hidden)
        ui.businessDirectory(column,"/Media/Movies/"+"很长的电影名".repeat(30),"/原路径","重命名")
        val directory=column.getChildAt(1) as LinearLayout
        ui.addSection(column,View(host).apply { minimumHeight=48; visibility=View.GONE })
        ui.businessParameters(column,listOf(com.rexmee.app.core.MovieNamingReviewParameter("resolution","1080p")))
        val last = column.getChildAt(3)
        layout(column,296)
        assertEquals(0,directory.top)
        assertEquals(12,last.top-directory.bottom)
        val label=directory.getChildAt(1) as LinearLayout
        val value=label.getChildAt(1) as TextView
        assertTrue(value.lineCount>1)
        assertEquals(2,label.top-directory.getChildAt(0).bottom)
        assertEquals(value.text.length,value.layout.getLineEnd(value.lineCount-1))
        column.getChildAt(2).visibility=View.VISIBLE
        layout(column,296)
        assertEquals(12,last.top-column.getChildAt(2).bottom)
    }
}
