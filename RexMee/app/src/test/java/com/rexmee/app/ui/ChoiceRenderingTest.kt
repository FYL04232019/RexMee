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
    private fun Float.roundToIntForChoice() = kotlin.math.round(this).toInt()
}
