package com.rexmee.app.ui

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import kotlin.math.roundToInt

/** All layout distances start at the measured outer edge, including the ring. */
internal class ChromeMetrics(private val context: Context) {
    companion object {
        const val RING_DP = 4
        const val BAR_DP = 64
        const val RADIUS_DP = BAR_DP / 2f
    }
    private fun px(dp: Int) = context.rexDp(dp.toFloat()).roundToInt()
    val side = px(16)
    val gap = px(12)
    val bar = px(BAR_DP)
    val touch = px(48)
    val inset = px(RING_DP)
    val segmentPad = inset + px(3)
    val rest = bar + gap * 2
    val tail = rest + bar + gap
    val start = px(10) + bar + side
}

internal val RexMeeColors.chromeMaterial: Int
    get() = if (darkTheme) Color.argb(23,148,163,184) else Color.argb(97,255,255,255)

/** Retain the original measured View and touch bounds. Only the mesh moves
 * inward. Drawing the material underneath prevents a seam at fractional dp. */
internal class FloatingFace(context: Context, colors: RexMeeColors, val capsule: Boolean) {
    val inset = context.rexDp(ChromeMetrics.RING_DP.toFloat())
    private val material = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.chromeMaterial }
    private val edge = RectF()
    private var radius = 0f

    fun fit(rect: RectF, outerRadius: Float): Float {
        edge.set(rect)
        radius = outerRadius
        rect.inset(inset,inset)
        return (radius-inset).coerceAtLeast(0f)
    }

    fun draw(canvas: Canvas) = canvas.drawRoundRect(edge,radius,radius,material)
}

/** The selected destination is a single translucent fill over the active
 * navigation mesh. It is never registered as a caster or an ordinary card. */
internal class NavigationIndicator(colors: RexMeeColors) : GradientDrawable() {
    val material = colors.chromeMaterial
    init { setColor(material) }
    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        cornerRadius = minOf(bounds.width(),bounds.height()) / 2f
    }
}


/** Equal-height siblings include the measured ring. Measure natural widths
 * first, then give every visible sibling the largest required row height.
 * The nested action strip receives that same height from the header. */
internal fun android.widget.LinearLayout.equalizeChromeChildren(heightMeasureSpec: Int): Int {
    val children = (0 until childCount).map(::getChildAt).filter { it.visibility != android.view.View.GONE }
    if (children.isEmpty()) return measuredHeight
    val desired = maxOf(ChromeMetrics(context).bar, children.maxOf { it.measuredHeight })
    val available = when (android.view.View.MeasureSpec.getMode(heightMeasureSpec)) {
        android.view.View.MeasureSpec.UNSPECIFIED -> desired
        else -> (android.view.View.MeasureSpec.getSize(heightMeasureSpec) - paddingTop - paddingBottom).coerceAtLeast(0)
    }
    val height = minOf(desired,available)
    for (child in children) {
        child.measure(android.view.View.MeasureSpec.makeMeasureSpec(child.measuredWidth,android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(height,android.view.View.MeasureSpec.EXACTLY))
    }
    return height + paddingTop + paddingBottom
}
internal class ChromeActionStrip(context: Context) : android.widget.LinearLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        if (android.view.View.MeasureSpec.getMode(heightMeasureSpec) == android.view.View.MeasureSpec.EXACTLY) {
            val h = android.view.View.MeasureSpec.getSize(heightMeasureSpec)
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child.visibility != android.view.View.GONE)
                    child.measure(android.view.View.MeasureSpec.makeMeasureSpec(child.measuredWidth,android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(h,android.view.View.MeasureSpec.EXACTLY))
            }
        }
    }
}
