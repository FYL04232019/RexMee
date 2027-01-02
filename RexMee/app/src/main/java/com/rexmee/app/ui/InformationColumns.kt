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
    private var stackedTop = 0
    private var stackedBottom = 0
    private val stackedLineGap get() = CardGeometry.px(context,CardGeometry.LINE_DP)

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
        val controls = trailing.filter { it !== action }.sumOf {
            it.measuredWidth + (it.layoutParams as LayoutParams).rightMargin +
                (it.layoutParams as LayoutParams).leftMargin
        }
        val gap = CardGeometry.px(context,CardGeometry.COMPONENT_DP)
        val textWidth = (inner - controls -
            (if (trailing.any { it !== action }) gap else 0) -
            (if (action != null) gap else 0)).coerceAtLeast(1)
        label.measure(MeasureSpec.makeMeasureSpec(if (action == null) textWidth else textWidth / 2,
            MeasureSpec.AT_MOST),freeHeight)
        action?.measure(MeasureSpec.makeMeasureSpec((textWidth - label.measuredWidth).coerceAtLeast(1),MeasureSpec.EXACTLY),freeHeight)
        // In compact selection rows CardGeometry moved the vertical insets to
        // the individual children. Stacked layout owns the real text insets.
        val inset = CardGeometry.px(context,CardGeometry.INSET_DP)
        val visualHeight = maxOf(label.measuredHeight,trailing.maxOfOrNull { it.measuredHeight } ?: 0)
        headingHeight = maxOf(visualHeight,if (trailing.any { it.embeddedChoice() != null })
            CardGeometry.px(context,48) else 0)
        stackedTop = maxOf(paddingTop,(inset-(headingHeight-visualHeight)/2).coerceAtLeast(0))
        stackedBottom = maxOf(paddingBottom,inset)
        value.measure(MeasureSpec.makeMeasureSpec(inner,MeasureSpec.EXACTLY),freeHeight)
        setMeasuredDimension(measuredWidth,resolveSize(maxOf(minimumHeight,
            stackedTop + headingHeight + stackedLineGap + value.measuredHeight + stackedBottom),heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (!stacked) return super.onLayout(changed,l,t,r,b)
        fun place(child: android.view.View, x: Int) {
            val y = stackedTop + (headingHeight - child.measuredHeight) / 2
            child.layout(x,y,x + child.measuredWidth,y + child.measuredHeight)
        }
        place(label,paddingLeft)
        var right = width - paddingRight
        for (i in childCount - 1 downTo 2) {
            val child = getChildAt(i)
            val lp = child.layoutParams as LayoutParams
            right -= child.measuredWidth + lp.rightMargin
            place(child,right)
            right -= lp.leftMargin
        }
        val top = stackedTop + headingHeight + stackedLineGap
        value.layout(paddingLeft,top,width - paddingRight,top + value.measuredHeight)
    }
}
