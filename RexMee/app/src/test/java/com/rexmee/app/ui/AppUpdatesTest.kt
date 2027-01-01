package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.LinearLayout
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.util.Locale
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AppUpdatesTest {
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val release = OfficialRelease("0.7.122", "更新说明", "fixture", 3, hash)

    @Test fun onlyHigherStableWithOfficialAsset() {
        val rows = JSONArray("""[
          {"tag_name":"dev-latest","draft":false,"prerelease":false},
          {"tag_name":"v2.0.0","draft":true,"prerelease":false},
          {"tag_name":"v1.0.0","draft":false,"prerelease":true},
          {"tag_name":"v0.7.122-beta","draft":false,"prerelease":false},
          {"tag_name":"v0.7.122","draft":false,"prerelease":false,"assets":[
            {"name":"RexMee.apk","size":3,"digest":"sha256:$hash"}]},
          {"tag_name":"v0.7.99","draft":false,"prerelease":false}
        ]""")
        assertNull(OfficialFeed.latest("0.7.122-m6") { rows })
        assertEquals("0.7.122", OfficialFeed.latest("0.7.9") { rows }?.version)
        val apk = rows.getJSONObject(4).getJSONArray("assets").getJSONObject(0)
        apk.remove("size")
        assertThrows(Exception::class.java) { OfficialFeed.latest("0.7.121") { rows } }
        apk.put("size", 3)
        apk.remove("digest")
        assertThrows(Exception::class.java) { OfficialFeed.latest("0.7.121") { rows } }
    }

    @Suppress("DEPRECATION")
    @Test fun identityAndCode() {
        fun info(code: Int, pkg: String = "com.rexmee.app", signature: String = "abcd") =
            PackageInfo().apply {
                packageName = pkg
                versionName = "0.7.122-m6"
                setLongVersionCode(code.toLong())
                signingInfo = io.mockk.mockk<android.content.pm.SigningInfo>()
                io.mockk.every { signingInfo!!.apkContentsSigners } returns arrayOf(Signature(signature))
            }
        verifyUpdate(info(270), info(271), release.version)
        for (bad in listOf(info(270), info(269), info(271,"other"), info(271,signature="aaaa"))) {
            assertThrows(IllegalArgumentException::class.java) { verifyUpdate(info(270), bad, release.version) }
        }
    }

    private fun tap(which: Int, label: String) {
        val alert = ShadowDialog.getLatestDialog() as AlertDialog
        val button = alert.getButton(which)
        assertEquals(label, button.text.toString())
        button.performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun aboutEntryStaysInApp() {
        val host = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        MainActivity::class.java.getDeclaredMethod("showAbout").apply { isAccessible = true }.invoke(host)
        fun find(v: View): View? {
            if (v is TextView && v.text.toString() == "检查更新") return v
            if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
            return null
        }
        var target = requireNotNull(find(requireNotNull(ShadowDialog.getLatestDialog()).window!!.decorView))
        while (!target.isClickable) target = target.parent as View
        target.performClick()
        tap(AlertDialog.BUTTON_NEGATIVE, "取消")
        assertNull(shadowOf(host).nextStartedActivity)
    }

    private fun find(root: View, predicate: (View) -> Boolean): View? {
        if (predicate(root)) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) {
            find(root.getChildAt(i), predicate)?.let { return it }
        }
        return null
    }

    private fun text(root: View, value: String) =
        find(root) { it is TextView && it.text.toString() == value } as? TextView

    private fun assertOffer(host: Activity, alert: AlertDialog,
                            latestLabel: String, packageLabel: String) {
        val root = alert.window!!.decorView
        assertTrue(alert.isShowing)
        assertNotNull(text(root, "发现新版本"))
        val newest = requireNotNull(text(root, latestLabel))
        val current = host.packageManager.getPackageInfo(host.packageName, 0)
            .versionName!!.substringBefore('-').trimStart('v', 'V')
        assertNotNull(text(root, "当前 v$current"))
        val packageTitle = requireNotNull(text(root, packageLabel))
        assertNotNull(text(root, "安装后自动删除安装包"))

        val palette = RexMeeDialogs.palette(host)
        val versions = newest.parent as LinearLayout
        val info = packageTitle.parent as LinearLayout
        val group = versions.parent as LinearLayout
        assertSame(group, info.parent)
        assertEquals(2, group.childCount)
        assertEquals(2, versions.childCount)
        assertEquals(2, info.childCount)
        GroupedRowColors.reconcile(root)
        assertGroupColorSequence(listOf(versions, info), palette)
        assertEquals(palette.groupInk(palette.groupFill(requireNotNull(GroupedRowColors.identityIndex(versions)))), newest.currentTextColor)
        assertTrue(newest.textSize > packageTitle.textSize)
        for ((row, expected) in listOf(versions, info).map { it to palette.groupFill(requireNotNull(GroupedRowColors.identityIndex(it))) }) {
            val shape = row.background as DiffuseDrawable
            assertEquals(expected, shape.color!!.defaultColor)
            assertEquals(0f, row.elevation, 0f)
            assertFalse(row.isClickable)
            val outer = host.rexDp(20f)
            val inner = host.rexDp(4f)
            val top = if (row === versions) outer else inner
            val bottom = if (row === versions) inner else outer
            assertArrayEquals(floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom),
                shape.cornerRadii, 0f)
        }
        assertEquals(host.rexDp(2f).toInt().coerceAtLeast(1),
            (info.layoutParams as LinearLayout.LayoutParams).topMargin)
        assertNull(find(root) { it is TextView && (it.text.contains("github.com") ||
            it.text.contains("更新说明") || it.text.contains("@fixture")) })
        assertNull(text(root, "已是最新版"))
        assertEquals("稍后", alert.getButton(-2).text.toString())
        assertEquals("更新", alert.getButton(-1).text.toString())
        assertNotEquals(View.VISIBLE, alert.getButton(-3)?.visibility ?: View.GONE)
    }

    @Test fun automaticLaunchOfferUsesSelectedApkMetadata() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val host = controller.get()
        val rows = JSONArray("""[
          {"tag_name":"v9.8.7","draft":false,"prerelease":false,
            "body":"## 更新说明 @fixture https://github.com/example/pull/1",
            "assets":[{"name":"SHA256SUMS.txt","size":42},
              {"name":"RexMee.apk","size":3670016,"digest":"sha256:$hash"}]}
        ]""")
        var downloads = 0
        val updates = AppUpdates(host, { current -> OfficialFeed.latest(current) { rows } },
            Executor { it.run() }, download = { _, _ -> downloads++ })
        MainActivity::class.java.getDeclaredField("appUpdates\$delegate").apply {
            isAccessible = true
        }.set(host, lazyOf(updates))
        controller.setup()
        shadowOf(Looper.getMainLooper()).idle()
        val alert = ShadowDialog.getLatestDialog() as AlertDialog
        assertOffer(host, alert, "v9.8.7", "安装包 · " +
            String.format(Locale.getDefault(), "%.2f MB", 3.5))
        assertEquals(0, downloads)
        tap(-2, "稍后")
        assertEquals("9.8.7", host.getSharedPreferences("app_updates", Activity.MODE_PRIVATE)
            .getString("later", null))
        assertEquals(0, downloads)
        assertNull(shadowOf(host).nextStartedActivity)
        controller.destroy()
    }

    @Test fun manualCheckFromNavigationShowsOnlyTheCurrentResult() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val host = controller.get()
        var checks = 0
        var requests = 0
        val next = release.copy(version = "9.8.6", size = 0, notes = "## 更新说明 @fixture https://github.com/example/pull/2")
        val updates = AppUpdates(host, {
            when (++checks) {
                1, 2, 6 -> null // automatic, manual current, manual current again
                3 -> error("offline") // manual failure
                4 -> next
                5 -> next.copy(version = "9.8.8", size = 3)
                else -> error("unexpected check")
            }
        }, Executor { it.run() }, download = { _, _ ->
            requests++
            error("fixture download failure")
        })
        MainActivity::class.java.getDeclaredField("appUpdates\$delegate").apply {
            isAccessible = true
        }.set(host, lazyOf(updates))
        controller.setup()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, checks)

        fun find(v: View, predicate: (View) -> Boolean): View? {
            if (predicate(v)) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) {
                find(v.getChildAt(i), predicate)?.let { return it }
            }
            return null
        }
        fun text(root: View, value: String) =
            find(root) { it is TextView && it.text.toString() == value } as? TextView
        fun manualCheck(): AlertDialog {
            val root = host.window.decorView
            requireNotNull(find(root) { it.contentDescription == "打开主菜单" }).performClick()
            val menu = requireNotNull(ShadowDialog.getLatestDialog())
            requireNotNull(find(menu.window!!.decorView) { it.contentDescription == "关于" && it.isClickable }).performClick()
            assertFalse(menu.isShowing)
            val about = requireNotNull(ShadowDialog.getLatestDialog())
            var target: View = requireNotNull(text(about.window!!.decorView, "检查更新"))
            while (!target.isClickable) target = target.parent as View
            target.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            return ShadowDialog.getLatestDialog() as AlertDialog
        }
        fun assertUpToDate(dialog: AlertDialog) {
            assertTrue(dialog.isShowing)
            val root = dialog.window!!.decorView
            assertNotNull(text(root, "检查更新"))
            val card = requireNotNull(text(root, "已是最新版"))
            val palette = RexMeeDialogs.palette(host)
            val status = card.background as DiffuseDrawable
            assertTrue(status.semanticStatus)
            assertEquals(FlowTone.DONE.fill(palette),status.color!!.defaultColor)
            assertEquals(palette.flowField(FlowTone.DONE),status.field)
            if (palette.darkTheme) assertTrue(status.field.strength().meets())
            else {
                val pixels = status.field.pixels()
                assertTrue(RenderedColorPolicy.diameter(pixels) <= RenderedColorPolicy.SEMANTIC_MAX_DISTANCE)
                assertTrue(pixels.all {
                    val tone = PerceptualTone.tone(it)
                    tone.l in 75.0..80.0 && tone.c in 35.0..50.0 && android.graphics.Color.alpha(it) == 255
                })
            }
            assertTrue(SurfaceInk.limits(status.field).contrast(card.currentTextColor) >= 4.5)
            assertEquals(status.field.foreground, card.currentTextColor)
            assertEquals(0f, card.elevation, 0f)
            assertFalse(card.isClickable)
            assertTrue(card.compoundDrawables.all { it == null })
            assertNull(text(root, "暂无更高的正式版本"))
            assertNull(text(root, "无法获取正式版本或校验信息"))
            assertNull(text(root, "发现新版本"))
            for (button in listOf(-1, -2, -3)) {
                assertNotEquals(View.VISIBLE, dialog.getButton(button)?.visibility ?: View.GONE)
            }
        }

        val current = manualCheck()
        assertUpToDate(current)
        current.dismiss()
        val failure = manualCheck()
        assertNotNull(text(failure.window!!.decorView, "应用更新"))
        assertNotNull(text(failure.window!!.decorView, "无法获取正式版本或校验信息"))
        assertNull(text(failure.window!!.decorView, "已是最新版"))
        assertEquals("重试", failure.getButton(-1).text.toString())
        tap(-2, "取消")
        val available = manualCheck()
        assertOffer(host, available, "v9.8.6", "安装包")
        assertNull(find(available.window!!.decorView) { it is TextView && it.text.startsWith("安装包 ·") })
        assertNull(text(available.window!!.decorView, "已是最新版"))
        assertEquals("更新", available.getButton(-1).text.toString())
        tap(-2, "稍后")
        assertEquals(0, requests)
        val knownSize = manualCheck()
        assertOffer(host, knownSize, "v9.8.8", "安装包 · 3 B")
        tap(-1, "更新")
        assertEquals(1, requests)
        val downloadFailure = ShadowDialog.getLatestDialog() as AlertDialog
        assertNotNull(text(downloadFailure.window!!.decorView, "下载失败，请检查网络或存储空间"))
        tap(-2, "取消")
        val currentAgain = manualCheck()
        assertUpToDate(currentAgain)
        assertEquals(6, checks)
        currentAgain.dismiss()
        assertNull(shadowOf(host).nextStartedActivity)
        controller.destroy()
    }

    @Test fun installedDigestAndCachedBytesMustBothMatch() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val folder = File(host.cacheDir, "app-updates").apply { mkdirs() }
        val target = File(folder, "$hash.apk").apply { writeText("xyz") }
        val installed = File(host.filesDir, "base.apk").apply { writeText("abc") }
        assertFalse(cleanupInstalledUpdate(host.cacheDir, installed))
        assertEquals("xyz", target.readText()) // identical file name alone is insufficient
        target.writeText("abc")
        installed.writeText("xyz")
        assertFalse(cleanupInstalledUpdate(host.cacheDir, installed))
        assertEquals("abc", target.readText()) // different installed package bytes
        installed.writeText("abc")
        assertTrue(cleanupInstalledUpdate(host.cacheDir, installed))
        assertFalse(target.exists())
        assertFalse(cleanupInstalledUpdate(host.cacheDir, installed))
    }

    @Suppress("DEPRECATION")
    @Test fun laterManualRetryAndSettingsReturn() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        host.setTheme(com.rexmee.app.R.style.RexMeeThemeLight)
        // Fixtures use exactly the same cache layout as shipped 0.7.122, and
        // the receiver below runs without creating or resuming a new Activity.
        val folder = File(host.cacheDir, "app-updates").apply { mkdirs() }
        val other = File(folder, "${"0".repeat(64)}.apk").apply { writeText("other") }
        val part = File(folder, "other.part").apply { writeText("part") }
        val manuallyDownloaded = File(host.cacheDir, "manual.apk").apply { writeText("abc") }
        val appData = File(host.filesDir, "keep.txt").apply { writeText("keep") }
        var granted = false
        var requests = 0
        var verified = 0
        val updates = AppUpdates(host, { release.copy(version = "0.7.123") }, Executor { it.run() }, { granted },
            { _, read ->
                requests++
                read(when (requests) {
                    1 -> "a"
                    2 -> "xyz"
                    else -> "abc"
                }.byteInputStream())
            }, { _, _ -> verified++ })
        updates.resume()
        assertTrue(other.isFile)
        assertTrue(part.isFile)
        tap(-2, "稍后")
        val last = ShadowDialog.getLatestDialog()
        updates.checkForRelease(false)
        assertSame(last, ShadowDialog.getLatestDialog())
        updates.checkForRelease(true)
        tap(-1, "更新")
        tap(-1, "重试")
        assertEquals(0, verified)
        assertNull(shadowOf(host).nextStartedActivity)
        tap(-1, "重试")
        val settings = requireNotNull(shadowOf(host).nextStartedActivity)
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, settings.action)
        assertEquals("package:" + host.packageName, settings.dataString)
        granted = true
        updates.resume()
        val installer = requireNotNull(shadowOf(host).nextStartedActivity)
        assertEquals(Intent.ACTION_INSTALL_PACKAGE, installer.action)
        assertEquals("content", installer.data?.scheme)
        assertEquals(3, requests)
        assertEquals(2, verified)
        val apk = File(folder, "$hash.apk")
        assertEquals("abc", apk.readText()) // handing off to the installer must not delete it
        val installed = File(host.filesDir, "installed-base.apk").apply { writeText("abc") }
        val receiver = AppUpdateInstalledReceiver().apply { worker = Executor { it.run() } }
        val context = object : ContextWrapper(host.applicationContext) {
            override fun getApplicationContext() = this
            override fun getApplicationInfo() = ApplicationInfo(super.getApplicationInfo()).apply {
                sourceDir = installed.path
            }
        }
        val info = host.packageManager.getReceiverInfo(ComponentName(host, AppUpdateInstalledReceiver::class.java), 0)
        assertFalse(info.exported)
        receiver.onReceive(context, Intent(Intent.ACTION_PACKAGE_REPLACED))
        assertTrue(apk.isFile)
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertFalse(apk.exists())
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED)) // idempotent
        assertEquals("other", other.readText())
        assertEquals("part", part.readText())
        assertEquals("abc", manuallyDownloaded.readText())
        assertEquals("abc", installed.readText())
        assertEquals("keep", appData.readText())
    }

    @Test fun downloadCanStopOnceWithoutOpeningInstaller() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        host.setTheme(com.rexmee.app.R.style.RexMeeThemeLight)
        var requests = 0
        var inspected = false
        val updates = AppUpdates(host, { release }, Executor { it.run() }, { true },
            { _, read ->
                requests++
                val sheet = requireNotNull(ShadowDialog.getLatestDialog())
                val root = requireNotNull(sheet.window).decorView
                val stop = requireNotNull(text(root,"停止"))
                val bar = find(root) { it is android.widget.ProgressBar } as android.widget.ProgressBar
                assertTrue(bar.isIndeterminate)
                read(object : java.io.ByteArrayInputStream("abc".toByteArray()) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (available() == 2) {
                            assertEquals(330, bar.progress)
                            assertNotNull(text(root,"已下载 33%"))
                            stop.performClick()
                            stop.performClick()
                            assertFalse(sheet.isShowing)
                        }
                        return super.read(b,off,minOf(1,len))
                    }
                })
            }, { _, _ -> inspected = true })
        updates.checkForRelease(true)
        tap(-1,"更新")
        assertEquals(1,requests)
        assertFalse(inspected)
        assertFalse(File(host.cacheDir,"app-updates/$hash.part").exists())
        assertNull(shadowOf(host).nextStartedActivity)
    }

    @Test fun cancellationRemovesPart() {
        val part = File.createTempFile("apk", ".part")
        assertThrows(IllegalStateException::class.java) {
            OfficialFeed.copy("abc".byteInputStream(), part, release) { error("cancel") }
        }
        assertFalse(part.exists())
    }
}
