package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import com.rexmee.app.core.NavigationPolicy
import com.rexmee.app.core.RexMeeDestinations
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
class GlobalComponentsTest {
    @Test fun reorderVisibleKeepsHiddenSlotsAndDefault() {
        val start = NavigationPolicy.toggle(NavigationPolicy.default, RexMeeDestinations.SOURCES, false)
        val moved = NavigationPolicy.moveVisibleTo(start, RexMeeDestinations.AI, 0)
        assertEquals(RexMeeDestinations.AI, moved.visibleOrder.first())
        assertEquals(start.order.indexOf(RexMeeDestinations.SOURCES), moved.order.indexOf(RexMeeDestinations.SOURCES))
        assertEquals(start.visible, moved.visible)
        assertEquals(start.startTab, moved.startTab)
        assertEquals(start, NavigationPolicy.moveVisibleTo(start, RexMeeDestinations.SOURCES, 0))
        assertEquals(start, NavigationPolicy.moveVisibleTo(start, RexMeeDestinations.AI, 99))
    }

    @Test fun nativeChoiceInputPathAndFooterUseSharedSurfaces() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (dark in listOf(false, true)) {
            val colors = RexMeeColors.forDark(dark)
            val ui = HubWidgets(host, colors)
            val root = ui.column().apply {
                background = colors.panel(host, Diffusion.Panel.SHEET, 20f)
            }
            val checked = radioChoice(host, colors, "普通", true)
            val unchecked = radioChoice(host, colors, "保全", false)
            val checkbox = CheckBox(host).trailingChoice(colors).apply { text = "显示"; isChecked = true }
            ui.group(root, listOf(checked, unchecked, checkbox), GroupRole.CHOICE)
            val input = flatTextInput(host, colors).apply { setText("值") }
            ui.addSection(root, input)
            val path = RexMeePathBar(host, colors)
            var clicked = -1
            path.showPath(listOf("Library", "a very long path segment", "current folder"), prefix = "/", navigate = { clicked = it })
            ui.addSection(root, path)
            val ok = ui.action("确认", ActionRole.PRIMARY) {}
            val cancel = ui.action("取消", ActionRole.SECONDARY) {}
            val footer = flowActions(colors, cancel to ActionRole.SECONDARY, ok to ActionRole.PRIMARY)
            ui.addSection(root, footer)
            host.setContentView(root)
            val exact = View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY)
            root.measure(exact, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            root.layout(0,0,320,root.measuredHeight)
            SurfaceInk.reconcile(root, colors)
            assertTrue(checked.isChecked && !unchecked.isChecked)
            assertTrue(checkbox.isChecked)
            for (choice in listOf(checked, unchecked, checkbox)) {
                assertNull(choice.buttonDrawable)
                assertNull(choice.compoundDrawables[0])
                val indicator = requireNotNull(choice.compoundDrawables[2])
                assertTrue(indicator.isStateful)
                assertTrue(choice.compoundPaddingRight >= choice.paddingRight + indicator.intrinsicWidth)
                assertEquals(choice.isChecked, indicator.state.contains(android.R.attr.state_checked))
            }
            val list = root.getChildAt(0) as LinearLayout
            assertEquals(2, unchecked.top - checked.bottom)
            assertEquals(12, input.top - list.bottom)
            assertTrue(input.background is DiffuseDrawable)
            assertTrue(path.background is DiffuseDrawable)
            assertTrue(path.getChildAt(0) is android.widget.HorizontalScrollView)
            val segments = (path.getChildAt(0) as android.widget.HorizontalScrollView).getChildAt(0) as LinearLayout
            segments.getChildAt(0).performClick()
            assertEquals(0, clicked)
            assertNull(footer.background)
            assertEquals(8, ok.left - cancel.right)
            val image = Bitmap.createBitmap(footer.width, footer.height, Bitmap.Config.ARGB_8888)
            footer.draw(Canvas(image))
            assertEquals(Color.TRANSPARENT, image.getPixel(0, 0))
            host.setContentView(View(host))
        }
    }
}
