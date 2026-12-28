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
