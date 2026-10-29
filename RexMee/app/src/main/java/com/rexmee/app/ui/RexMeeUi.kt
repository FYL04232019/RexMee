package com.rexmee.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.EditText
import android.view.View
import android.widget.Button
import com.rexmee.app.core.RexMeeDestinations

/** UI-01 color tokens. Light/dark use the exact same geometry. */
internal data class RexMeeColors(
    val background: Int, val surface: Int, val subtle: Int,
    val text: Int, val secondaryText: Int, val accent: Int,
    val outline: Int, val selected: Int, val buttonText: Int
) {
    companion object {
        fun forDark(dark: Boolean) = if (dark) RexMeeColors(
            Color.rgb(9, 19, 35), Color.rgb(17, 31, 49), Color.rgb(25, 43, 64),
            Color.rgb(244, 248, 255), Color.rgb(170, 187, 207), Color.rgb(62, 156, 255),
            Color.rgb(47, 66, 86), Color.rgb(23, 66, 113), Color.WHITE
        ) else RexMeeColors(
            Color.rgb(246, 247, 249), Color.WHITE, Color.rgb(239, 244, 250),
            Color.rgb(22, 34, 52), Color.rgb(103, 117, 134), Color.rgb(22, 105, 242),
            Color.rgb(225, 233, 241), Color.rgb(228, 240, 255), Color.WHITE
        )
    }
}

internal fun Context.rexDp(dp: Float): Float = dp * resources.displayMetrics.density

/** Flat surface primitive: no outline, shadow, inset or duplicate backing layer. */
internal fun roundedFill(context: Context, fill: Int, radius: Float = 14f): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = context.rexDp(radius)
    }

/** All app-owned EditText widgets share a borderless, focus-aware single-layer fill. */
internal fun flatTextInput(context: Context, colors: RexMeeColors): EditText = EditText(context).apply {
    textSize = 15f
    setTextColor(colors.text)
    setHintTextColor(colors.secondaryText)
    backgroundTintList = null
    background = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), roundedFill(context, colors.selected, 12f))
        addState(intArrayOf(), roundedFill(context, colors.subtle, 12f))
    }
    backgroundTintList = null
    minHeight = context.rexDp(48f).toInt()
    minimumHeight = context.rexDp(48f).toInt()
    val h = context.rexDp(12f).toInt()
    val v = context.rexDp(10f).toInt()
    setPadding(h, v, h, v)
}

/**
 * Single source of truth for every app-owned action button. Android Material's
 * default Button carries a StateListAnimator even when elevation is assigned 0;
 * when the view changes state that animator may reapply a raised shadow.
 *
 * Keep exactly one borderless rounded fill and a clipped, flat pressed ripple.
 * System AlertDialog action buttons are intentionally not restyled here.
 */
internal fun flatActionButton(
    context: Context, value: String, ink: Int, fill: Int,
    fontSizeSp: Float = 13f, onClick: () -> Unit
): Button = Button(context).apply {
    text = value
    isAllCaps = false
    textSize = fontSizeSp
    setTextColor(ink)
    minWidth = 0
    minimumWidth = 0
    minHeight = context.rexDp(48f).toInt()
    minimumHeight = context.rexDp(48f).toInt()

    // The native widget has a themed animator and background tint of its own.
    stateListAnimator = null
    elevation = 0f
    translationZ = 0f
    backgroundTintList = null
    background = RippleDrawable(
        ColorStateList.valueOf(Color.argb(34, Color.red(ink), Color.green(ink), Color.blue(ink))),
        roundedFill(context, fill, 12f),
        roundedFill(context, Color.WHITE, 12f)
    )
    backgroundTintList = null
    setOnClickListener { onClick() }
}

/**
 * Native 24×24dp outline icons used by all five destinations.
 *
 * Geometry and stroke widths are specified in a normalized 24-unit coordinate
 * space. Canvas is scaled once to density — NEVER scale the Paint's strokeWidth
 * as well. UI-01 did both, producing oversized, almost-solid icons on phones.
 */
internal class RexMeeTabIcon(context: Context, private val destination: Int, private val ink: Int) : View(context) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        strokeWidth = 1.8f // 24-unit design coordinates; canvas applies density once
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val unit = context.rexDp(1f)
        val saved = canvas.save()
        canvas.translate((width - 24f * unit) / 2f, (height - 24f * unit) / 2f)
        canvas.scale(unit, unit)
        when (destination) {
            RexMeeDestinations.SEARCH -> {
                canvas.drawCircle(10.8f, 10.8f, 7.0f, line)
                canvas.drawLine(16f, 16f, 21f, 21f, line)
            }
            RexMeeDestinations.SOURCES -> {
                // Globe: one unambiguous icon for all resource websites.
                canvas.drawCircle(12f, 12f, 9f, line)
                canvas.drawOval(8f, 3f, 16f, 21f, line)
                canvas.drawLine(3f, 12f, 21f, 12f, line)
            }
            RexMeeDestinations.DRIVES -> {
                val cloud = Path().apply {
                    moveTo(7f, 19f)
                    cubicTo(4.3f, 19f, 2.5f, 17.2f, 2.5f, 14.6f)
                    cubicTo(2.5f, 12.3f, 4.2f, 10.3f, 6.5f, 10f)
                    cubicTo(7.5f, 6.6f, 10.6f, 4.8f, 13.7f, 5.5f)
                    cubicTo(16.2f, 6.1f, 18f, 8.1f, 18.2f, 10.5f)
                    cubicTo(20.4f, 10.9f, 21.5f, 12.5f, 21.5f, 14.8f)
                    cubicTo(21.5f, 17.3f, 19.8f, 19f, 17.2f, 19f)
                    close()
                }
                canvas.drawPath(cloud, line)
            }
            RexMeeDestinations.ORGANIZE -> {
                // Folder outline with a tab; no filled block geometry.
                val folder = Path().apply {
                    moveTo(3f, 7.5f)
                    cubicTo(3f, 6.2f, 4f, 5.2f, 5.3f, 5.2f)
                    lineTo(9.2f, 5.2f)
                    lineTo(11.7f, 7.7f)
                    lineTo(18.7f, 7.7f)
                    cubicTo(20f, 7.7f, 21f, 8.7f, 21f, 10f)
                    lineTo(21f, 18.1f)
                    cubicTo(21f, 19.4f, 20f, 20.4f, 18.7f, 20.4f)
                    lineTo(5.3f, 20.4f)
                    cubicTo(4f, 20.4f, 3f, 19.4f, 3f, 18.1f)
                    close()
                }
                canvas.drawPath(folder, line)
            }
            RexMeeDestinations.AI -> {
                // Small constellation of simple 4-point sparkles, not a star badge.
                val large = Path().apply {
                    moveTo(14f, 4.5f)
                    lineTo(16.1f, 9.9f)
                    lineTo(21.5f, 12f)
                    lineTo(16.1f, 14.1f)
                    lineTo(14f, 19.5f)
                    lineTo(11.9f, 14.1f)
                    lineTo(6.5f, 12f)
                    lineTo(11.9f, 9.9f)
                    close()
                }
                val small = Path().apply {
                    moveTo(5f, 2.5f); lineTo(5.7f, 4.3f)
                    lineTo(7.5f, 5f); lineTo(5.7f, 5.7f)
                    lineTo(5f, 7.5f); lineTo(4.3f, 5.7f)
                    lineTo(2.5f, 5f); lineTo(4.3f, 4.3f); close()
                }
                canvas.drawPath(large, line)
                canvas.drawPath(small, line)
                canvas.drawLine(5f, 18f, 5f, 21f, line)
                canvas.drawLine(3.5f, 19.5f, 6.5f, 19.5f, line)
            }
        }
        canvas.restoreToCount(saved)
    }
}

/** Navigation drawer glyph: standard 24-unit 3-stroke menu, same stroke weight as tab icons. */
internal class RexMeeMenuIcon(context: Context, ink: Int) : View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        strokeWidth = 1.8f
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val unit = context.rexDp(1f)
        val saved = canvas.save()
        canvas.translate((width - 24f * unit) / 2f, (height - 24f * unit) / 2f)
        canvas.scale(unit, unit)
        for (y in floatArrayOf(6.5f, 12f, 17.5f)) canvas.drawLine(4f, y, 20f, y, stroke)
        canvas.restoreToCount(saved)
    }
}

/** Browser toolbar: five 24-unit outlines; no large textual button backplates. */
internal enum class BrowserAction { CLOSE, BACK, FORWARD, RELOAD, EXTERNAL }
internal class RexMeeBrowserIcon(context: Context, private val action: BrowserAction, ink: Int) : View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        strokeWidth = 1.8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val unit = context.rexDp(1f)
        val save = canvas.save()
        canvas.translate((width - 24f * unit) / 2f, (height - 24f * unit) / 2f)
        canvas.scale(unit, unit)
        when (action) {
            BrowserAction.CLOSE -> {
                canvas.drawLine(5f, 5f, 19f, 19f, stroke)
                canvas.drawLine(19f, 5f, 5f, 19f, stroke)
            }
            BrowserAction.BACK -> {
                canvas.drawLine(19f, 12f, 5f, 12f, stroke)
                canvas.drawLine(11f, 6f, 5f, 12f, stroke)
                canvas.drawLine(5f, 12f, 11f, 18f, stroke)
            }
            BrowserAction.FORWARD -> {
                canvas.drawLine(5f, 12f, 19f, 12f, stroke)
                canvas.drawLine(13f, 6f, 19f, 12f, stroke)
                canvas.drawLine(19f, 12f, 13f, 18f, stroke)
            }
            BrowserAction.RELOAD -> {
                canvas.drawArc(4f, 4f, 20f, 20f, -45f, 290f, false, stroke)
                canvas.drawLine(19f, 4.8f, 20.2f, 10f, stroke)
                canvas.drawLine(20.2f, 10f, 15f, 8.9f, stroke)
            }
            BrowserAction.EXTERNAL -> {
                canvas.drawLine(13f, 5f, 20f, 5f, stroke)
                canvas.drawLine(20f, 5f, 20f, 12f, stroke)
                canvas.drawLine(20f, 5f, 10f, 15f, stroke)
                val box = Path().apply {
                    moveTo(17f, 14.5f); lineTo(17f, 19f)
                    lineTo(5f, 19f); lineTo(5f, 7f); lineTo(9.5f, 7f)
                }
                canvas.drawPath(box, stroke)
            }
        }
        canvas.restoreToCount(save)
    }
}
