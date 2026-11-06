package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.ScrollView

/**
 * One sizing/scroll shell for app-owned Android AlertDialogs.
 *
 * The original button callbacks, on-show validation, and confirmation gates
 * remain on the same Android AlertDialog. Do not use for the full-height
 * SourceAuthDialog official WebView or for bottom option sheets.
 */
internal class RexMeeAlertBuilder(private val host: Activity) : AlertDialog.Builder(host) {
    override fun setView(view: View): AlertDialog.Builder {
        // Android AlertDialog owns the fixed title and action-button panels.
        // Wrap non-scrollable forms so only the content moves if it exceeds 75%.
        val scroll = if (view is ScrollView) view else ScrollView(host).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            addView(view)
        }
        return super.setView(scroll)
    }

    override fun create(): AlertDialog = super.create().also { dialog ->
        // This does not use OnShowListener: callers may own it to validate a
        // token, CAPTCHA, user input, or a pending write before enabling save.
        RexMeeDialogs.installAlertSizing(host, dialog)
    }
}
