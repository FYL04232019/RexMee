package com.rexmee.app

import android.app.Application
import com.rexmee.app.core.RexMeeDiagnostics

/** Install persistent diagnostics before the first Activity is constructed. */
class RexMeeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        RetiredCloudState.clean(this)
        RexMeeDiagnostics.install(this)
        com.rexmee.app.core.QuarkDriveBrowser.initialize(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                RexMeeDiagnostics.saveCrash(thread, throwable)
            } catch (_: Throwable) { }
            if (previous != null) previous.uncaughtException(thread, throwable)
            else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }
}

/** Local-only retirement of the 0.7.97 journals. Unrelated keys survive even in shared stores. */
internal object RetiredCloudState {
    private val keys = mapOf(
        "rexmee.media.movie-match.v1" to emptySet(),
        "rexmee.library.movie-match.v1" to emptySet(),
        "rexmee_library_resource_policy_v1" to setOf("audit", "audit_seq"),
        "rexmee_quark_publication_v1" to setOf("pending", "pending_return"),
        "rexmee.quark.movie-organize.v1" to setOf("pending"),
        "rexmee.media.maintenance.v1" to setOf("pending"),
        "rexmee.media.empty.cleanup.v1" to setOf("pending_delete"),
        "rexmee.scrape.upload.v1" to setOf("pending"),
        "rexmee.scrape.image.replacement.v1" to setOf("pending"),
        "rexmee_quark_move_probe" to setOf("pending_move"),
        "rexmee_quark_organize_probe_v1" to setOf("pending")
    )
    fun clean(context: android.content.Context) {
        for ((store, retired) in keys) {
            val prefs = context.getSharedPreferences(store, 0)
            val edit = prefs.edit()
            var changed = false
            for ((key, value) in prefs.all) {
                if (key in retired || (store == "rexmee_library_resource_policy_v1" && key.startsWith("policy:")) ||
                    (store == "rexmee.media.movie-match.v1" && key.startsWith("tmdb:")) ||
                    (store == "rexmee.library.movie-match.v1" && key.startsWith("movie:"))) {
                    edit.remove(key)
                    changed = true
                } else if (store == "rexmee_quark_publication_v1" && key.startsWith("published:") && value is String) {
                    val row = runCatching { org.json.JSONObject(value) }.getOrNull() ?: continue
                    if (row.optString("type") == "MOVIE" && key == "published:" + row.optString("fileId")) {
                        edit.remove(key)
                        changed = true
                    } else if (row.optString("state") == "MEDIA_REVOKED_PENDING_RETURN") {
                        row.remove("revokedAt")
                        row.put("state", "MEDIA_PUBLISHED_VERIFIED")
                        edit.putString(key, row.toString())
                        changed = true
                    }
                }
            }
            if (changed) edit.commit()
        }
    }
}
