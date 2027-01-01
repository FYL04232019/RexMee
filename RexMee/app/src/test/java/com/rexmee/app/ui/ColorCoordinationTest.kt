package com.rexmee.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import com.rexmee.app.core.AiApiProtocol
import com.rexmee.app.core.NavigationConfig
import com.rexmee.app.storage.AiSettingsStore
import com.rexmee.app.core.RexMeeDestinations
import com.rexmee.app.core.RexMeeThemeMode
import com.rexmee.app.storage.NavigationPreferences
import com.rexmee.app.storage.SitePluginStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColorCoordinationTest {
    @Test fun everyChromeStateUsesReadableChromaticInk() {
        for (dark in listOf(false,true)) {
            val palette = RexMeeColors.forDark(dark)
            var low = 21.0
            for (role in listOf(Diffusion.Panel.TITLE,Diffusion.Panel.NAVIGATION,Diffusion.Panel.ASSISTANT)) {
                val ids = when (role) {
                    Diffusion.Panel.TITLE -> listOf(null)
                    Diffusion.Panel.ASSISTANT -> listOf(RexMeeDestinations.AI)
                    else -> RexMeeDestinations.all - RexMeeDestinations.AI
                }
                for (state in 0..3) for (pressed in listOf(false,true)) {
                    val field = Diffusion.panel(role,dark).state(state)
                    for (selection in ids + listOf(null)) {
                        val inks = ids.map { id ->
                            val selected = id != null && selection == id
                            val overlay = palette.chromeMaterial.takeIf { selected && role == Diffusion.Panel.NAVIGATION }
                            val ink = SurfaceInk.chromeInk(field,id,selected,pressed,overlay,palette)
                            val range = if (overlay == null) SurfaceInk.limits(field) else SurfaceInk.compositeLimits(field,overlay)
                            low = minOf(low,range.contrast(ink))
                            assertTrue("achromatic $role $state $id",PerceptualTone.tone(ink).c >= 5)
                            ink
                        }
                        assertEquals(ids.size,inks.distinct().size)
                    }
                }
            }
            println("DiscoveryLayout v2.38 chrome dark=$dark contrast=$low")
            assertTrue(low >= 4.5)
        }
    }

    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()
    private fun frame(v: View) = Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888)
        .also { v.draw(Canvas(it)) }

    @Test fun lightEntry() = entry(false)
    @Test fun darkEntry() = entry(true)
    private fun entry(dark: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        val prefs = NavigationPreferences(app)
        val saved = prefs.load()
        val store = SitePluginStore(app)
        for (site in listOf("FilmyHub","HMXZ"))
            File("../../plugins/sites/$site.rxp").inputStream().use { store.install(it) }
        for (plugin in store.registry().all()) store.setEnabled(plugin.id,true)
        val palette = RexMeeColors.forDark(dark)
        // A fresh install deliberately hides the composer until an AI profile
        // exists. Seed offline profile metadata through the real settings API.
        val ai = AiSettingsStore(app)
        val profile = ai.save(null,"测试模型",AiApiProtocol.OPENAI_CHAT,
            "https://example.invalid/v1","test-model","")
        ai.select(profile.id,"test-model")
        prefs.save(NavigationConfig(startTab=RexMeeDestinations.SOURCES,
            theme=if (dark) RexMeeThemeMode.DARK else RexMeeThemeMode.LIGHT))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val root = controller.get().window.decorView
            val tag = if (dark) "dark" else "light"
            fun render(name: String) {
                fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(n,View.MeasureSpec.EXACTLY)
                repeat(3) {
                    root.measure(exact(360),exact(780))
                    root.layout(0,0,360,780)
                    root.viewTreeObserver.dispatchOnPreDraw()
                }
                val dir = File("build/reports/coordination").apply { mkdirs() }
                dir.resolve("$name-$tag.png").outputStream().use { assertTrue(frame(root).compress(Bitmap.CompressFormat.PNG,100,it)) }
            }
            fun destination(id: Int) = root.tree().single {
                it.contentDescription?.startsWith(RexMeeDestinations.title(id)+"，") == true && it.isClickable &&
                    it.tree().any { child -> child is RexMeeTabIcon }
            }
            fun verifyChrome() {
                val inks = RexMeeDestinations.all.map { id ->
                    val item = destination(id)
                    val label = item.tree().filterIsInstance<TextView>().single()
                    val glyph = item.tree().filterIsInstance<RexMeeTabIcon>().single()
                    val surface = ((if (id == RexMeeDestinations.AI) item else item.parent as View).background as DiffuseDrawable)
                    val overlay = (item.background as? NavigationIndicator)?.material
                    for (pressed in listOf(false,true,false)) {
                        item.isPressed = pressed
                        root.viewTreeObserver.dispatchOnPreDraw()
                        val pixels = frame(glyph)
                        val ink = (0 until pixels.height).flatMap { y -> (0 until pixels.width).map { x -> pixels.getPixel(x,y) } }
                            .maxBy { Color.alpha(it) }
                        assertEquals(label.currentTextColor,ink)
                        assertEquals(SurfaceInk.chromeInk(surface.active,id,item.isSelected,pressed,overlay,palette),ink)
                    }
                    label.currentTextColor
                }
                assertEquals(5,inks.distinct().size)
                val title = root.tree().filterIsInstance<TextView>().single {
                    (it.background as? DiffuseDrawable)?.field == Diffusion.panel(Diffusion.Panel.TITLE,dark)
                }
                val field = (title.background as DiffuseDrawable).active
                assertEquals(SurfaceInk.chromeInk(field,null,false,false,null,palette),title.currentTextColor)
                assertTrue(SurfaceInk.limits(field).contrast(title.currentTextColor) >= 4.5)
            }
            render("sources")
            verifyChrome()
            val rows = root.tree().filter { it.contentDescription?.endsWith("，来源操作") == true }
            assertEquals(2,rows.size)
            assertGroupColorSequence(rows,palette)
            for (row in rows) {
                val field = (row.background as DiffuseDrawable).active
                val icon = row.tree().filterIsInstance<ObjectCardIcon>().single()
                assertEquals(field.cardIndex,icon.identityIndex)
                val labels = row.tree().filterIsInstance<TextView>()
                val status = labels.single { it.text.toString()=="已启用" }
                assertEquals(HubWidgets(controller.get(),palette).badge("已启用",HubWidgets.Tone.SUCCESS).currentTextColor,status.currentTextColor)
                assertTrue(labels.filter { it !== status }.all { it.currentTextColor == field.foreground })
                println("DiscoveryLayout $tag slot=${field.seed} face/disk/icon/text=" +
                    listOf(field.stops.last(),icon.pairing.circle,icon.pairing.symbol,field.foreground).map { it.toUInt().toString(16) })
            }
            for (id in listOf(RexMeeDestinations.DRIVES,RexMeeDestinations.ORGANIZE,RexMeeDestinations.AI,RexMeeDestinations.SEARCH)) {
                assertTrue(destination(id).performClick())
                render("tab-$id")
                assertTrue(destination(id).isSelected)
                verifyChrome()
                if (id == RexMeeDestinations.AI) {
                    val composer = root.tree().filterIsInstance<AiComposer>().single()
                    val editor = composer.tree().filterIsInstance<EditText>().single()
                    val expected = (composer.background as DiffuseDrawable).active.foreground
                    assertEquals(expected,editor.currentHintTextColor)
                    assertEquals(expected,editor.currentTextColor)
                    editor.setText("测试输入")
                    root.viewTreeObserver.dispatchOnPreDraw()
                    assertEquals(expected,editor.currentTextColor)
                    editor.setText("")
                }
            }
            assertTrue(root.tree().single { it.contentDescription == "展开当前页面搜索" }.performClick())
            render("search")
            val input = root.tree().filterIsInstance<EditText>().single { it.hint.toString()=="搜索电影、剧集" }
            val bg = input.background as DiffuseDrawable
            assertNotNull(bg.face)
            assertNull(bg.active.cardInk)
            assertEquals(bg.active.foreground,input.currentHintTextColor)
            assertEquals(bg.active.foreground,input.currentTextColor)
            val initial = bg.active.pixels()
            val level = initial.map { PerceptualTone.tone(it).l }
            println("DiscoveryLayout search $tag seed=${bg.field.seed} mean=${bg.active.toneMean()} peak=${level.max()-level.min()}")
            input.setText("test")
            input.setSelection(2)
            root.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(2,input.selectionStart)
            assertArrayEquals(initial,(input.background as DiffuseDrawable).active.pixels())
            input.setText("")
            assertTrue(root.tree().single { it.contentDescription == "收起当前页面搜索" }.performClick())
            assertFalse(root.tree().contains(input))
        } finally {
            controller.pause().stop().destroy()
            prefs.save(saved)
            ai.remove(profile.id)
        }
    }
}
