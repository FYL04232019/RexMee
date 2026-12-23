package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w320dp-h568dp")
class PageColorPoolTest {
    @Test fun everyRouteHasOpaqueDistinctRelatedBackgroundAndReadableInk() {
        for (dark in listOf(false,true)) {
            val palette = RexMeeColors.forDark(dark)
            val tones = PageColorPool.colors(dark)
            assertEquals(12,tones.distinct().size)
            assertEquals(tones.size,PageRoute.entries.take(tones.size).map { PageColorPool.index(it) }.distinct().size)
            for (fill in tones) {
                assertEquals(255, Color.alpha(fill))
                assertTrue(GroupColorPool.contrast(fill,palette.text) >= 4.5)
                assertTrue(GroupColorPool.contrast(fill,palette.pageSecondaryText()) >= 4.5)
                assertTrue(GroupColorPool.contrast(fill,palette.accent) >= 3)
                for (i in 0 until GroupColorPool.size) {
                    assertTrue(GroupColorPool.distance(fill,palette.groupFill(i)) >= 22)
                    assertTrue(GroupColorPool.distance(fill,palette.groupSelectedFill(i)) >= PageColorPool.MIN_ROUTE_DISTANCE)
                    assertTrue(GroupColorPool.distance(fill,palette.groupDisabledFill(i)) >= PageColorPool.MIN_ROUTE_DISTANCE)
                }
            }
            for (edge in PageColorPool.relatedRoutes) {
                val (a,b) = edge.toList()
                assertTrue("related $a/$b",GroupColorPool.distance(palette.pageFill(a),palette.pageFill(b)) >= PageColorPool.MIN_ROUTE_DISTANCE)
            }
        }
    }

    @Test fun actualShellRecolorDoesNotReplaceCardTextInputOrButton() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val resources = host.resources
        resources.updateConfiguration(android.content.res.Configuration(resources.configuration).apply {
            fontScale = 1.6f
        }, resources.displayMetrics)
        for (dark in listOf(false,true)) {
            val palette = RexMeeColors.forDark(dark)
            val ui = HubWidgets(host,palette)
            val root = ui.column()
            val scroll = ScrollView(host)
            val content = ui.column()
            val overlay = View(host)
            root.addView(scroll)
            scroll.addView(content)
            host.setContentView(root)
            val caption = ui.caption("页面辅助说明")
            val header = ui.heading("来源")
            val group = ui.pluginCard("很长的插件名称".repeat(6),"1.0",true,com.rexmee.app.R.drawable.ms_language) {}
            content.addView(caption)
            content.addView(header)
            content.addView(group,ui.groupRow(group,0,1))
            val input = ui.input("原输入")
            content.addView(input)
            var taps = 0
            val button = ui.action("原按钮",true) { taps++ }
            content.addView(button)
            GroupedRowColors.reconcile(root)
            val groupIndex = GroupedRowColors.identityIndex(group)
            fun iconIn(view: View): ObjectCardIcon? {
                if (view is ObjectCardIcon) return view
                if (view is android.view.ViewGroup) for (i in 0 until view.childCount)
                    iconIn(view.getChildAt(i))?.let { return it }
                return null
            }
            val icon = requireNotNull(iconIn(group))
            val density = resources.displayMetrics.density
            val width = (320 * density).toInt()
            val height = (568 * density).toInt()
            root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
            root.layout(0,0,width,height)
            assertEquals((48*density).toInt(),icon.measuredWidth)
            assertEquals((48*density).toInt(),icon.measuredHeight)
            assertEquals((24*density).toInt(),icon.getChildAt(0).measuredWidth)
            assertEquals((24*density).toInt(),icon.getChildAt(0).measuredHeight)
            assertFalse(icon.isClickable)
            val groupBackground = group.background
            val inputBackground = input.background
            val buttonBackground = button.background
            val buttonInk = button.currentTextColor
            val controller = PageBackdrop(palette,root,scroll,content,overlay)
            val first = palette.pageFill(PageRoute.SOURCES)
            controller.show(PageRoute.SOURCES)
            assertEquals(first,(root.background as ColorDrawable).color)
            assertEquals(first,(scroll.background as ColorDrawable).color)
            assertEquals(first,(overlay.background as ColorDrawable).color)
            assertEquals(palette.text,header.currentTextColor)
            assertTrue(GroupColorPool.contrast(first,caption.currentTextColor) >= 4.5)
            controller.show(PageRoute.PLUGINS)
            assertNotEquals(first,controller.fill)
            assertSame(groupBackground,group.background)
            assertSame(inputBackground,input.background)
            assertSame(buttonBackground,button.background)
            assertEquals(buttonInk,button.currentTextColor)
            assertEquals(groupIndex,GroupedRowColors.identityIndex(group))
            button.performClick()
            assertEquals(1,taps)
            controller.show(PageRoute.SOURCES)
            assertEquals(first,controller.fill)
        }
    }
}
