package com.rexmee.app.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w320dp-h568dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChoiceRenderingTest {
    private fun bitmap(view: View): Bitmap = Bitmap.createBitmap(view.width, view.height,
        Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }

    private data class Ink(val bounds: Rect, val pixels: Int)
    private fun ink(image: Bitmap): Ink {
        var left = image.width; var top = image.height
        var right = -1; var bottom = -1; var count = 0
        for (y in 0 until image.height) for (x in 0 until image.width) {
            if (Color.alpha(image.getPixel(x,y)) > 48) {
                left = minOf(left,x); right = maxOf(right,x)
                top = minOf(top,y); bottom = maxOf(bottom,y); count++
            }
        }
        assertTrue("choice must paint real foreground", count > 0)
        return Ink(Rect(left,top,right+1,bottom+1),count)
    }

    @Test fun mdpiAllNativeStatesAndSlots() = verify()
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun denseAllNativeStatesAndSlots() = verify()

    private fun verify() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val density = host.resources.displayMetrics.density
        @Suppress("DEPRECATION")
        host.resources.updateConfiguration(android.content.res.Configuration(host.resources.configuration).apply {
            fontScale = 1.6f
        }, host.resources.displayMetrics)
        for (dark in listOf(false,true)) {
            host.setTheme(if (dark) com.rexmee.app.R.style.RexMeeThemeDark else com.rexmee.app.R.style.RexMeeThemeLight)
            val colors = RexMeeColors.forDark(dark)
            val root = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
            host.setContentView(root)
            for (multiple in listOf(false,true)) for (checked in listOf(false,true)) for (enabled in listOf(false,true)) {
                val native: CompoundButton = if (multiple) CheckBox(host) else RadioButton(host)
                native.isChecked = checked
                native.isEnabled = enabled
                val tint = if (dark) Color.WHITE else Color.BLACK
                native.buttonTintList = ColorStateList.valueOf(tint)
                native.jumpDrawablesToCurrentState()
                val glyph = requireNotNull(native.buttonDrawable)
                val gw = glyph.intrinsicWidth
                val gh = glyph.intrinsicHeight
                assertTrue(gw > 0 && gh > 0)
                glyph.state = native.drawableState
                glyph.jumpToCurrentState()
                glyph.setBounds(0,0,gw,gh)
                val reference = Bitmap.createBitmap(gw,gh,Bitmap.Config.ARGB_8888)
                glyph.draw(Canvas(reference))
                val expected = ink(reference)

                // Same helper used by complex rows and fixed selection toolbar.
                val indicator = selectionIndicator(host, colors, checked, multiple)
                indicator.isEnabled = enabled
                indicator.tintChoice(tint)
                val holder = FrameLayout(host).apply { addCenteredSelection(indicator) }
                val row = LinearLayout(host).apply {
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding((12*density).roundToIntForChoice(),0,(12*density).roundToIntForChoice(),0)
                    addView(android.widget.TextView(host).apply { text = "多字段长标题" },
                        LinearLayout.LayoutParams(0,-2,1f))
                    addView(holder, LinearLayout.LayoutParams(indicator.selectionSlotWidth(),indicator.selectionSlotHeight()))
                }
                root.addView(row, LinearLayout.LayoutParams(-1,-2))
                val width = (320*density).roundToIntForChoice()
                root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                root.layout(0,0,width,root.measuredHeight)
                indicator.jumpDrawablesToCurrentState()
                assertEquals(checked,indicator.isChecked)
                assertTrue(indicator.width >= maxOf((48*density).roundToIntForChoice()-1,gw))
                assertTrue(indicator.height >= gh)
                val rendered = ink(bitmap(indicator))
                // Compare the actual visible pixel bounds and count with the
                // same native drawable drawn uncropped, not just View size.
                assertEquals(expected.bounds.width(),rendered.bounds.width())
                assertEquals(expected.bounds.height(),rendered.bounds.height())
                assertTrue("native shape must not lose pixels",
                    kotlin.math.abs(expected.pixels-rendered.pixels) <= maxOf(4,expected.pixels/12))
                assertTrue(rendered.bounds.left > 0 && rendered.bounds.right < indicator.width)
                assertTrue("actual visible indicator at trailing edge", indicator.width-rendered.bounds.right <= (3*density).toInt().coerceAtLeast(1))
                val actualCardRight = row.width - (holder.left + indicator.left + rendered.bounds.right)
                assertTrue("physical card edge to native ink must be 12dp", kotlin.math.abs(actualCardRight-(12*density).roundToIntForChoice()) <= (3*density).toInt().coerceAtLeast(1))
                root.removeView(row)

                // Passive indicator inside the actual shared group row: no
                // independent 48dp height stacked beneath card padding.
                val passiveRow = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    isClickable = true
                    addView(android.widget.TextView(host).apply { text = "项目"; textSize = 15f },
                        LinearLayout.LayoutParams(0,-2,1f))
                }
                val passive = passiveRow.addSelectionIndicator(colors, checked, multiple)
                passive.isEnabled = enabled
                passive.tintChoice(tint)
                root.addView(passiveRow, HubWidgets(host, colors).groupRow(passiveRow,0,1,checked,GroupRole.CHOICE))
                root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                root.layout(0,0,width,root.measuredHeight)
                passive.jumpDrawablesToCurrentState()
                val passiveInk = ink(bitmap(passive))
                assertEquals(expected.bounds.width(),passiveInk.bounds.width())
                assertEquals(expected.bounds.height(),passiveInk.bounds.height())
                assertTrue(kotlin.math.abs(expected.pixels-passiveInk.pixels) <= maxOf(4,expected.pixels/12))
                assertTrue(passiveRow.height >= (48*density).toInt())
                assertTrue("large-font row grows only for actual content",
                    passiveRow.height <= maxOf(passiveRow.getChildAt(0).measuredHeight+(24*density).toInt(),
                        (48*density).toInt())+(4*density).toInt())
                root.removeView(passiveRow)

                // Labelled native selection controls use the same end slot.
                val labelled: CompoundButton = if (multiple) CheckBox(host).trailingChoice(colors)
                    else radioChoice(host,colors,"项目",checked)
                labelled.isChecked = checked
                labelled.isEnabled = enabled
                labelled.text = ""
                labelled.tintChoice(tint)
                val size = View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY)
                labelled.measure(size, View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                labelled.layout(0,0,width,labelled.measuredHeight)
                labelled.jumpDrawablesToCurrentState()
                val shape = ink(bitmap(labelled))
                assertEquals(expected.bounds.width(),shape.bounds.width())
                assertEquals(expected.bounds.height(),shape.bounds.height())
                val expectedEnd = width-labelled.paddingRight
                assertTrue("visible right-edge inset", kotlin.math.abs(shape.bounds.right-expectedEnd) <= (3*density).toInt().coerceAtLeast(1))
            }
        }
    }
    @Test fun compactRowsUseContentAndKeepIndependentTarget() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        host.setTheme(com.rexmee.app.R.style.RexMeeThemeLight)
        val ui = HubWidgets(host, RexMeeColors.forDark(false))
        val colors = ui.rowPalette()
        val root = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        host.setContentView(root)
        for (multiple in listOf(false,true)) for (independent in listOf(false,true)) {
            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                isClickable = true
                addView(ui.text("选项",15f), LinearLayout.LayoutParams(0,-2,1f))
            }
            val indicator = if (independent) selectionIndicator(host,colors,true,multiple).apply {
                isClickable = true
                row.addView(this, LinearLayout.LayoutParams(selectionSlotWidth(),selectionSlotHeight()))
            } else row.addSelectionIndicator(colors,true,multiple)
            root.addView(row,ui.groupRow(row,0,1,role=GroupRole.CHOICE))
            root.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            root.layout(0,0,320,root.measuredHeight)
            assertTrue("normal single-line row must not be 72dp: ${row.height}", row.height in 48..54)
            if (independent) assertTrue(indicator.height >= 48 && indicator.width >= 48)
            assertTrue(indicator.isChecked)
            // Multiline labels are not constrained by a fixed row height.
            (row.getChildAt(0) as android.widget.TextView).text = "第一行\n第二行\n第三行"
            root.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            root.layout(0,0,320,root.measuredHeight)
            assertTrue(row.height >= row.getChildAt(0).height + 24)
            root.removeView(row)
        }
        val labelled = radioChoice(host,colors,"浅色",true)
        root.addView(labelled,ui.groupRow(labelled,0,1,true,GroupRole.CHOICE))
        root.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        root.layout(0,0,320,root.measuredHeight)
        assertTrue("labelled single-line row must be content-driven: ${labelled.height}", labelled.height in 48..54)
    }

    @Test fun exteriorThemeOptionsUseCompactSharedRowsAndKeepSelection() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        host.setTheme(com.rexmee.app.R.style.RexMeeThemeLight)
        var picked = -1
        val dialog = requireNotNull(RexMeeDialogs.options(host,"外观主题",
            arrayOf("跟随系统","浅色","深色"),0) { picked=it })
        fun views(view: View): Sequence<View> = sequence {
            yield(view)
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount)
                yieldAll(views(view.getChildAt(i)))
        }
        val decor = dialog.window!!.decorView
        val rows = listOf("跟随系统","浅色","深色").map { title ->
            views(decor).filterIsInstance<android.widget.TextView>()
                .single { it.text.toString() == title }.parent as LinearLayout
        }
        for ((index,row) in rows.withIndex()) {
            row.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            row.layout(0,0,320,row.measuredHeight)
            assertTrue("theme row ${row.height}dp",row.height in 48..54)
            val radio = views(row).filterIsInstance<RadioButton>().single()
            assertEquals(index == 0,radio.isChecked)
        }
        rows[1].performClick()
        assertEquals(1,picked)
        assertFalse(dialog.isShowing)
    }

    private fun Float.roundToIntForChoice() = kotlin.math.round(this).toInt()
}
