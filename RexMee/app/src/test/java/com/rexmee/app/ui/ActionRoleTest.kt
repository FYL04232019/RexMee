package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.rexmee.app.R
import com.rexmee.app.core.ExecutionStage
import com.rexmee.app.core.plugins.HostCapabilityDispatcher
import com.rexmee.app.storage.*
import com.rexmee.app.ui.ActionRole.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import kotlin.math.hypot
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ActionRoleTest {
    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()
    private fun View.label(value: String) = tree().filterIsInstance<TextView>().single { it.text.toString() == value }
    private fun View.surface() = background as DiffuseDrawable
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun sheet(): View {
        idle()
        val root = requireNotNull(ShadowDialog.getShownDialogs().last { it.isShowing }.window).decorView
        repeat(3) {
            root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 360, 720)
            root.viewTreeObserver.dispatchOnPreDraw()
        }
        return root
    }

    private fun themes(run: (Activity, RexMeeColors) -> Unit) {
        for (dark in listOf(false, true)) {
            val controller = Robolectric.buildActivity(Activity::class.java).setup()
            val host = controller.get()
            host.setTheme(if (dark) R.style.RexMeeThemeDark else R.style.RexMeeThemeLight)
            try {
                val colors = RexMeeDialogs.palette(host)
                assertEquals(dark, colors.darkTheme)
                run(host, colors)
            } finally {
                ShadowDialog.getShownDialogs().filter { it.isShowing }.forEach { it.dismiss() }
                controller.pause().stop().destroy()
            }
        }
    }

    @Test fun fullQuantizedFieldsAndEveryCrossPixelPair() {
        val colors = RexMeeColors.forDark(false)
        val roles = listOf(PRIMARY, SECONDARY, DANGER, STOP)
        val samples = roles.associateWith { role ->
            val field = colors.actionField(role)
            assertEquals(4, (0..3).map { field.state(it).stops }.distinct().size)
            (0..3).map { mode ->
                val active = field.state(mode)
                if (role == PRIMARY || role == DANGER) {
                    val tone = if (role == PRIMARY) FlowTone.ACTIVE else FlowTone.ERROR
                    assertArrayEquals(colors.flowField(tone).state(mode).pixels(), active.pixels())
                }
                val px = IntArray(72 * 72)
                Diffusion.bitmap(active).getPixels(px, 0, 72, 0, 0, 72, 72)
                assertArrayEquals(active.pixels(), px)
                assertTrue(px.all { Color.alpha(it) == 255 })
                val labs = px.distinct().map(GroupColorPool::lab)
                val ls = labs.map { it[0] }
                val cs = labs.map { hypot(it[1], it[2]) }
                val diameter = RenderedColorPolicy.diameter(px)
                val contrast = SurfaceInk.limits(active).contrast(active.ink)
                println("$role/$mode L=${ls.min()}..${ls.max()} C=${cs.min()}..${cs.max()} diameter=$diameter contrast=$contrast")
                assertTrue(ls.all { it in if (role == SECONDARY) 80.0..85.0 else 75.0..80.0 })
                assertTrue(cs.all { it in when (role) {
                    SECONDARY -> 5.0..10.0
                    STOP -> 40.0..50.0
                    else -> 35.0..50.0
                } })
                assertTrue(diameter <= if (role == SECONDARY) 10.0 else 15.0)
                assertTrue(contrast >= 4.5)
                labs
            }
        }
        // Identical RGBs have identical Lab values. Use their Cartesian product,
        // including unrelated positions and different states in the same row.
        fun minimum(a: List<DoubleArray>, b: List<DoubleArray>) = sqrt(a.minOf { x ->
            b.minOf { y -> (0..2).sumOf { k -> val d = x[k] - y[k]; d*d } }
        })
        for ((i, a) in roles.withIndex()) for (b in roles.drop(i + 1)) {
            val x = samples.getValue(a)
            val y = samples.getValue(b)
            val normal = minimum(x.first(), y.first())
            val all = minimum(x.flatten(), y.flatten())
            println("$a/$b normal=$normal all=$all")
            assertTrue("$a/$b normal=$normal", normal >= 25.0)
            assertTrue("$a/$b all=$all", all >= 25.0)
        }
    }

    @Test fun dynamicAndReversedSlotsDoNotGuessFromLabelsOrPosition() = themes { host, colors ->
        var danger = 0
        var cancel = 0
        val dialog = RexMeeAlertBuilder(host, actions = AlertActions(positive = SECONDARY, negative = DANGER))
            .setNegativeButton("取消") { _, _ -> danger++ }.create()
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, "删除") { _, _ -> cancel++ }
        dialog.show()
        sheet()
        val left = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        val right = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        assertTrue(left.parent is FlowFooter && left.parent === right.parent)
        assertTrue(left.right < right.left && left.height == right.height)
        assertEquals(colors.actionField(DANGER), left.surface().field)
        assertEquals(colors.actionField(SECONDARY), right.surface().field)
        right.text = "停止"
        right.performClick()
        idle()
        assertEquals(1, cancel)
        assertEquals(0, danger)
        val ui = HubWidgets(host, colors)
        if (!colors.darkTheme) {
            val back = SearchWidgets(host, colors).backAction("返回") {}
            assertEquals(colors.actionField(SECONDARY), back.surface().field)
            assertTrue(SurfaceInk.limits(back.surface().field).contrast(back.label("返回").currentTextColor) >= 4.5)
        }
        val ordinary = ui.action("取消", ORDINARY) {}
        assertNull(ordinary.surface().field.semanticBase)
        assertNotEquals(colors.actionField(SECONDARY), ordinary.surface().field)
        for (role in listOf(PRIMARY, SECONDARY, DANGER, STOP)) {
            val button = ui.action("相同文案", role) {}
            val field = colors.actionField(role)
            val drawable = button.surface()
            assertEquals(field, drawable.field)
            for ((mode, flags) in listOf(1 to intArrayOf(android.R.attr.state_enabled, android.R.attr.state_focused),
                3 to intArrayOf(android.R.attr.state_enabled, android.R.attr.state_pressed),
                2 to intArrayOf(android.R.attr.state_pressed), 0 to intArrayOf(android.R.attr.state_enabled))) {
                drawable.state = flags
                assertEquals(field.state(mode), drawable.active)
                // The global foreground is resolved before painting each frame.
                // Here the drawable state is injected directly, so explicitly run
                // that same reconciliation instead of checking a stale frame.
                SurfaceInk.reconcile(button,colors)
                assertEquals(drawable.active.foreground,button.currentTextColor)
                assertTrue("$role/$mode",SurfaceInk.limits(drawable.active).contrast(button.currentTextColor) >= 4.5)
            }
        }
    }

    @Test fun tmdbEditValidatesBeforeSaveAndClearRequiresExplicitConfirmation() = themes { host, colors ->
        val store = DiscoverySettingsStore(host)
        var changes = 0
        val settings = TmdbSettingsDialog(host, colors, store) { changes++ }
        settings.show()
        sheet().label("配置读取令牌").performClick()
        val edit = sheet()
        val save = edit.label("保存")
        val cancel = edit.label("取消")
        assertEquals(colors.actionField(PRIMARY), save.surface().field)
        assertEquals(colors.actionField(SECONDARY), cancel.surface().field)
        assertTrue(save.parent === cancel.parent && save.left > cancel.right)
        save.performClick()
        assertNotNull(edit.tree().filterIsInstance<android.widget.EditText>().single().error)
        cancel.performClick()
        idle()
        assertFalse(store.configured())
        assertEquals(0, changes)
        // Synthetic presence marker only. This test never requests or reads a token.
        host.getSharedPreferences("rexmee.discovery.v1", 0).edit().putString("tmdb_token_encrypted", "fixture").commit()
        settings.show()
        sheet().label("清除令牌").performClick()
        val review = sheet()
        assertEquals(colors.actionField(DANGER), review.label("清除").surface().field)
        review.label("取消").performClick()
        idle()
        assertTrue(store.configured())
        assertEquals(0, changes)
        sheet().label("清除令牌").performClick()
        sheet().label("清除").performClick()
        idle()
        assertFalse(store.configured())
        assertEquals(1, changes)
    }

    @Test fun providerFooterAndProgressUseActualControls() = themes { host, colors ->
        val store = AiSettingsStore(host)
        val root = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        host.setContentView(root)
        var toolbarAction: (() -> Unit)? = null
        val page = ProviderPage(host, colors, root, store, {}, {}, {}, { error(it) }) { _, _, action ->
            toolbarAction = action
        }
        page.render()
        root.label("添加服务商").performClick()
        sheet().tree().single { it.contentDescription == "OpenAI" }.performClick()
        idle()
        val save = root.label("保存")
        val cancel = root.label("取消")
        assertTrue(cancel.parent === save.parent && save.parent is FlowFooter)
        assertEquals(colors.actionField(SECONDARY), cancel.surface().field)
        assertEquals(colors.actionField(PRIMARY), save.surface().field)
        cancel.performClick()
        assertTrue(store.profiles().isEmpty())
        root.label("添加服务商").performClick()
        sheet().tree().single { it.contentDescription == "OpenAI" }.performClick()
        root.label("保存").performClick()
        assertEquals("OpenAI", store.profiles().single().name)
        fun deleteReview(): View {
            requireNotNull(toolbarAction).invoke()
            val row = sheet().tree().single { it.contentDescription == "删除" }
            assertNull(row.surface().field.semanticBase)
            row.performClick()
            return sheet()
        }
        deleteReview().label("取消").performClick()
        idle()
        assertEquals(1, store.profiles().size)
        val delete = deleteReview().label("删除")
        assertEquals(colors.actionField(DANGER), delete.surface().field)
        delete.performClick()
        idle()
        assertTrue(store.profiles().isEmpty())
        var stops = 0
        val progress = ExecutionProgress(host, "整理中", ExecutionStage("核验")) { stops++ }
        try {
            val stop = sheet().label("停止")
            assertEquals(colors.actionField(STOP), stop.surface().field)
            stop.performClick()
            assertFalse(stop.isEnabled)
            assertEquals("停止中", stop.text.toString())
            assertEquals(colors.actionField(STOP).state(2), stop.surface().active)
            stop.performClick()
            assertEquals(1, stops)
        } finally { progress.close() }
    }

    @Test fun signedPluginMenuCancelThenRevokeOnlyOnConfirmation() = themes { host, colors ->
        val root = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        host.setContentView(root)
        val store = ExtensionPackageStore(File(host.cacheDir, "test-trust-${colors.darkTheme}"))
        val preview = File("../../plugins/metadata/TMDB.rxp").inputStream().use { store.preview(it) }
        val installed = store.install(preview, approvePublisher = true)
        val manager = UnifiedPluginManager(SitePluginStore(host), DrivePluginStore(host), store)
        var changes = 0
        ExtensionPluginManagementPanel(host, store, manager, HostCapabilityDispatcher({ error("Unexpected execution") }))
            .show(root, HubWidgets(host, colors), { changes++ }, { error(it) })
        fun confirm(action: String = "撤销发布者信任"): View {
            root.tree().single { it.contentDescription == installed.manifest.name + " · 插件操作" }.performClick()
            val row = sheet().tree().single { it.contentDescription == action }
            assertNull(row.surface().field.semanticBase)
            row.performClick()
            return sheet()
        }
        val review = confirm()
        assertEquals(colors.actionField(if (colors.darkTheme) PRIMARY else DANGER), review.label("撤销信任").surface().field)
        assertEquals(colors.actionField(SECONDARY), review.label("取消").surface().field)
        review.label("取消").performClick()
        idle()
        assertTrue(store.all().single().publisherTrusted)
        assertEquals(0, changes)
        confirm().label("撤销信任").performClick()
        idle()
        assertFalse(store.all().single().publisherTrusted)
        assertEquals(1, changes)
        val uninstall = confirm("卸载").label("卸载")
        assertEquals(colors.actionField(DANGER), uninstall.surface().field)
        uninstall.performClick()
        idle()
        assertTrue(store.all().isEmpty())
        assertEquals(2, changes)
    }
}
