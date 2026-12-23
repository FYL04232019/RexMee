package com.rexmee.app.ui

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ImageView

/** The parent owns the full click target and accessibility state. */
internal fun foldIndicator(context: Context, ink: Int): ImageView =
    materialSymbolView(context, com.rexmee.app.R.drawable.ms_chevron_right, ink).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
        // The existing 960 viewport has a 480px wide glyph after rotation.
        // Compensate its 6dp optical right inset, without shrinking the 24dp view.
        translationX = context.rexDp(6f)
        showFoldState(false)
    }

internal fun ImageView.showFoldState(expanded: Boolean) {
    rotation = if (expanded) -90f else 90f
}
internal fun ImageView.foldIndicatorParams() = LinearLayout.LayoutParams(
    context.rexDp(24f).toInt(), context.rexDp(24f).toInt())
