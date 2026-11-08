package com.rexmee.app

import android.app.Application
import com.rexmee.app.core.RexMeeDiagnostics

/** Install persistent diagnostics before the first Activity is constructed. */
class RexMeeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        RexMeeDiagnostics.install(this)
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
