package com.rexmee.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.view.Gravity
import android.widget.Button
import android.widget.TextView

/**
 * Shared text-control alignment. Android's Gravity.CENTER centers a font line
 * box, not its visible ink. Preserve the complete measured text, padding,
 * baseline API and background; translate only the drawing of a plain,
 * non-editable, non-selectable single line. Multiline text retains the native
 * layout and baseline behavior; the container grows rather than cropping it.
 */
internal object VisualAlignment {
    fun correction(view: TextView): Pair<Float,Float> {
        val line = view.layout ?: return 0f to 0f
        // Scrolling/transform safety belongs to the affected axis. Native
        // single-line transformations can preserve the actual text exactly.
        if (view.editableText != null || view.lineCount != 1 || view.isTextSelectable ||
            view.compoundDrawables.any { it != null } ||
            view.text.isNullOrBlank() || view.text is android.text.Spanned) return 0f to 0f
        val vertical = view.gravity and Gravity.VERTICAL_GRAVITY_MASK
        val horizontal = Gravity.getAbsoluteGravity(view.gravity,view.layoutDirection) and Gravity.HORIZONTAL_GRAVITY_MASK
        if (vertical != Gravity.CENTER_VERTICAL && horizontal != Gravity.CENTER_HORIZONTAL) return 0f to 0f
        val value = view.text.toString()
        val transformed = view.transformationMethod?.getTransformation(view.text,view)?.toString() ?: value
        // Layout's Ellipsizer may replace characters with ellipsis/fillers in
        // toString(). Use unchanged source text and the actual ellipsis range.
        if (value.isBlank() || transformed != value || line.getParagraphDirection(0) != 1 ||
            java.text.Bidi.requiresBidi(value.toCharArray(),0,value.length) ||
            (line.getEllipsisCount(0) == 0 && line.text.toString().trimEnd('\n') != value)) return 0f to 0f
        val visible = if (line.getEllipsisCount(0) > 0) {
            val start = line.getEllipsisStart(0)
            val end = (start + line.getEllipsisCount(0)).coerceAtMost(value.length)
            if (start !in 0..end) return 0f to 0f
            value.substring(0,start) + "…" + value.substring(end)
        } else value
        val ink = Rect()
        view.paint.getTextBounds(visible,0,visible.length,ink)
        if (ink.isEmpty) return 0f to 0f
        val middleX = (view.compoundPaddingLeft + view.width - view.compoundPaddingRight) / 2f
        val middleY = (view.compoundPaddingTop + view.height - view.compoundPaddingBottom) / 2f
        val left = view.totalPaddingLeft + line.getLineLeft(0) - view.scrollX
        val actualX = left + (ink.left + ink.right) / 2f
        val baseline = view.baseline - view.scrollY
        val actualY = baseline + (ink.top + ink.bottom) / 2f
        // Limit correction in font units and require the new ink to fit
        // inside both the text area and the view. Never translate the clip
        // to bring an offscreen layout back into view.
        fun safe(delta: Float, start: Float, end: Float, low: Int, high: Int) =
            if (kotlin.math.abs(delta) <= view.textSize * 0.25f &&
                start + delta >= low && end + delta <= high) delta else 0f
        val dx = if (horizontal == Gravity.CENTER_HORIZONTAL &&
            line.getEllipsisCount(0) == 0)
            safe(middleX - actualX,left + ink.left,left + ink.right,
                view.compoundPaddingLeft,view.width - view.compoundPaddingRight) else 0f
        val dy = if (vertical == Gravity.CENTER_VERTICAL && view.scrollY == 0)
            safe(middleY - actualY,baseline + ink.top.toFloat(),baseline + ink.bottom.toFloat(),
                view.compoundPaddingTop,view.height - view.compoundPaddingBottom) else 0f
        return dx to dy
    }

    /** Footer controls retain native Button instances and listeners. Use one
     * optical offset for the entire single-line row (same font/size) so the
     * baseline remains identical, even for labels with different glyphs. */
    fun footerControls(controls: List<TextView>, basePad: Int) {
        val offsets = controls.mapNotNull { v ->
            val line = v.layout ?: return@mapNotNull null
            if (line.lineCount != 1 || line.getEllipsisCount(0) != 0 || v.text.isNullOrBlank() ||
                v.text is android.text.Spanned || v.isTextSelectable || v.scrollX != 0 || v.scrollY != 0 ||
                v.transformationMethod != null || line.getParagraphDirection(0) != 1) return@mapNotNull null
            val value = line.text.toString()
            if (java.text.Bidi.requiresBidi(value.toCharArray(),0,value.length)) return@mapNotNull null
            val bounds = Rect().apply { v.paint.getTextBounds(value,0,value.length,this) }
            if (bounds.isEmpty) return@mapNotNull null
            val top = line.getLineBaseline(0) + bounds.top - line.height / 2f
            val bottom = line.getLineBaseline(0) + bounds.bottom - line.height / 2f
            top to bottom
        }
        val offset = if (offsets.size == controls.size && offsets.isNotEmpty())
            (-(offsets.minOf { it.first } + offsets.maxOf { it.second }) / 2f).let {
                kotlin.math.round(it).toInt().coerceIn(-basePad,basePad)
            } else 0
        for (v in controls) {
            (v as? RexMeeTextView)?.centerDrawing = false
            (v as? RexMeeButton)?.centerDrawing = false
            if (v.paddingTop != basePad + offset || v.paddingBottom != basePad - offset)
                v.setPadding(v.paddingLeft,basePad+offset,v.paddingRight,basePad-offset)
        }
    }

    // For grouped single text rows, preserve the caller's horizontal semantics.
    // The row owns touch size, so extra height belongs equally above and below.
    fun groupedText(view: TextView) {
        if (view is android.widget.EditText || view is android.widget.CompoundButton) return
        view.gravity = (view.gravity and Gravity.VERTICAL_GRAVITY_MASK.inv()) or Gravity.CENTER_VERTICAL
    }
}

internal class RexMeeTextView(context: Context) : TextView(context) {
    var centerDrawing = true
    override fun onDraw(canvas: Canvas) {
        val (x,y) = if (centerDrawing) VisualAlignment.correction(this) else (0f to 0f)
        if (x == 0f && y == 0f) return super.onDraw(canvas)
        val save = canvas.save()
        canvas.translate(x,y)
        super.onDraw(canvas)
        canvas.restoreToCount(save)
    }
}

internal class RexMeeButton(context: Context) : Button(context) {
    var centerDrawing = true
    override fun onDraw(canvas: Canvas) {
        val (x,y) = if (centerDrawing) VisualAlignment.correction(this) else (0f to 0f)
        if (x == 0f && y == 0f) return super.onDraw(canvas)
        val save = canvas.save()
        canvas.translate(x,y)
        super.onDraw(canvas)
        canvas.restoreToCount(save)
    }
}
