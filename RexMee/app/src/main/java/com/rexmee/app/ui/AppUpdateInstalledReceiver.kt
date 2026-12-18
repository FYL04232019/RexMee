package com.rexmee.app.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.io.File
import java.util.concurrent.Executor

/** The new package receives this protected broadcast after Android replaces it. */
class AppUpdateInstalledReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val completion = goAsync()
        val app = context.applicationContext
        try {
            worker.execute {
                try {
                    cleanupInstalledUpdate(app.cacheDir, File(app.applicationInfo.sourceDir))
                } catch (_: Exception) {
                    // Unreadable, absent or mismatched APK: leave the cache untouched.
                } finally {
                    completion?.finish()
                }
            }
        } catch (_: Exception) {
            completion?.finish()
        }
    }

    internal var worker: Executor = Executor { Thread(it, "RexMee-update-cleanup").start() }
}

/** 0.7.122 already uses app-updates/<sha256>.apk, with no pending-install record.
 * Derive that exact path from the installed bytes and verify the cached bytes too.
 * Never scan the directory, follow a symlink, or touch an APK elsewhere. */
internal fun cleanupInstalledUpdate(cacheDir: File, installedApk: File): Boolean {
    val folder = File(cacheDir.canonicalFile, "app-updates")
    if (!folder.isDirectory || folder.canonicalFile != folder || !installedApk.isFile) return false
    val hash = OfficialFeed.sha256(installedApk)
    val apk = File(folder, "$hash.apk")
    if (!apk.isFile || apk.canonicalFile != apk || apk == installedApk.canonicalFile ||
        apk.length() != installedApk.length()) return false
    if (OfficialFeed.sha256(apk) != hash) return false
    return apk.delete()
}
