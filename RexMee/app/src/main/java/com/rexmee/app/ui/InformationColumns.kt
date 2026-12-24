package com.rexmee.app.ui

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Common short-field layout. Label width depends only on available row width,
 * not the text/action width. The optional action consumes only the trailing
 * part of the value region. Long labels/values/actions may wrap normally. */
internal class InformationColumns(context: Context, private val label: TextView,
    value: TextView, private val action: TextView? = null) : LinearLayout(context) {
    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        addView(label, LayoutParams(0, -2))
        addView(value, LayoutParams(0, -2, 1f))
        action?.let { addView(it, LayoutParams(-2, -2)) }
        applyCardGeometry()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED)
            resources.displayMetrics.widthPixels else MeasureSpec.getSize(widthMeasureSpec)
        val inner = (width - paddingLeft - paddingRight).coerceAtLeast(0)
        // All 2/3-column rows at the same width have the same label edge.
        val labelWidth = (inner * .30f).toInt()
        (label.layoutParams as LayoutParams).width = labelWidth
        val actionLimit = (inner * .30f).toInt().coerceAtLeast(1)
        action?.let { if (it.maxWidth != actionLimit) it.maxWidth = actionLimit }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
