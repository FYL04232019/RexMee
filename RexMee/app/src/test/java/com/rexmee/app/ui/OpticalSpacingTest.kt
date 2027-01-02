package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun View.painted(): Rect {
    val bitmap = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
    val bounds = Rect()
    draw(Canvas(bitmap))
    for (y in 0 until height) for (x in 0 until width)
        if (Color.alpha(bitmap.getPixel(x,y)) > 16) bounds.union(x,y,x+1,y+1)
    bitmap.recycle()
    assertFalse("missing symbol",bounds.isEmpty)
    return bounds
}

private fun checkPair(arrow: View, title: TextView) {
    val icon = arrow.painted().apply { offset(arrow.left,arrow.top) }
    val ink = title.assertTextPixels().apply { offset(title.left,title.top) }
    val expected = title.context.rexDp(12f)
    val info = "${title.text} gap=${ink.left-icon.right} expected=$expected $icon $ink " +
        "title=${title.width}x${title.height} top=${title.top} paint=${OpticalSpacing.ink(title)} lines=${title.lineCount} " +
        "scroll=${title.scrollX},${title.scrollY} arrowTop=${arrow.top}"
    assertTrue(info,abs(ink.left-icon.right-expected) <= 1.5f)
    assertTrue(info,abs(ink.exactCenterY()-icon.exactCenterY()) <= 1.5f)
    assertEquals(title.text.length,title.layout.getLineEnd(title.lineCount-1))
}

internal fun FlowStatusCard.checkHeadingPixels(expectBack: Boolean) {
    val title = findViewWithTag<TextView>("flow_status_title")
    val row = title.parent as ViewGroup
    val back = (0 until row.childCount).map(row::getChildAt).filterIsInstance<OpticalFoldIndicator>()
        .singleOrNull { it.visibility == View.VISIBLE }
    assertEquals(expectBack,back != null)
    if (back != null) checkPair(back,title) else title.assertTextPixels()
    findViewWithTag<CheckBox>("work_select_all")?.let { all ->
        assertCompactHeaderInk(all)
        val glyph = all.choicePixels()
        val label = all.assertTextPixels()
        assertTrue("label=$label glyph=$glyph",abs(glyph.left-label.right-context.rexDp(12f)) <= 1.5f)
        assertTrue("title ran into select all",all.left+label.left-title.left-title.assertTextPixels().right >= context.rexDp(12f)-1)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h568dp-mdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OpticalSpacingTest {
    private fun layout(view: View, width: Int) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        view.layout(0,0,width,view.measuredHeight)
    }

    private fun tap(row: View, x: Int, y: Int) {
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now,now,action,x.toFloat(),y.toFloat(),0)
            try { row.dispatchTouchEvent(event) } finally { event.recycle() }
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun narrow() = headings(320,1f)
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun narrowEnlarged() = headings(320,1.6f)
    @Test @Config(qualifiers = "w411dp-h891dp-420dpi")
    fun regularFractional() = headings(411,1.25f)

    private fun headings(dp: Int, scale: Float) {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val res = host.resources
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
            fontScale = scale
        },res.displayMetrics)
        val width = host.rexDp(dp-24f).toInt()
        for (dark in listOf(false,true)) {
            host.setTheme(if (dark) com.rexmee.app.R.style.RexMeeThemeDark else com.rexmee.app.R.style.RexMeeThemeLight)
            val palette = RexMeeColors.forDark(dark)
            val ui = HubWidgets(host,palette)
            val card = FlowStatusCard(host,palette,"预览审核",FlowTone.PREVIEW,"已选 3 项")
            host.setContentView(card,android.widget.FrameLayout.LayoutParams(width,-2))
            var ups = 0
            val back = card.backButton { ups++ }
            val all = card.selectAll()
            for (name in listOf("整理审核","Library 上架","Season 01 · 第 1 集","刮削审核","下架审核")) {
                card.updateTitle(name)
                back.visibility = View.GONE
                layout(card,width)
                card.checkHeadingPixels(false)
                val row = back.parent as ViewGroup
                tap(row,1,row.height/2)
                assertEquals(0,ups)
                back.visibility = View.VISIBLE
                layout(card,width)
                for (state in ReviewChoice.entries) {
                    all.showChoice(state)
                    card.checkHeadingPixels(true)
                }
                val edge = host.rexDp(48f).toInt()
                val y = ((back.top+back.bottom)/2-edge/2).coerceIn(0,row.height-edge)
                tap(row,edge-1,y+1)
                tap(row,1,y+edge-2)
                assertEquals("$name y=$y row=${row.height} back=${back.top}..${back.bottom}",2,ups)
                assertTrue(all.isChecked)
                tap(row,all.right-2,all.top+all.height/2)
                assertFalse(all.isChecked)
                assertEquals("$name y=$y row=${row.height} back=${back.top}..${back.bottom}",2,ups)
                ups = 0
            }
            val backAction = ui.backAction("Library 资源库") { ups++ }
            layout(backAction,width)
            checkPair(backAction.getChildAt(0),backAction.getChildAt(1) as TextView)
            assertTrue(backAction.height >= host.rexDp(48f).toInt())
        }
    }

    @Test fun compactPeersDoNotOverwriteEachOtherOrConsumeOwnerChanges() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val palette = RexMeeColors.forDark(false)
        val ui = HubWidgets(host,palette)
        val row = LinearLayout(host)
        host.setContentView(row,android.widget.FrameLayout.LayoutParams(296,-2))
        var back = 0
        var change = 0
        val arrow = OpticalFoldIndicator(host,palette.text,true)
        row.addView(arrow,arrow.foldIndicatorParams())
        arrow.independentAction(row) { back++ }
        val action = ui.text("调整归属").apply { setOnClickListener { change++ } }
        row.addView(action,LinearLayout.LayoutParams(0,-2,1f))
        val box = CheckBox(host).trailingChoice(palette)
        row.addIndependentChoice(box)
        ui.groupRow(row,0,1)
        layout(row,296)
        fun tapRow(x: Int) = tap(row,x,row.height/2)
        tapRow(47)
        tapRow(row.width-1)
        tapRow(action.right-1)
        assertEquals(1,back)
        assertEquals(1,change)
        assertTrue(box.isChecked)
        arrow.visibility = View.GONE
        layout(row,296)
        tapRow(1)
        tapRow(row.width-48)
        assertFalse(box.isChecked)
        assertEquals(1,back)
        box.isEnabled = false
        tapRow(row.width-1)
        assertFalse(box.isChecked)
        tapRow(row.width/2)
        assertEquals(2,change)
    }

    @Test fun renderedObjectsFoldsStatusAndOrdinaryChoices() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (dark in listOf(false,true)) {
            val palette = RexMeeColors.forDark(dark)
            val ui = HubWidgets(host,palette)
            val card = ui.pluginCard("Media Organizer","1.18.0",true,com.rexmee.app.R.drawable.ms_folder) {}
            layout(card,296)
            val line = card.getChildAt(0) as LinearLayout
            val icon = line.getChildAt(0)
            val column = line.getChildAt(1) as ViewGroup
            val firstPixel = (0 until column.childCount).minOf { i ->
                val label = column.getChildAt(i) as TextView
                label.left+label.assertTextPixels().left
            }
            assertEquals(12f,(column.left+firstPixel-icon.left-icon.painted().right).toFloat(),1.5f)
            val fold = ui.collapsible("版本详情",ui.caption("Library"))
            val header = fold.getChildAt(0) as LinearLayout
            val arrow = header.getChildAt(1)
            repeat(2) {
                layout(fold,296)
                val glyph = arrow.painted()
                assertEquals(12f,(header.width-arrow.left-glyph.right).toFloat(),1.5f)
                assertTrue(header.performClick())
            }
            for (state in TransferFeedbackState.entries) {
                TransferResultOverlay.show(host,palette,state,"测试")
                val status = host.window.decorView.findViewWithTag<ViewGroup>("rexmee_transfer_result_overlay")
                layout(status,180)
                val symbol = status.getChildAt(0)
                val caption = status.getChildAt(1) as TextView
                val gap = caption.top+caption.assertTextPixels().top-symbol.top-symbol.painted().bottom
                assertEquals("feedback $state",12f,gap.toFloat(),1.5f)
            }
            var selected = -1
            val dialog = requireNotNull(RexMeeDialogs.options(host,"普通选项",arrayOf("Media","Library"),0) { selected=it })
            try {
                val decor = dialog.window!!.decorView as ViewGroup
                repeat(3) {
                    decor.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(568,View.MeasureSpec.EXACTLY))
                    decor.layout(0,0,320,568)
                    decor.viewTreeObserver.dispatchOnPreDraw()
                }
                fun find(view: View): View? {
                    if (view.contentDescription=="Library" && view.isClickable) return view
                    if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
                    return null
                }
                val item = find(decor) as LinearLayout
                val mark = item.getChildAt(1)
                val label = item.getChildAt(0) as TextView
                assertTrue(item.height >= 48)
                assertEquals(12f,(item.width-mark.left-mark.painted().right).toFloat(),1.5f)
                assertTrue(mark.left+mark.painted().left-label.left-label.assertTextPixels().right >= 11)
                tap(item,item.width-2,item.height/2)
                assertEquals(1,selected)
            } finally {
                dialog.dismiss()
            }
        }
    }
}
