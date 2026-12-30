package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.rexmee.app.core.*
import com.rexmee.app.storage.NavigationPreferences
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w320dp-h568dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DiffusionTest {
    @Test fun fullInterpolationAndStateBounds() {
        for (dark in listOf(false,true)) {
            val colors = RexMeeColors.forDark(dark)
            val fields = PageRoute.entries.map { Diffusion.page(it,dark) } +
                Diffusion.Panel.entries.map { Diffusion.panel(it,dark) } +
                colors.groupColors().flatMapIndexed { i,c ->
                    listOf(c,colors.groupSelectedFill(i),colors.groupDisabledFill(i)).map { Diffusion.ordinary(it,i) }
                } + listOf(colors.accent,colors.secondaryActionFill(),colors.posterScore()).map { Diffusion.single(it) }
            var text = 21.0
            var symbol = 21.0
            for (base in fields) for (mode in 0..3) {
                val f = base.state(mode)
                val limits = SurfaceInk.limits(f)
                if (f.strengthControlled && mode != 2) assertTrue("strength ${f.strength()} mode=$mode $f", f.strength().meets())
                val ratio = limits.contrast(f.ink)
                assertTrue("text $ratio $f",ratio >= 4.5)
                text = minOf(text,ratio)
                for (id in 0..23) {
                    val tint = SurfaceInk.symbol((id*137.508f)%360f,f,mode==2)
                    val score = limits.contrast(tint)
                    assertTrue("glyph $score $f",score>=3)
                    assertTrue(Color.red(tint)!=Color.green(tint) || Color.green(tint)!=Color.blue(tint))
                    symbol = minOf(symbol,score)
                }
                val raster = f.pixels()
                assertTrue(raster.all { Color.alpha(it)==255 })
                assertTrue(raster.distinct().size>40)
            }
            for (i in 0 until ObjectIconPool.size) {
                val icon = ObjectCardIcon(RuntimeEnvironment.getApplication(),com.rexmee.app.R.drawable.ms_folder,colors)
                icon.applyIdentity(i)
                val f = (icon.background as DiffuseDrawable).field
                assertTrue("object strength $i ${f.strength()}",f.strength().meets())
                val ratio = SurfaceInk.limits(f).contrast(icon.pairing.symbol)
                assertTrue("object $ratio $i",ratio>=3)
                symbol = minOf(symbol,ratio)
            }
            println("DiscoveryLayout Diffusion dark=$dark fields=${fields.size} states=4 cells=${(Diffusion.N-1)*(Diffusion.N-1)} text=$text symbol=$symbol")
        }
    }

    @Test fun v232AllDecorativeFacesUseOnePerceptualBandAndOpaqueMesh() {
        for (dark in listOf(false,true)) {
            val colors = RexMeeColors.forDark(dark)
            val band = PerceptualTone.band(dark)
            val ordinary = colors.groupColors().mapIndexed { i,c -> Diffusion.ordinary(c,i) }
            val circles = (0 until ObjectIconPool.size).map { i ->
                Diffusion.ordinary(ObjectIconPool.pair(i,dark).circle,i)
            }
            val panels = Diffusion.Panel.entries.map { Diffusion.panel(it,dark) }
            for (fields in listOf(ordinary,circles,panels)) {
                for (f in fields) {
                    assertTrue(f.perceptual)
                    assertTrue("normal tone dark=$dark ${f.toneMean()}",f.toneMean().within(band,.5))
                    assertTrue(f.pixels().all { Color.alpha(it)==255 })
                    val actual = Bitmap.createBitmap(124,88,Bitmap.Config.ARGB_8888)
                    val surface = DiffuseDrawable(f).apply { cornerRadius=20f; setBounds(0,0,124,88) }
                    surface.draw(Canvas(actual))
                    val samples = listOf(.25,.50,.75).flatMap { y -> listOf(.25,.50,.75).map { x ->
                        actual.getPixel((x*124).toInt(),(y*88).toInt())
                    } }
                    val mean = PerceptualTone.mean(samples)
                    assertTrue("raster tone dark=$dark $mean",mean.within(band,1.5))
                    assertTrue(SurfaceInk.limits(f).contrast(f.ink)>=4.5)
                    for (mode in 1..3) {
                        val state = f.state(mode)
                        assertTrue(SurfaceInk.limits(state).contrast(state.ink)>=4.5)
                        val next = state.toneMean()
                        assertTrue("state lightness drift $mean -> $next",kotlin.math.abs(next.l-f.toneMean().l)<=6.0)
                    }
                }
                println("v2.32 dark=$dark normal tone L=${fields.minOf { it.toneMean().l }}..${fields.maxOf { it.toneMean().l }} C=${fields.minOf { it.toneMean().c }}..${fields.maxOf { it.toneMean().c }}")
            }
            assertTrue(PageRoute.entries.none { Diffusion.page(it,dark).perceptual })
            assertTrue(FlowTone.entries.none { Diffusion.single(it.fill(colors),ink=colors.flowInk()).perceptual })
            assertFalse(DiscoveryPalette.ratingBadge().perceptual)
            assertTrue(DiscoveryCategory.entries.none { DiscoveryPalette.categoryBadge(it).perceptual })
            // Actual ordinary row adjacency remains valid across all enabled/
            // selected/disabled and interaction states, not just base hex colors.
            for (a in ordinary.indices) for (b in ordinary.indices) {
                if (GroupColorPool.compatible(a,b)) {
                    val first = PerceptualTone.variants(colors.groupFill(a),a)
                    val second = PerceptualTone.variants(colors.groupFill(b),b)
                    assertTrue(first.all { x -> second.all { y ->
                        PerceptualTone.separated(x,y,GroupColorPool.MIN_DISTANCE)
                    } })
                }
            }
        }
    }

    @Test fun actualCategoryAndFooterButtonsShareVisibleSingleHueStrength() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        fun checkRendered(field: Diffusion.Field, width: Int, height: Int, radius: Float) {
            assertTrue(field.strengthControlled)
            assertTrue("field ${field.strength()}", field.strength().meets())
            val drawable = DiffuseDrawable(field).apply {
                cornerRadius = radius
                setBounds(0,0,width,height)
            }
            val raster = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
            drawable.draw(Canvas(raster))
            val samples = listOf(.25,.50,.75).flatMap { y -> listOf(.25,.50,.75).map { x ->
                raster.getPixel((width*x).toInt(),(height*y).toInt())
            } }
            assertTrue(samples.all { Color.alpha(it)==255 })
            val actual = Diffusion.measureStrength(samples)
            // Allow half a Lab unit for filtered 8-bit destination sampling.
            assertTrue("raster $actual $width x $height", actual.meets(-.5))
            assertTrue(samples.all { GroupColorPool.contrast(it,field.ink) >= 4.5 })
        }
        for (dark in listOf(false,true)) {
            val colors = RexMeeColors.forDark(dark)
            val primary = TextView(host).apply { text = "保存布局"; semanticAction(colors,true,999f) }
            val cancel = TextView(host).apply { text = "取消"; semanticAction(colors,false,999f) }
            val danger = TextView(host).apply { text = "删除"; semanticAction(colors,true,999f) }
            val footer = flowActions(colors,primary,cancel)
            assertEquals(2,footer.childCount)
            listOf(primary,cancel,danger).forEach { button ->
                val field = (button.background as DiffuseDrawable).field
                checkRendered(field,if (button==cancel) 68 else 96,48,24f)
                assertTrue(SurfaceInk.limits(field).contrast(button.currentTextColor)>=4.5)
            }
            for (category in DiscoveryCategory.entries) {
                val field = DiscoveryPalette.categoryBadge(category)
                assertEquals(Color.WHITE,field.ink)
                assertEquals(Diffusion.single(DiscoveryPalette.categoryBase(category),200+category.ordinal,Color.WHITE),field)
                checkRendered(field,74,32,7f)
            }
            for (i in 0 until ObjectIconPool.size) {
                val field = Diffusion.ordinary(ObjectIconPool.pair(i,dark).circle,i)
                checkRendered(field,48,48,24f)
            }
        }
        // Fixed orange-gold is a distinct approved chromatic gradient.
        val rating = DiscoveryPalette.ratingBadge()
        assertEquals(Diffusion.fixedBadge(listOf(0xFFDF9508.toInt(),0xFFB74810.toInt(),0xFFD67E0D.toInt(),
            0xFFBB5810.toInt(),0xFFCC6D0A.toInt()),210),rating)
        assertFalse(rating.strengthControlled)
        assertTrue(rating.strength().distance >= Diffusion.MIN_COLOR_SPREAD)
        assertTrue(SurfaceInk.limits(rating).contrast(Color.WHITE)>=4.5)
    }

    @Test fun relatedPageMeshesStayApartAtEveryPoint() {
        for (dark in listOf(false,true)) {
            val fields = PageRoute.entries.associateWith { Diffusion.page(it,dark).pixels() }
            var minimum = Double.MAX_VALUE
            for (edge in PageColorPool.relatedRoutes) {
                val (a,b) = edge.toList()
                val first = fields.getValue(a)
                val second = fields.getValue(b)
                val distance = first.indices.minOf { GroupColorPool.distance(first[it],second[it]) }
                assertTrue("related page mesh $a/$b dark=$dark dE=$distance",
                    distance >= PageColorPool.MIN_ROUTE_DISTANCE)
                minimum = minOf(minimum,distance)
            }
            println("DiscoveryLayout Related dark=$dark edges=${PageColorPool.relatedRoutes.size} dE=$minimum")
        }
    }

    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()

    private fun render(root: View, name: String): Bitmap {
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)
        repeat(3) {
            root.measure(exact(320),exact(568))
            root.layout(0,0,320,568)
            root.viewTreeObserver.dispatchOnPreDraw()
        }
        val frame = Bitmap.createBitmap(320,568,Bitmap.Config.ARGB_8888)
        root.draw(Canvas(frame))
        val dir = File("build/reports/diffusion").apply { mkdirs() }
        dir.resolve("$name.png").outputStream().use { assertTrue(frame.compress(Bitmap.CompressFormat.PNG,100,it)) }
        return frame
    }
    @Test fun bottomMenuLight() = shell(false)
    @Test fun bottomMenuDark() = shell(true)

    private fun shell(dark: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        val prefs = NavigationPreferences(app)
        val saved = prefs.load()
        val visible = setOf(RexMeeDestinations.SOURCES,RexMeeDestinations.DRIVES,RexMeeDestinations.SEARCH)
        prefs.save(NavigationConfig(visible = visible,startTab = RexMeeDestinations.SOURCES,
            theme = if (dark) RexMeeThemeMode.DARK else RexMeeThemeMode.LIGHT))
        val res = app.resources
        val old = android.content.res.Configuration(res.configuration)
        res.updateConfiguration(android.content.res.Configuration(old).apply { fontScale = 1.6f },res.displayMetrics)
        val store = com.rexmee.app.storage.SitePluginStore(app)
        for (site in listOf("FilmyHub","HMXZ"))
            File("../../plugins/sites/$site.rxp").inputStream().use { store.install(it) }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val root = activity.window.decorView
            val tag = if (dark) "dark" else "light"
            val bars = android.view.WindowInsets.Builder()
                .setInsets(android.view.WindowInsets.Type.statusBars(),android.graphics.Insets.of(0,24,0,0))
                .setInsets(android.view.WindowInsets.Type.navigationBars(),android.graphics.Insets.of(0,0,0,20))
                .build()
            val shell = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            shell.dispatchApplyWindowInsets(bars)
            val frame = render(root,"sources-$tag")
            assertTrue(root.tree().filterIsInstance<ObjectCardIcon>().size>=2)
            assertTrue((0..319).map { x -> frame.getPixel(x,325) }.distinct().size>12)
            val menu = root.tree().single { it.contentDescription == "打开主菜单" }
            assertTrue(menu.width>=48 && menu.height>=48)
            val point = IntArray(2)
            menu.getLocationInWindow(point)
            assertTrue(point[1]>=24)
            val nav = root.tree().first { it.contentDescription?.startsWith("网盘，")==true }
            nav.getLocationInWindow(point)
            assertTrue(point[1]+nav.height<=568-20)
            assertTrue(nav.width>=48 && nav.height>=48)
            fun advance() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofMillis(350))
            fun open() = run {
                assertTrue(menu.performClick())
                requireNotNull(ShadowDialog.getLatestDialog()).also { assertTrue(it.isShowing) }
            }
            val dialog = open()
            advance()
            val decor = dialog.window!!.decorView
            val sheet = decor.tree().first { it.contentDescription=="收起弹层" }.parent as View
            sheet.dispatchApplyWindowInsets(bars)
            assertTrue(sheet.paddingBottom>=20)
            render(decor,"menu-$tag")
            val rows = decor.tree().filter { GroupedRowColors.identityIndex(it)!=null }
            assertEquals(listOf("整理","AI","插件管理","设置","关于"),rows.map { it.contentDescription.toString() })
            assertGroupColorSequence(rows,RexMeeColors.forDark(dark))
            assertTrue(rows.all { it.height>=48 && it.isClickable && it.isFocusable })
            assertTrue(decor.tree().any { it.contentDescription == "收起弹层" })
            dialog.onBackPressed()
            advance()
            assertFalse(dialog.isShowing)
            val again = open()
            advance()
            val next = again.window!!.decorView
            next.tree().first { it.contentDescription=="收起弹层" }.let { (it.parent as View).dispatchApplyWindowInsets(bars) }
            render(next,"menu-return-$tag")
            val reopened = next.tree().filter { GroupedRowColors.identityIndex(it)!=null }
            assertEquals(rows.map { GroupedRowColors.identityIndex(it) }, reopened.map { GroupedRowColors.identityIndex(it) })
            assertTrue(reopened.last().performClick())
            assertFalse(again.isShowing)
            val about = requireNotNull(ShadowDialog.getLatestDialog())
            assertTrue(about.isShowing)
            assertTrue(about.window!!.decorView.tree().filterIsInstance<TextView>().any { it.text.toString()=="检查更新" })
            about.dismiss()
        } finally {
            controller.pause().stop().destroy()
            prefs.save(saved)
            res.updateConfiguration(old,res.displayMetrics)
        }
    }

    @Test fun nativePixelsThroughActualLabelAndIconBounds() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (dark in listOf(false,true)) {
            val c = RexMeeColors.forDark(dark)
            val ui = HubWidgets(activity,c)
            val list = ui.column()
            val names = listOf("Media Organizer","Media Intelligence","TMDB","Quark","AI")
            val rows = names.map { ui.pluginCard(it,"1.7.0",true,com.rexmee.app.R.drawable.ms_folder) {} }
            ui.group(list,rows)
            val scroll = android.widget.ScrollView(activity).apply { addView(list) }
            val root = ui.column().apply { addView(scroll) }
            activity.setContentView(root)
            PageBackdrop(c,root,scroll,list,View(activity)).show(PageRoute.PLUGINS)
            render(root,if (dark) "cards-dark" else "cards-light")
            for (row in rows) for (mode in 0..3) {
                row.isEnabled = mode!=2
                row.isSelected = mode==1
                row.isPressed = mode==3
                SurfaceInk.reconcile(root,c)
                val bitmap = Bitmap.createBitmap(row.width,row.height,Bitmap.Config.ARGB_8888)
                row.background.draw(Canvas(bitmap))
                fun scan(v: View, color: Int, minimum: Double, frame: Bitmap, parent: ViewGroup) {
                    val r = android.graphics.Rect(0,0,v.width,v.height)
                    parent.offsetDescendantRectToMyCoords(v,r)
                    assertTrue(r.width()>0 && r.height()>0)
                    for (y in r.top until r.bottom) for (x in r.left until r.right) {
                        val bg = frame.getPixel(x,y)
                        assertEquals(255,Color.alpha(bg))
                        assertTrue("pixel $x/$y $mode",GroupColorPool.contrast(color,bg)>=minimum)
                    }
                }
                row.tree().filterIsInstance<TextView>().filter { it.background==null }.forEach {
                    scan(it,it.currentTextColor,4.5,bitmap,row)
                }
                val icon = row.tree().filterIsInstance<ObjectCardIcon>().single()
                val circle = Bitmap.createBitmap(icon.width,icon.height,Bitmap.Config.ARGB_8888)
                icon.background.draw(Canvas(circle))
                scan(icon.getChildAt(0),icon.pairing.symbol,3.0,circle,icon)
                assertEquals(0,Color.alpha(circle.getPixel(0,0)))
                assertTrue(GroupColorPool.distance(bitmap.getPixel(8,row.height/2),circle.getPixel(24,24))>5)
            }
        }
    }
}
