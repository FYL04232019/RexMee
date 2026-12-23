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
        assertEquals(Diffusion.single(tone.fill(palette),ink=palette.flowInk()),surface.field)
        assertEquals(Color.WHITE,surface.field.ink)
        assertTrue("strength ${surface.field.strength()} $tone",surface.field.strength().meets())
        assertTrue(SurfaceInk.limits(surface.field).contrast(Color.WHITE) >= 4.5)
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
        assertTrue("rendered $strength $tone",strength.meets(-.5))
        assertTrue(samples.all { GroupColorPool.contrast(it,Color.WHITE)>=4.5 })
        assertEquals(0,Color.alpha(bitmap.getPixel(0,0)))
        assertEquals(20f,surface.cornerRadius,.01f)
        assertEquals(48,view.minimumHeight)
        assertEquals(12,view.paddingLeft)
        assertEquals(12,view.paddingRight)
    }

    @Test fun fixedTonesRetainSemanticIdentityAndWhiteForegroundOnSharedRepaint() {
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
                assertEquals(Color.WHITE,title.currentTextColor)
                assertState(card,tone,palette)
                ico.measure(View.MeasureSpec.makeMeasureSpec(24,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(24,View.MeasureSpec.EXACTLY))
                ico.layout(0,0,24,24)
                val image = Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888)
                ico.draw(Canvas(image))
                val opaque = IntArray(24*24)
                image.getPixels(opaque,0,24,0,0,24,24)
                assertTrue(opaque.any { Color.alpha(it)>250 })
                assertTrue(opaque.filter { Color.alpha(it)>250 }.all {
                    Color.red(it)>=250 && Color.green(it)>=250 && Color.blue(it)>=250
                })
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
            assertEquals(Color.WHITE,(heading as TextView).currentTextColor)
        }
    }
}
