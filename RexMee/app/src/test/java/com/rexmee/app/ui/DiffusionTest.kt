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
    private fun verifyStrength(field: Diffusion.Field, mode: Int = 0) {
        if (field.lightBase == null) {
            if (mode != 2) assertTrue("strength ${field.strength()} mode=$mode $field",field.strength().meets())
            return
        }
        val levels = field.pixels().map { GroupColorPool.lab(it)[0] }
        assertEquals(5184,levels.size)
        assertTrue("mesh spread ${levels.max()-levels.min()} $field",levels.max()-levels.min() <= 5.0)
        assertTrue("chroma spread ${field.strength()} $field",field.strength().distance >= 8.0)
    }

    @Test fun lightPoliciesCoverEveryIdentityAndInteraction() {
        assertEquals(listOf(-15.0,7.5,15.0,-7.5,0.0),LightDecoration.labOffsets)
        assertEquals(listOf(-38,19,50,-16,2).map { it*85.0/88 },LightDecoration.hsvOffsets)
        assertEquals(LightDecoration.Policy(PerceptualTone.Band(75.0,85.0,30.0,65.0),85.0),LightDecoration.multi)
        assertEquals(LightDecoration.Policy(PerceptualTone.Band(80.0,85.0,30.0,35.0),30.0,5.0),LightDecoration.single)
        assertEquals(22.0,GroupColorPool.MIN_DISTANCE,0.0)
        val colors = RexMeeColors.forDark(false)
        val ordinary = colors.groupColors().flatMapIndexed { i,c ->
            assertTrue(SurfaceInk.supportsBlue(colors,i))
            listOf(c,colors.groupSelectedFill(i),colors.groupDisabledFill(i)).map { Diffusion.ordinary(it,i) }
        }
        val five = PageRoute.entries.map { Diffusion.page(it,false) } +
            Diffusion.Panel.entries.map { Diffusion.panel(it,false) } +
            DiscoveryCategory.entries.map { DiscoveryPalette.field(it,false) }
        for ((fields,policy) in listOf(ordinary to LightDecoration.single,five to LightDecoration.multi)) {
            var maxSpread = 0.0
            val means = fields.flatMap { base ->
                assertEquals(policy == LightDecoration.multi,base.multi)
                assertEquals(!base.multi,base.lightBase != null)
                assertEquals(base.multi,base.lightHarmony != null)
                (0..3).map { mode ->
                    val f = base.state(mode)
                    val mean = f.toneMean()
                    assertTrue("mode=$mode $mean $f",mean.within(policy.band))
                    val levels = f.pixels().map { GroupColorPool.lab(it)[0] }
                    val spread = levels.max()-levels.min()
                    maxSpread = maxOf(maxSpread,spread)
                    if (!base.multi) verifyStrength(f,mode)
                    assertTrue(SurfaceInk.limits(f).contrast(f.ink)>=4.5)
                    mean
                }
            }
            if (policy == LightDecoration.multi) assertTrue(maxSpread>5.0)
            println("DiscoveryLayout v2.34 ${policy.hueSpan} fields=${means.size} " +
                "L=${means.minOf { it.l }}..${means.maxOf { it.l }} C=${means.minOf { it.c }}..${means.maxOf { it.c }} peak=$maxSpread")
        }
    }
    @Test fun compositedPagesAndSemanticColorsUseIndependentActualPixelPolicies() {
        val colors=RexMeeColors.forDark(false)
        assertEquals(80,RenderedColorPolicy.PAGE_ALPHA)
        assertEquals(50.0,RenderedColorPolicy.PAGE_MAX_DISTANCE,0.0)
        assertEquals(15.0,RenderedColorPolicy.SEMANTIC_MAX_DISTANCE,0.0)
        assertEquals(15.0,RenderedColorPolicy.SEMANTIC_HUE_SPAN,0.0)
        val rail=0xFF4C6277.toInt()
        assertTrue(GroupColorPool.contrast(rail,colors.flowInk())>=3.0)
        assertTrue(SurfaceInk.limits(colors.flowField(FlowTone.ACTIVE)).contrast(rail)>=3.0)
        for (base in PageRoute.entries.map { Diffusion.page(it,false) } +
                DiscoveryCategory.entries.map { DiscoveryPalette.field(it,false) }) {
            assertTrue(base.pageComposite)
            for(mode in 0..3) {
                val field=base.state(mode)
                val px=field.pixels()
                assertTrue(RenderedColorPolicy.diameter(px)<=50.0)
                assertTrue(px.all { Color.alpha(it)==255 })
                assertTrue(SurfaceInk.limits(field).contrast(field.ink)>=4.5)
            }
        }
        for(a in DiscoveryCategory.entries)for(b in DiscoveryCategory.entries)for(i in 0..20) {
            val field=DiscoveryPalette.blend(DiscoveryPalette.field(a,false),DiscoveryPalette.field(b,false),i/20f)
            assertTrue(RenderedColorPolicy.diameter(field.pixels())<=50.0)
        }
        for(base in FlowTone.entries.map(colors::flowField)+listOf(colors.stopField(),colors.primaryActionField())) {
            assertEquals(4,(0..3).map{base.state(it).stops}.distinct().size)
            for(mode in 0..3) {
                val field=base.state(mode)
                assertNotNull(field.semanticBase)
                assertFalse(field.pageComposite)
                val px=field.pixels()
                assertTrue(RenderedColorPolicy.diameter(px)<=15.0)
                assertTrue(px.all { val t=PerceptualTone.tone(it); t.l in 75.0..80.0 && t.c in 35.0..50.0 })
                assertTrue(SurfaceInk.limits(field).contrast(field.ink)>=4.5)
                assertEquals(Color.BLACK,field.ink)
            }
        }
        val source=Diffusion.page(PageRoute.SOURCES,false)
        val before=ColorMesh.pixels(source.stops).map{c->
            fun ch(s:Int,b:Int)=((c shr s and 255)*80+20*b+50)/100
            Color.rgb(ch(16,246),ch(8,247),ch(0,249))
        }.toIntArray()
        assertTrue(RenderedColorPolicy.diameter(before)<=50.0)
        assertArrayEquals(before,source.pixels())
        assertTrue(Diffusion.Panel.entries.none{Diffusion.panel(it,false).pageComposite})
        assertTrue(PageRoute.entries.none{Diffusion.page(it,true).pageComposite})
    }

    @Test fun unchangedDarkAndFixedPixels() {
        fun digest(fields: List<Diffusion.Field>): String {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            for (base in fields) for (mode in 0..3) {
                val field = base.state(mode)
                val buffer = java.nio.ByteBuffer.allocate(4*(6+Diffusion.N*Diffusion.N))
                buffer.putInt(field.ink)
                field.stops.forEach { buffer.putInt(it) }
                field.pixels().forEach { buffer.putInt(it) }
                md.update(buffer.array())
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
        val colors = RexMeeColors.forDark(true)
        val dark = PageRoute.entries.map { Diffusion.page(it,true) } +
            Diffusion.Panel.entries.map { Diffusion.panel(it,true) } +
            DiscoveryCategory.entries.map { DiscoveryPalette.field(it,true) } +
            colors.groupColors().flatMapIndexed { i,fill ->
                listOf(fill,colors.groupSelectedFill(i),colors.groupDisabledFill(i)).map { Diffusion.ordinary(it,i) }
            }
        val fixed = DiscoveryCategory.entries.map { DiscoveryPalette.categoryBadge(it) } +
            DiscoveryPalette.ratingBadge() + listOf(false,true).flatMap { theme ->
                val c = RexMeeColors.forDark(theme)
                FlowTone.entries.map { Diffusion.single(it.fill(c),ink=Color.WHITE) } +
                    listOf(Diffusion.single(c.accent), Diffusion.single(if (c.darkTheme) c.selected else Color.rgb(139,192,242)))
            }
        // v0.8.10, native API 34, excluding the retired independent disk pool.
        // Includes contrast pole, anchors and all
        // 5184 pixels for each identity/state, in the order above.
        assertEquals("3bee5f2a1f5d542a419088e61f0d91a5666ba4562710a341bd1d5d5b055d5ed4",digest(dark))
        assertEquals("c373a980fb2dcb3c222c946a0b151ce8267bdb0dde8cd5e5130d564854923675",digest(fixed))
    }
    @Test fun fullInterpolationAndStateBounds() {
        for (dark in listOf(false,true)) {
            val colors = RexMeeColors.forDark(dark)
            val fields = PageRoute.entries.map { Diffusion.page(it,dark) } +
                Diffusion.Panel.entries.map { Diffusion.panel(it,dark) } +
                colors.groupColors().flatMapIndexed { i,c ->
                    listOf(c,colors.groupSelectedFill(i),colors.groupDisabledFill(i)).map { Diffusion.ordinary(it,i) }
                } + listOf(colors.accent,if (colors.darkTheme) colors.selected else Color.rgb(139,192,242),colors.posterScore()).map { Diffusion.single(it) }
            var text = 21.0
            var symbol = 21.0
            for (base in fields) for (mode in 0..3) {
                val f = base.state(mode)
                val limits = SurfaceInk.limits(f)
                if (f.strengthControlled) verifyStrength(f,mode)
                val ratio = limits.contrast(f.foreground)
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
            for (i in 0 until GroupColorPool.size) {
                val icon = ObjectCardIcon(RuntimeEnvironment.getApplication(),com.rexmee.app.R.drawable.ms_folder,colors)
                icon.applyIdentity(i)
                val f = (icon.background as DiffuseDrawable).field
                assertTrue(f.strength().distance >= 8)
                val ratio = SurfaceInk.limits(f).contrast(icon.pairing.symbol)
                assertTrue("object $ratio $i",ratio>=3)
                symbol = minOf(symbol,ratio)
            }
            println("DiscoveryLayout Diffusion dark=$dark fields=${fields.size} states=4 cells=${(Diffusion.N-1)*(Diffusion.N-1)} text=$text symbol=$symbol")
        }
    }

    @Test fun decorativeFacesUseTheirRoleBandAndOpaqueMesh() {
        for (dark in listOf(false,true)) {
            val colors = RexMeeColors.forDark(dark)
            val ordinary = colors.groupColors().mapIndexed { i,c -> Diffusion.ordinary(c,i) }
            val panels = Diffusion.Panel.entries.map { Diffusion.panel(it,dark) }
            val pages = if (dark) emptyList() else PageRoute.entries.map { Diffusion.page(it,false) } +
                DiscoveryCategory.entries.map { DiscoveryPalette.field(it,false) }
            for (fields in listOf(ordinary,panels+pages)) {
                val band = if (dark) PerceptualTone.darkBand else if (fields.first().multi)
                    LightDecoration.multi.band else LightDecoration.single.band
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
                    if (f.pageComposite) {
                        assertTrue(RenderedColorPolicy.diameter(f.pixels())<=RenderedColorPolicy.PAGE_MAX_DISTANCE)
                    } else assertTrue("raster tone dark=$dark $mean",mean.within(band,1.5))
                    assertTrue(SurfaceInk.limits(f).contrast(f.ink)>=4.5)
                    for (mode in 1..3) {
                        val state = f.state(mode)
                        assertTrue(SurfaceInk.limits(state).contrast(state.ink)>=4.5)
                        val next = state.toneMean()
                        assertTrue("state lightness drift $mean -> $next",kotlin.math.abs(next.l-f.toneMean().l)<=6.0)
                    }
                }
                println("v2.34 dark=$dark normal tone L=${fields.minOf { it.toneMean().l }}..${fields.maxOf { it.toneMean().l }} C=${fields.minOf { it.toneMean().c }}..${fields.maxOf { it.toneMean().c }}")
            }
            assertTrue(PageRoute.entries.all { Diffusion.page(it,dark).perceptual == !dark })
            assertTrue(FlowTone.entries.all { (colors.flowField(it).semanticBase != null) == !dark })
            assertFalse(DiscoveryPalette.ratingBadge().perceptual)
            assertTrue(DiscoveryCategory.entries.none { DiscoveryPalette.categoryBadge(it).perceptual })
            // Actual ordinary row adjacency remains valid across all enabled/
            // selected/disabled and interaction states, not just base hex colors.
            for (a in ordinary.indices) for (b in ordinary.indices) {
                if (GroupColorPool.compatible(a,b,dark)) {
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
            if (field.semanticBase == null) { assertTrue(field.strengthControlled); verifyStrength(field) }
            else assertTrue(RenderedColorPolicy.diameter(field.pixels())<=15.0)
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
            if (field.semanticBase != null) {
                assertTrue("semantic raster $actual",actual.distance<=15.5)
            } else if (field.lightBase != null) {
                assertTrue("raster $actual",actual.distance>=7.5 && actual.lightness<=5.0)
            } else assertTrue("raster $actual $width x $height", actual.meets(-.5))
            assertTrue(samples.all { GroupColorPool.contrast(it,field.ink) >= 4.5 })
        }
        for (dark in listOf(false,true)) {
            val colors = RexMeeColors.forDark(dark)
            val primary = TextView(host).apply { text = "保存布局"; semanticAction(colors,ActionRole.PRIMARY,999f) }
            val cancel = TextView(host).apply { text = "取消"; semanticAction(colors,ActionRole.SECONDARY,999f) }
            val danger = TextView(host).apply { text = "删除"; semanticAction(colors,ActionRole.DANGER,999f) }
            val footer = flowActions(colors, cancel to ActionRole.SECONDARY, primary to ActionRole.PRIMARY)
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
            for (i in 0 until GroupColorPool.size) {
                val pair = ObjectIconPool.pair(i,dark)
                val disk = Diffusion.Field(pair.stops,pair.symbol,i)
                val frame = Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888)
                DiffuseDrawable(disk).apply { cornerRadius=24f; setBounds(0,0,48,48) }.draw(Canvas(frame))
                val samples = listOf(12,24,36).flatMap { y -> listOf(12,24,36).map { x -> frame.getPixel(x,y) } }
                assertTrue(Diffusion.measureStrength(samples).distance >= 7.5)
                assertTrue(samples.all { Color.alpha(it)==255 && GroupColorPool.contrast(it,pair.symbol)>=3.0 })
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
