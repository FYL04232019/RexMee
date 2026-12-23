package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.*
import com.rexmee.app.core.plugins.*
import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.storage.DiscoverySettingsStore
import com.rexmee.app.storage.LibraryMovieBindingStore
import io.mockk.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MediaCleanupUiTest {
    private val files = mutableListOf(
        QuarkDriveEntry("lib", "Library", true, null, null, "0"),
        QuarkDriveEntry("media", "Media", true, null, null, "0"))
    private val writes = mutableListOf<String>()
    private var panelForCancel: OrganizeWorkbenchPanel? = null
    private val reader: (String, Int, String?, String?) -> QuarkDrivePage = { id, _, _, _ ->
        val rows = files.filter { it.parentFid == id }
        QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ, rows, rows.size)
    }
    private val conflicts: PublicationConflicts = { targets, inventory ->
        OrganizeConflictRules.evaluate("""{"schemaVersion":1,"caseSensitive":false,
            "order":["batchConflict","occupied","incomplete","sameFile","available"]}""", targets, inventory)
    }

    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()
    private fun dialog() = ShadowDialog.getLatestDialog()
    private fun contents() = dialog()?.window?.decorView?.tree().orEmpty()
    private fun labels() = contents().filterIsInstance<TextView>().map { it.text.toString() }
    private fun await(predicate: () -> Boolean) {
        repeat(600) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(10)
        }
        error("Timed out: " + labels() + " writes=" + writes)
    }
    @Test fun cleanupLibrary() = exerciseCleanup("Library")
    @Test fun cleanupMedia() = exerciseCleanup("Media")

    @Test @Config(qualifiers = "w320dp-h568dp-night")
    fun cleanupLibraryDarkLarge() = exerciseCleanup("Library", true)

    private fun exerciseCleanup(area: String, dark: Boolean = false) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(if (dark) com.rexmee.app.R.style.RexMeeThemeDark else com.rexmee.app.R.style.RexMeeThemeLight)
        if (dark) {
            val res = activity.resources
            @Suppress("DEPRECATION")
            res.updateConfiguration(android.content.res.Configuration(res.configuration).apply { fontScale = 1.6f }, res.displayMetrics)
        }
        val directory = java.nio.file.Files.createTempDirectory("cleanup").toFile()
        val store = ExtensionPackageStore(directory)
        fun install(name: String) {
            val proposal = java.io.File("../../plugins/metadata/$name.rxp").inputStream().use { store.preview(it) }
            val installed = store.install(proposal, approvePublisher = true)
            store.setEnabled(installed.manifest.id, true)
        }
        install("MediaOrganizer")
        val id = "org.rexmee.media-cleanup"
        val root = if (area == "Media") "media" else "lib"
        val outside = if (root == "media") "lib" else "media"
        files.removeAll { it.parentFid != "0" }
        fun add(fid: String, name: String, parent: String = root, folder: Boolean = true) {
            files.add(QuarkDriveEntry(fid, name, folder, null, null, parent))
        }
        add("untouched", "大话西游", outside)
        add("empty", "大话西游")
        add("rootFile", "root.nfo", root, false)
        add("movies", "Movies")
        add("jp", "JP", "movies")
        add("aya", "阿雅与魔女", "jp")
        add("cn", "CN", "movies")
        add("filmFolder", "内层", "cn")
        add("movie", "trailer.ts", "filmFolder", false)
        add("residue", "西游记", "cn")
        add("nfo", "西游记.nfo", "residue", false)
        add("locked", "受保护后代")
        add("protected", "[保全] 海报.jpg", "locked", false)
        add("restricted", "[受限] 子目录", "locked")
        add("sibling", "无视频", "locked")
        add("pages", "次页视频")
        add("late", "扫描后变化")
        add("broken", "不完整")
        add("bad", "父级错误")
        var deep = "movies"
        repeat(40) { add("depth$it", "深层", deep); deep = "depth$it" }
        add("deepVideo", "tail.m2ts", deep, false)
        val drive = UnifiedPluginEntry(PluginFamily.DRIVE, "quark", "夸克", "1.6.0", true,
            capabilities = listOf("drive.folder.list", "drive.folder.trash").map { UnifiedPluginCapability(it) })
        val dispatcher = HostCapabilityDispatcher(registry = {
            val installed = store.find(id)
            UnifiedPluginRegistry(listOfNotNull(drive, installed?.let {
                UnifiedPluginEntry(PluginFamily.EXTENSION, id, "Media Cleanup", "1.0.0", it.enabled,
                    publisherFingerprint = it.publisherFingerprint,
                    capabilities = listOf(UnifiedPluginCapability("media.folder.cleanup")))
            }))
        }, verifiedEvidence = { if (it.family == PluginFamily.EXTENSION) store.find(id)?.packageHash else null })
        var cancel = false
        var switchSession = false
        val switched = java.util.concurrent.atomic.AtomicBoolean(false)
        var late = 0
        val reads = mutableListOf<String>()
        val provider = MediaCleanupProvider(store, dispatcher, { fid, page, cookie, agent ->
            reads.add(fid)
            if (switchSession && fid == root) switched.set(true)
            if (cancel) {
                val stopped = java.util.concurrent.CountDownLatch(1)
                activity.runOnUiThread {
                    panelForCancel!!.view.tree().first { it.contentDescription == "停止清理" }.performClick()
                    stopped.countDown()
                }
                check(stopped.await(5, java.util.concurrent.TimeUnit.SECONDS))
            }
            when (fid) {
                "pages" -> QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ,
                    listOf(QuarkDriveEntry("f$page", if (page == 1) "a.srt" else "sample.MKV",
                        false, null, null, fid)), 2, page == 1)
                "broken" -> QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ, emptyList(), 1)
                "bad" -> QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ,
                    listOf(QuarkDriveEntry("wrong", "x", false, null, null, outside)), 1)
                else -> {
                    if (fid == "late" && ++late == 2) add("new", "new.MP4", "late", false)
                    reader(fid, page, cookie, agent)
                }
            }
        }, submit = { fid ->
            writes.add(fid)
            files.removeAll { it.fid == fid }
            if (fid == "empty") error("lost response")
        })
        val panel = OrganizeWorkbenchPanel(activity, RexMeeColors.forDark(dark),
            readFolder = reader, onSuggestFilename = { error("unexpected") },
            onCheckConflicts = conflicts, mediaOrganizer = mockk(relaxed = true), cleanup = provider, cleanupSession = { if (switched.get()) "other" else area })
        panelForCancel = panel
        activity.setContentView(panel.view)
        panel.view.tree().first { it.contentDescription == area + "，进入资源库" }.performClick()
        await { !panel.isRunning() && panel.view.tree().any { it.contentDescription == "文件夹 大话西游" } }
        panel.showMoreActions()
        val expected = listOf("清理", "刷新") + (if (area == "Media") listOf("批量整理") else emptyList()) + "默认片名"
        assertTrue("更多操作" in labels())
        assertEquals(expected, labels().filter { it in expected || it.startsWith("扫描全部") })
        val menuRows = expected.map { title ->
            contents().filterIsInstance<TextView>().single { it.text.toString() == title }.parent as View
        }
        val palette = RexMeeDialogs.palette(activity)
        GroupedRowColors.reconcile(requireNotNull(menuRows.first().rootView))
        assertGroupColorSequence(menuRows, palette)
        for ((i, row) in menuRows.withIndex()) {
            val paint = (row.background as android.graphics.drawable.RippleDrawable).getDrawable(0)
                as android.graphics.drawable.GradientDrawable
            assertEquals(palette.groupFill(requireNotNull(GroupedRowColors.identityIndex(row))), paint.color!!.defaultColor)
            assertEquals(255, android.graphics.Color.alpha(paint.color!!.defaultColor))
            assertEquals(palette.groupInk(paint.color!!.defaultColor),
                row.tree().filterIsInstance<TextView>().first().currentTextColor)
            val outer = activity.rexDp(20f)
            val inner = activity.rexDp(4f)
            assertEquals(if (i == 0) outer else inner, paint.cornerRadii!![0], 0f)
            assertEquals(if (i == menuRows.lastIndex) outer else inner, paint.cornerRadii!![4], 0f)
            assertEquals(if (i == 0) 0 else activity.rexDp(2f).toInt(),
                (row.layoutParams as android.widget.LinearLayout.LayoutParams).topMargin)
        }
        contents().single { it.contentDescription == "刷新" && it.isClickable }.performClick()
        await { !panel.isRunning() }
        assertTrue(writes.isEmpty())
        fun tap() {
            panel.showMoreActions()
            assertFalse("清理空目录" in labels())
            assertFalse("本库无视频目录移入回收站" in labels())
            contents().single { it.contentDescription == "清理" && it.isClickable }.performClick()
            await { !panel.isRunning() && dialog()?.isShowing == true }
            dialog()?.dismiss()
        }
        try {
            tap()
            assertTrue(reads.isEmpty() && writes.isEmpty())
            install("MediaCleanup")
            store.setEnabled(id, false)
            tap()
            assertTrue(reads.isEmpty() && writes.isEmpty())
            store.setEnabled(id, true)
            cancel = true
            tap()
            assertTrue(reads.isNotEmpty() && writes.isEmpty())
            cancel = false
            switchSession = true
            tap()
            assertTrue(switched.get() && writes.isEmpty())
            switched.set(false)
            switchSession = false
            tap()
            assertEquals(listOf("empty", "jp", "residue", "sibling").sorted(), writes.sorted())
            assertFalse(outside in reads)
            assertTrue(late >= 2 && reads.count { it == "pages" } >= 2)
        } finally { panel.dispose(); directory.deleteRecursively() }
    }

}
