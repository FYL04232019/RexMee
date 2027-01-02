package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.ScrollView

/** The slots locate Android's existing views. Only the caller knows the operation. */
internal data class AlertActions(
    val positive: ActionRole? = null,
    val negative: ActionRole? = null,
    val neutral: ActionRole? = null,
    val darkPositive: ActionRole? = positive
)

/** Keeps Android's alert buttons and callbacks inside the shared bottom sheet. */
internal class RexMeeAlertBuilder(
    private val host: Activity,
    private val tone: FlowTone? = null,
    private val actions: AlertActions = AlertActions()
) : AlertDialog.Builder(host) {
    override fun setTitle(title: CharSequence?): AlertDialog.Builder {
        if (tone == null || title == null) return super.setTitle(title)
        return super.setCustomTitle(flowHeading(host, title, tone))
    }

    override fun setView(view: View): AlertDialog.Builder {
        // Android AlertDialog owns the fixed title and action-button panels.
        // Wrap forms so the body scrolls while the Android buttons remain visible.
        val scroll = if (view is ScrollView) view else ScrollView(host).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            addView(view)
        }
        SheetGeometry.alertBody(scroll)
        return super.setView(scroll)
    }

    override fun create(): AlertDialog = super.create().also { dialog ->
        // This does not use OnShowListener: callers may own it to validate a
        // token, CAPTCHA, user input, or a pending write before enabling save.
        RexMeeDialogs.installAlertSheet(host, dialog, actions)
    }
}
