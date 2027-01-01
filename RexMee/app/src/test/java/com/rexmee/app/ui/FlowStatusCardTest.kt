package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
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
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w320dp-h568dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlowStatusCardTest {
    private fun assertState(view: View, tone: FlowTone, palette: RexMeeColors) {
        val surface = view.background as DiffuseDrawable
        assertTrue(surface.semanticStatus)
        assertEquals(tone.fill(palette),surface.color!!.defaultColor)
        assertEquals(palette.flowField(tone),surface.field)
        assertEquals(if (palette.darkTheme) Color.WHITE else Color.BLACK,surface.field.ink)
        if(palette.darkTheme) assertTrue("strength ${surface.field.strength()} $tone",surface.field.strength().meets())
        else assertTrue(RenderedColorPolicy.diameter(surface.field.pixels())<=15.0)
        assertTrue(SurfaceInk.limits(surface.field).contrast(surface.field.foreground) >= 4.5)
        val bitmap = Bitmap.createBitmap(240,56,Bitmap.Config.ARGB_8888)
        val old = android.graphics.Rect(surface.bounds)
        surface.setBounds(0,0,bitmap.width,bitmap.height)
        surface.draw(Canvas(bitmap))
        surface.bounds = old
        val samples = listOf(.25,.50,.75).flatMap { y -> listOf(.25,.50,.75).map { x ->
            bitmap.getPixel((x*bitmap.width).toInt(),(y*bitmap.height).toInt())
        } }
        assertTrue(samples.all { Color.alpha(it)==255 })
        val strength = Diffusion.measureStrength(samples)
        if(palette.darkTheme) assertTrue("rendered $strength $tone",strength.meets(-.5))
        else assertTrue(strength.distance<=15.5)
        assertTrue(samples.all { GroupColorPool.contrast(it,surface.field.foreground)>=4.5 })
        assertEquals(0,Color.alpha(bitmap.getPixel(0,0)))
        assertEquals(20f,surface.cornerRadius,.01f)
        assertEquals(48,view.minimumHeight)
        assertEquals(12,view.paddingLeft)
        assertEquals(12,view.paddingRight)
    }

    @Test fun fixedTonesRetainSemanticIdentityAndReadableForegroundOnSharedRepaint() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (dark in listOf(false,true)) {
            val palette = RexMeeColors.forDark(dark)
            val ui = HubWidgets(host,palette)
            val root = ui.column()
            host.setContentView(root)
            for (tone in FlowTone.entries) {
                val card = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
                val title = ui.text(tone.name)
                val ico = materialSymbolView(host,com.rexmee.app.R.drawable.ms_check_circle,palette.accent)
                card.addView(title)
                card.addView(ico,LinearLayout.LayoutParams(24,24))
                // Real reused group row must no longer participate in ordinary palette
                // allocation when its semantic status replaces that presentation.
                root.addView(card,ui.groupRow(card,0,1))
                assertNotNull(GroupedRowColors.identityIndex(card))
                card.flowBlock(tone,palette)
                GroupedRowColors.reconcile(root)
                SurfaceInk.reconcile(root,palette)
                assertNull(GroupedRowColors.identityIndex(card))
                assertEquals(palette.flowField(tone).foreground,title.currentTextColor)
                assertState(card,tone,palette)
                ico.measure(View.MeasureSpec.makeMeasureSpec(24,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(24,View.MeasureSpec.EXACTLY))
                ico.layout(0,0,24,24)
                val image = Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888)
                ico.draw(Canvas(image))
                val opaque = IntArray(24*24)
                image.getPixels(opaque,0,24,0,0,24,24)
                assertTrue(opaque.any { Color.alpha(it)>250 })
                val expected = palette.flowField(tone).foreground
                assertTrue(opaque.filter { Color.alpha(it)>250 }.all { (it and 0xffffff) == (expected and 0xffffff) })
            }
        }
    }

    @Test fun transferResultsAndAlertHeadingsUseOneSemanticSurface() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val palette = RexMeeDialogs.palette(host)
        for ((state,tone) in listOf(TransferFeedbackState.SUCCESS to FlowTone.DONE,
            TransferFeedbackState.FAILURE to FlowTone.ERROR,TransferFeedbackState.UNCERTAIN to FlowTone.WARNING)) {
            TransferResultOverlay.show(host,palette,state,"真实测试结果")
            val card = requireNotNull(host.window.decorView.findViewWithTag<View>("rexmee_transfer_result_overlay"))
            assertState(card,tone,palette)
            assertTrue((card as ViewGroup).getChildAt(1) is TextView)
        }
        for (tone in FlowTone.entries) {
            val heading = flowHeading(host,"状态标题",tone).getChildAt(0)
            assertState(heading,tone,palette)
            assertEquals(palette.flowField(tone).foreground,(heading.findViewWithTag<TextView>("flow_status_title")).currentTextColor)
            assertEquals(View.GONE,heading.findViewWithTag<TextView>("flow_status_summary").visibility)
        }
    }
    @Test fun sharedReviewTitleAndSummaryRemainOneSurfaceAcrossDynamicUpdates() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val palette = RexMeeDialogs.palette(host)
        val card = FlowStatusCard(host,palette,"预览审核",FlowTone.PREVIEW,"待审核 1 项 · 跳过 0 项")
        val title = card.findViewWithTag<TextView>("flow_status_title")
        val summary = card.findViewWithTag<TextView>("flow_status_summary")
        assertSame(card,title.parent)
        assertSame(card,summary.parent)
        assertNull(title.background)
        assertNull(summary.background)
        assertState(card,FlowTone.PREVIEW,palette)
        assertEquals((card.background as DiffuseDrawable).active.foreground,summary.currentTextColor)
        fun measure() {
            card.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            card.layout(0,0,card.measuredWidth,card.measuredHeight)
        }
        measure()
        assertEquals(4,summary.top-title.bottom)
        assertEquals(12,title.top)
        assertEquals(12,card.height-summary.bottom)
        val both = card.height
        card.updateSummary(null)
        measure()
        assertEquals(View.GONE,summary.visibility)
        assertTrue(card.height < both)
        card.updateSummary("将执行 3 项 · 已跳过 1 项")
        measure()
        assertEquals(View.VISIBLE,summary.visibility)
        assertEquals("将执行 3 项 · 已跳过 1 项",summary.text.toString())
        assertEquals(4,summary.top-title.bottom)
        assertEquals((card.background as DiffuseDrawable).active.foreground,summary.currentTextColor)
    }

}
