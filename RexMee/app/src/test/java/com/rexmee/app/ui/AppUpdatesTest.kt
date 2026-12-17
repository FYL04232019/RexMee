package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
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
            {"name":"RexMee.apk","size":3,"digest":"sha256:$hash",
             "browser_download_url":"https://github.com/FYL04232019/RexMee/releases/download/v0.7.122/RexMee.apk"}]},
          {"tag_name":"v0.7.99","draft":false,"prerelease":false}
        ]""")
        assertNull(OfficialFeed.latest("0.7.122-m6") { rows })
        assertEquals("0.7.122", OfficialFeed.latest("0.7.9") { rows }?.version)
        rows.getJSONObject(4).getJSONArray("assets").getJSONObject(0).remove("digest")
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

    @Suppress("DEPRECATION")
    @Test fun laterManualRetryAndSettingsReturn() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        host.setTheme(com.rexmee.app.R.style.RexMeeThemeLight)
        var granted = false
        var requests = 0
        var verified = 0
        val updates = AppUpdates(host, { release }, Executor { it.run() }, { granted },
            { _, read ->
                requests++
                read(when (requests) {
                    1 -> "a"
                    2 -> "xyz"
                    else -> "abc"
                }.byteInputStream())
            }, { _, _ -> verified++ })
        updates.resume()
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
    }

    @Test fun cancellationRemovesPart() {
        val part = File.createTempFile("apk", ".part")
        assertThrows(IllegalStateException::class.java) {
            OfficialFeed.copy("abc".byteInputStream(), part, release) { error("cancel") }
        }
        assertFalse(part.exists())
    }
}
