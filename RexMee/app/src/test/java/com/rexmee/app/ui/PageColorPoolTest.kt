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
            val originalHsv = FloatArray(3)
            val actionHsv = FloatArray(3)
            Color.colorToHSV(palette.accent,originalHsv)
            Color.colorToHSV(palette.pageBlueActionText(),actionHsv)
            assertEquals(originalHsv[0],actionHsv[0],1f)
            assertTrue(actionHsv[1] > .4f)
            assertEquals(255,Color.alpha(palette.pageBlueActionText()))
            assertEquals(12,tones.distinct().size)
            assertEquals(tones.size,PageRoute.entries.take(tones.size).map { PageColorPool.index(it) }.distinct().size)
            for (fill in tones) {
                assertEquals(255, Color.alpha(fill))
                assertTrue(GroupColorPool.contrast(fill,palette.text) >= 4.5)
                assertTrue(GroupColorPool.contrast(fill,palette.pageSecondaryText()) >= 4.5)
                assertTrue(GroupColorPool.contrast(fill,palette.accent) >= 3)
                assertTrue(GroupColorPool.contrast(fill,palette.pageBlueActionText()) >= 4.5)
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

    @Test fun onlyMarkedBareBlueActionCompensatesAndKeepsCallback() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (dark in listOf(false,true)) {
            val palette = RexMeeColors.forDark(dark)
            val ui = HubWidgets(host,palette)
            val root = ui.column()
            val content = ui.column()
            val scroll = ScrollView(host).apply { addView(content) }
            root.addView(scroll)
            host.setContentView(root)
            var taps = 0
            val stop = ui.text("停止").apply {
                setTextColor(palette.accent)
                PageTextRoles.markBareBlueAction(this)
                setOnClickListener { taps++ }
            }
            val refresh = ui.text("刷新").apply {
                setTextColor(palette.accent)
                PageTextRoles.markBareBlueAction(this)
                setOnClickListener { taps++ }
            }
            val other = ui.text("未标记蓝色").apply { setTextColor(palette.accent) }
            val surfaced = ui.column().apply { setBackgroundColor(palette.surface) }
            content.addView(stop)
            content.addView(refresh)
            content.addView(other)
            content.addView(surfaced)
            val controller = PageBackdrop(palette,root,scroll,content,View(host))
            fun expected() = SurfaceInk.blueActionInk(palette,(root.background as DiffuseDrawable).active)
            for (route in PageRoute.entries) {
                controller.show(route)
                assertEquals(expected(),stop.currentTextColor)
                assertEquals(expected(),refresh.currentTextColor)
                assertTrue(GroupColorPool.contrast(controller.fill,stop.currentTextColor) >= 4.5)
                assertTrue(GroupColorPool.contrast(controller.fill,refresh.currentTextColor) >= 4.5)
                assertEquals(palette.accent,other.currentTextColor)
                assertTrue(stop.performClick())
                assertTrue(refresh.performClick())
            }
            // A marked control moved to a solid surface uses the same role;
            // moving back to the page reapplies its actual background contrast.
            content.removeView(refresh)
            surfaced.addView(refresh)
            controller.paintExposedText()
            SurfaceInk.reconcile(root,palette)
            assertTrue(GroupColorPool.contrast(palette.surface,refresh.currentTextColor) >= 4.5)
            assertTrue(Color.blue(refresh.currentTextColor) > Color.red(refresh.currentTextColor))
            surfaced.removeView(refresh)
            content.addView(refresh)
            controller.paintExposedText()
            assertEquals(expected(),refresh.currentTextColor)
            assertEquals(PageRoute.entries.size * 2,taps)
        }
    }

    @Test fun blueActionInkRetainsHueAndContrastAcrossAllSupportedBackgrounds() {
        for (dark in listOf(false,true)) {
            val palette = RexMeeColors.forDark(dark)
            val fields = mutableListOf<Diffusion.Field>()
            for (slot in 0 until GroupColorPool.size) {
                for (fill in listOf(palette.groupFill(slot),palette.groupSelectedFill(slot),palette.groupDisabledFill(slot))) {
                    val base = Diffusion.single(fill,slot)
                    fields.add(base)
                    fields.add(base.state(1))
                    fields.add(base.state(2))
                    fields.add(base.state(3))
                }
            }
            for (route in PageRoute.entries) fields.add(Diffusion.page(route,dark))
            for (role in Diffusion.Panel.entries) fields.add(Diffusion.panel(role,dark))
            for (category in com.rexmee.app.core.DiscoveryCategory.entries)
                fields.add(DiscoveryPalette.field(category,dark))
            for (tone in FlowTone.entries) fields.add(Diffusion.single(tone.fill(palette),ink=palette.flowInk()))
            for (field in fields) {
                val ink = SurfaceInk.blueActionInk(palette,field)
                assertTrue("ink=$ink field=$field",SurfaceInk.limits(field).contrast(ink) >= 4.5)
                assertTrue("blue role must not become ordinary ink: $ink field=$field",
                    Color.blue(ink) > Color.red(ink) && Color.blue(ink) >= Color.green(ink))
                assertNotEquals(field.ink,ink)
                assertEquals(field.ink,SurfaceInk.blueActionInk(palette,field,false))
            }
        }
    }

    @Test fun sharedGroupAndPreDrawPreserveOnlyIndependentActionText() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (dark in listOf(false,true)) {
            val palette = RexMeeColors.forDark(dark)
            val ui = HubWidgets(host,palette)
            val row = ui.column()
            val title = ui.text("疯狂动物城2",14f,true)
            val label = ui.caption("片名：")
            val link = ui.caption("疯狂动物城2").apply {
                var clicks = 0
                PageTextRoles.markBareBlueAction(this)
                setOnClickListener { clicks++; text = "Zootopia 2" }
            }
            val root = ui.column()
            val line = LinearLayout(host).apply { addView(label); addView(link) }
            row.addView(title); row.addView(line)
            root.addView(row,ui.groupRow(row,0,1))
            val button = ui.action("确认",true) {}
            root.addView(button)
            val buttonInk = button.currentTextColor
            val originalBg = link.background
            fun verify() {
                val field = (row.background as DiffuseDrawable).active
                assertEquals(SurfaceInk.blueActionInk(palette,field,link.isEnabled),link.currentTextColor)
                assertEquals(field.ink,title.currentTextColor)
                assertEquals(field.ink,label.currentTextColor)
                assertSame(originalBg,link.background)
                assertEquals(buttonInk,button.currentTextColor)
            }
            verify()
            GroupedRowColors.reconcile(root)
            SurfaceInk.reconcile(root,palette)
            verify()
            link.isEnabled = false
            SurfaceInk.reconcile(root,palette)
            verify()
            link.isEnabled = true
            row.isPressed = true
            row.refreshDrawableState()
            SurfaceInk.reconcile(root,palette)
            // Actual foreground can change with a press, without repainting labels.
            assertEquals(SurfaceInk.blueActionInk(palette,(row.background as DiffuseDrawable).active),link.currentTextColor)
            assertTrue(link.performClick())
            assertEquals("Zootopia 2",link.text.toString())
            assertNull(link.background)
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
            assertEquals(first,(root.background as DiffuseDrawable).color!!.defaultColor)
            assertNull(scroll.background) // 2dp seams and viewport reveal the same continuous field
            assertEquals((root.background as DiffuseDrawable).field,(overlay.background as DiffuseDrawable).field)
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
