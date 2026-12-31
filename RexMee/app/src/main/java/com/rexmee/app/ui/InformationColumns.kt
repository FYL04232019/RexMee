package com.rexmee.app.ui

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Common short-field layout. Label width depends only on available row width,
 * not the text/action width. The optional action consumes only the trailing
 * part of the value region. Long labels/values/actions may wrap normally. */
internal class InformationColumns(context: Context, private val label: TextView,
    private val value: TextView, private val action: TextView? = null) : LinearLayout(context) {
    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        addView(label, LayoutParams(0, -2))
        addView(value, LayoutParams(0, -2, 1f))
        action?.let { addView(it, LayoutParams(-2, -2)) }
        applyCardGeometry()
    }

    private var stacked = false
    private var headingHeight = 0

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
        // Check actual available space AFTER trailing controls and font scaling.
        // Keep short rows aligned. A long value gets a full line of its own.
        stacked = inner > 0 && (value.measuredWidth == 0 || value.lineCount > 2 ||
            action != null && action.lineCount > 2)
        if (!stacked) return
        val freeHeight = MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED)
        val trailing = (2 until childCount).map(::getChildAt)
        val controls = trailing.filter { it !== action }.sumOf { it.measuredWidth }
        val textWidth = (inner - controls).coerceAtLeast(1)
        label.measure(MeasureSpec.makeMeasureSpec(if (action == null) textWidth else textWidth / 2,
            MeasureSpec.AT_MOST),freeHeight)
        action?.measure(MeasureSpec.makeMeasureSpec(textWidth - label.measuredWidth,MeasureSpec.EXACTLY),freeHeight)
        headingHeight = maxOf(label.measuredHeight,trailing.maxOfOrNull { it.measuredHeight } ?: 0)
        value.measure(MeasureSpec.makeMeasureSpec(inner,MeasureSpec.EXACTLY),freeHeight)
        setMeasuredDimension(measuredWidth,resolveSize(maxOf(minimumHeight,
            paddingTop + headingHeight + value.measuredHeight + paddingBottom),heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (!stacked) return super.onLayout(changed,l,t,r,b)
        fun place(child: android.view.View, x: Int) {
            val y = paddingTop + (headingHeight - child.measuredHeight) / 2
            child.layout(x,y,x + child.measuredWidth,y + child.measuredHeight)
        }
        place(label,paddingLeft)
        var right = width - paddingRight
        for (i in childCount - 1 downTo 2) {
            val child = getChildAt(i)
            right -= child.measuredWidth
            place(child,right)
        }
        val top = paddingTop + headingHeight
        value.layout(paddingLeft,top,width - paddingRight,top + value.measuredHeight)
    }
}
