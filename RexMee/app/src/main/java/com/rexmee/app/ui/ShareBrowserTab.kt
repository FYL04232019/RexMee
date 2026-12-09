package com.rexmee.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.net.Uri
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession
import com.rexmee.app.core.SiteShareUrlDecoder

/** Browser-owned tab above the website dialog. The WebView stays at the source page. */
internal class ShareBrowserTab(private val activity: Activity) {
    private val browserPackage = CustomTabsClient.getPackageName(activity, null)
    private var session: CustomTabsSession? = null
    private val connection = object : CustomTabsServiceConnection() {
        override fun onCustomTabsServiceConnected(name: ComponentName, client: CustomTabsClient) {
            session = client.newSession(null)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            session = null
        }
    }
    private var bound = browserPackage?.let {
        try {
            CustomTabsClient.bindCustomTabsService(activity, it, connection)
        } catch (_: SecurityException) {
            false
        }
    } ?: false

    fun open(share: SiteShareUrlDecoder.Resolved): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        val currentSession = session
        val builder = CustomTabsIntent.Builder(currentSession)
            .setShowTitle(true)
        if (currentSession != null) {
            builder.setInitialActivityHeightPx((activity.resources.displayMetrics.heightPixels * 0.85f).toInt())
        }
        val tab = builder.build()
        browserPackage?.let(tab.intent::setPackage)
        return try {
            tab.launchUrl(activity, Uri.parse(share.url))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun close() {
        if (!bound) return
        bound = false
        activity.unbindService(connection)
        session = null
    }
}
