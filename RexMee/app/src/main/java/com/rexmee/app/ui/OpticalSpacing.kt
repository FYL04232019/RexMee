package com.rexmee.app.ui

import android.content.Context
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Only adjacent ink shares this gap. A weighted column still owns its free
 * space, and independent surfaces continue to use their own outer bounds. */
internal object OpticalSpacing {
    fun gap(view: View) = CardGeometry.px(view.context,CardGeometry.COMPONENT_DP)

    private fun bounds(view: TextView, text: String) = Rect().apply {
        view.paint.getTextBounds(text,0,text.length,this)
    }

    fun trailing(label: TextView): Int {
        val text = label.text.toString()
        val ink = bounds(label,text)
        return if (ink.isEmpty) 0 else ceil(label.paint.measureText(text)).toInt() - ink.right
    }

    fun leading(label: TextView): Int {
        val value = label.text.toString()
        if (value.isEmpty()) return 0
        return bounds(label,value.substring(0,value.offsetByCodePoints(0,1))).left
    }

    // For left-aligned title/subtitle columns, the closest line defines the
    // edge. Surfaces and editable fields retain their own content padding.
    fun columnBearing(view: View): Int {
        if (view.background != null) return 0
        if (view is RexMeeTextView && !view.isTextSelectable)
            return leading(view).coerceIn(0,gap(view))
        if (view !is LinearLayout || view.orientation != LinearLayout.VERTICAL) return 0
        return (0 until view.childCount).map(view::getChildAt)
            .filter { it.visibility == View.VISIBLE }.minOfOrNull(::columnBearing) ?: 0
    }

    // Use the actual wrapped lines, including the font fallback selected by
    // TextPaint. Do not shift the text viewport, truncate it or change tracking.
    fun ink(label: TextView): Rect {
        val layout = label.layout ?: return Rect()
        val text = layout.text.toString()
        val rect = Rect()
        val baseline = label.baseline - layout.getLineBaseline(0)
        for (i in 0 until layout.lineCount) {
            val line = text.substring(layout.getLineStart(i),layout.getLineEnd(i)).trimEnd()
            if (line.isEmpty()) continue
            val part = bounds(label,line)
            part.offset(label.totalPaddingLeft + layout.getLineLeft(i).roundToInt(),
                baseline + layout.getLineBaseline(i))
            rect.union(part)
        }
        return rect
    }
}

/** The arrow can be GONE while a page is constructed. Measure this pair on
 * every layout, after title, selection, font or visibility changes. */
internal class InlineHeading(context: Context) : LinearLayout(context) {
    init {
        orientation = HORIZONTAL
        isBaselineAligned = false
        gravity = Gravity.CENTER_VERTICAL
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val children = (0 until childCount).map(::getChildAt).filter { it.visibility != GONE }
        val arrow = children.firstOrNull() as? OpticalFoldIndicator
        val label = children.firstOrNull { it is RexMeeTextView } as? TextView
        val gap = OpticalSpacing.gap(this)
        if (label != null) {
            (label.layoutParams as LayoutParams).rightMargin = if (label === children.last()) 0 else gap
        }
        if (arrow == null || label == null) return super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        val lp = arrow.layoutParams as LayoutParams
        lp.rightMargin = (gap - arrow.guard - OpticalSpacing.leading(label)).coerceAtLeast(0)
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        val ink = OpticalSpacing.ink(label)
        if (!ink.isEmpty) {
            val adjusted = (gap - arrow.guard - ink.left).coerceAtLeast(0)
            if (adjusted != lp.rightMargin) {
                lp.rightMargin = adjusted
                super.onMeasure(widthMeasureSpec,heightMeasureSpec)
            }
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed,left,top,right,bottom)
        val arrow = getChildAt(0) as? OpticalFoldIndicator ?: return
        if (arrow.visibility != View.VISIBLE) return
        val label = getChildAt(1) as? RexMeeTextView ?: return
        val ink = OpticalSpacing.ink(label)
        if (ink.isEmpty) return
        val center = label.top + ink.exactCenterY()
        val y = (center - arrow.height / 2f).roundToInt().coerceIn(0,(height-arrow.height).coerceAtLeast(0))
        arrow.offsetTopAndBottom(y-arrow.top)
    }
}

/** Status feedback stacks the symbol above the label. Account for the font
 * ascent and the icon's guard once, without padding out the original viewport. */
internal class SymbolCaption(context: Context) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        val icon = getChildAt(0) as OpticalFoldIndicator
        val label = getChildAt(1) as RexMeeTextView
        val lp = label.layoutParams as LayoutParams
        val gap = OpticalSpacing.gap(this) - icon.guard - OpticalSpacing.ink(label).top
        if (gap != lp.topMargin) {
            lp.topMargin = gap
            super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        }
    }
}
