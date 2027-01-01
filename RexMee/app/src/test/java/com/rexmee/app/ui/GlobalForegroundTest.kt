package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.LinearLayout
import com.rexmee.app.core.DiscoveryCategory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Actual shared factories plus every field state; an RGB black/white
 * contrast pole is no longer sufficient evidence of a displayed foreground. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlobalForegroundTest {
    @Test fun allSurfaceFamiliesUseReadableChromaticForeground() {
        var lowestContrast = 21.0
        var lowestChroma = 100.0
        var count = 0
        for (dark in listOf(false,true)) {
            val p = RexMeeColors.forDark(dark)
            val fields = mutableListOf<Diffusion.Field>()
            fields += PageRoute.entries.map { Diffusion.page(it,dark) }
            fields += Diffusion.Panel.entries.map { Diffusion.panel(it,dark) }
            fields += DiscoveryCategory.entries.map { DiscoveryPalette.field(it,dark) }
            fields += FlowTone.entries.map { p.flowField(it) }
            fields += ActionRole.entries.filter { it != ActionRole.ORDINARY }.map { p.actionField(it) }
            for (i in 0 until GroupColorPool.size) {
                for (fill in listOf(p.groupFill(i),p.groupSelectedFill(i),p.groupDisabledFill(i))) {
                    fields += Diffusion.ordinary(fill,i)
                    fields += Diffusion.ordinary(fill,i,preserveInk=true)
                }
            }
            for (base in fields) for (mode in 0..3) {
                val f = base.state(mode)
                val ink = f.foreground
                val ratio = SurfaceInk.limits(f).contrast(ink)
                val chroma = PerceptualTone.tone(ink).c
                assertTrue("contrast $ratio $f",ratio >= 4.5)
                assertTrue("not chromatic $ink $f",Color.red(ink)!=Color.green(ink) || Color.green(ink)!=Color.blue(ink))
                // Legacy disabled dark warning/danger/stop backgrounds approach the
                // contrast boundary; those may require a paler but still colored ink.
                val floor = if (dark && mode == 2 && f.foregroundBase != null) 4.0 else 5.0
                assertTrue("actual chroma $chroma floor=$floor $f",chroma >= floor)
                lowestContrast = minOf(lowestContrast,ratio)
                lowestChroma = minOf(lowestChroma,chroma)
                count++
            }
        }
        println("GlobalForeground fields=$count contrast=$lowestContrast chroma=$lowestChroma")
    }

    @Test fun discoveryTransitionAndProgressRetainReadableColor() {
        for (dark in listOf(false,true)) {
            val p = RexMeeColors.forDark(dark)
            for (a in DiscoveryCategory.entries) for (b in DiscoveryCategory.entries) {
                for (step in 0..20) {
                    val field = DiscoveryPalette.blend(DiscoveryPalette.field(a,dark),DiscoveryPalette.field(b,dark),step/20f)
                    val ink = field.foreground
                    assertTrue(SurfaceInk.limits(field).contrast(ink) >= 4.5)
                    assertTrue(PerceptualTone.tone(ink).c >= 4.0)
                }
            }
            val rail = if (dark) 0xFF092951.toInt() else 0xFF4C6277.toInt()
            for ((base,track) in listOf(p.flowFill(FlowTone.ACTIVE) to rail,p.accent to p.outline)) {
                val ink = progressInk(base,track)
                assertTrue(GroupColorPool.contrast(ink,track) >= 3.0)
                assertTrue(PerceptualTone.tone(ink).c >= 5.0)
            }
        }
    }

    @Test fun allPanelRolesReconcileLabelsInputsAndSelection() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (dark in listOf(false,true)) {
            val p = RexMeeColors.forDark(dark)
            val ui = HubWidgets(host,p)
            for (role in Diffusion.Panel.entries) {
                val root = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    background = p.panel(host,role,16f)
                }
                val label = ui.text("文字")
                val caption = ui.caption("辅助")
                val embedded = ui.input("输入消息…", role = InputRole.COMPOUND_FIELD)
                val cardField = ui.input("名称", role = InputRole.CARD_FIELD)
                val independent = ui.input("搜索")
                val choice = selectionIndicator(host,p,false,true)
                val radio = selectionIndicator(host,p,true,false)
                val icon = materialSymbolView(host,com.rexmee.app.R.drawable.ms_more_horiz,p.text)
                val action = flatActionButton(host,"下一步",p,ActionRole.PRIMARY){}
                val handle = View(host)
                val dot = roundedFill(host,p.text,2f)
                handle.background = dot
                SurfaceInk.solidMark(handle,dot)
                for (view in listOf(label,caption,embedded,cardField,independent,choice,radio,icon,action,handle))
                    root.addView(view)
                host.setContentView(root)
                for (checked in listOf(false,true)) {
                    choice.isChecked = checked
                    radio.isChecked = checked
                    embedded.setText(if (checked) "测试输入" else "")
                    SurfaceInk.reconcile(root,p)
                    val field = (root.background as DiffuseDrawable).active
                    val ink = field.foreground
                    assertEquals(ink,label.currentTextColor)
                    assertEquals(ink,caption.currentTextColor)
                    for (input in listOf(embedded,cardField)) {
                        assertEquals(ink,input.currentTextColor)
                        assertEquals(ink,input.currentHintTextColor)
                    }
                    val own = (independent.background as DiffuseDrawable).active.foreground
                    assertEquals(own,independent.currentTextColor)
                    assertEquals(own,independent.currentHintTextColor)
                    assertEquals(ink,choice.compoundDrawableTintList!!.defaultColor)
                    assertEquals(ink,radio.compoundDrawableTintList!!.defaultColor)
                    assertEquals(ink,dot.color!!.defaultColor)
                    assertEquals((action.background as DiffuseDrawable).active.foreground,action.currentTextColor)
                    val exact = View.MeasureSpec.makeMeasureSpec(24, View.MeasureSpec.EXACTLY)
                    icon.measure(exact,exact);icon.layout(0,0,24,24)
                    val bitmap = Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888)
                    icon.draw(Canvas(bitmap))
                    val pixels = (0 until 24).flatMap { y -> (0 until 24).map { x -> bitmap.getPixel(x,y) } }
                    assertEquals(ink,pixels.maxBy { Color.alpha(it) })
                }
            }
        }
    }
}
