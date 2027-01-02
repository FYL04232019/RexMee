package com.rexmee.app.ui

import android.content.Context
import android.view.View
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Shared geometry for App-owned painted cards, never applied to page/sheet
 * outer layouts or the contents of an independently painted child card. */
internal object CardGeometry {
    const val INSET_DP = 12
    const val COMPONENT_DP = 12
    const val LINE_DP = 4
    const val ACTION_DP = 8
    fun px(context: Context, dp: Int) = context.rexDp(dp.toFloat()).toInt()

    // Both optical slots retain one physical pixel for native antialiasing.
    // This pixel is part of, not additional to, the visual inset/gap.
    private fun opticalSafety(view: View?): Int =
        when {
            view is OpticalFoldIndicator -> view.guard
            view?.embeddedChoice()?.isCompactVisualChoice() == true -> 1
            else -> 0
        }

    fun apply(view: View) {
        val inset = px(view.context, INSET_DP)
        // The clickable row owns the minimum height. Embedded selection controls
        // retain their own visual/interactive slot; add visual insets around
        // the content, not another 24dp around an already padded touch target.
        val horizontal = (view as? LinearLayout)?.takeIf { it.orientation == LinearLayout.HORIZONTAL }
        val embedded = horizontal?.let { row ->
            (0 until row.childCount).map(row::getChildAt)
                .filter { it.visibility != View.GONE && it.embeddedChoice() != null }
        }.orEmpty()
        val hasChoice = embedded.isNotEmpty()
        val visible = horizontal?.let { row ->
            (0 until row.childCount).map(row::getChildAt).filter { it.visibility != View.GONE }
        }.orEmpty()
        view.setPadding((inset-opticalSafety(visible.firstOrNull())).coerceAtLeast(0),
            if (hasChoice) 0 else inset,
            (inset-opticalSafety(visible.lastOrNull())).coerceAtLeast(0),
            if (hasChoice) 0 else inset)
        if (view is LinearLayout) layoutChildren(view)
        if (hasChoice && horizontal != null) {
            horizontal.isBaselineAligned = false
            horizontal.gravity = android.view.Gravity.CENTER_VERTICAL or
                (horizontal.gravity and android.view.Gravity.HORIZONTAL_GRAVITY_MASK)
            for (index in 0 until horizontal.childCount) {
                val child = horizontal.getChildAt(index)
                val lp = child.layoutParams as? LinearLayout.LayoutParams ?: continue
                val choice = child.embeddedChoice()
                val vertical = if (choice == null) inset else
                    choice.choiceVerticalInset(inset, lp.height.takeIf { it > 0 } ?: choice.selectionSlotHeight())
                if (lp.topMargin != vertical || lp.bottomMargin != vertical) {
                    lp.topMargin = vertical
                    lp.bottomMargin = vertical
                    child.layoutParams = lp
                }
            }
        }
    }

    /** Normalize visual gaps on direct painted-card contents. Bare nested text
     * stacks and rows are part of their parent; independently painted groups
     * and action areas retain their own geometry. */
    private fun layoutChildren(row: LinearLayout) {
        val children = (0 until row.childCount).map(row::getChildAt).filter { it.visibility != View.GONE }
        if (children.isEmpty() || row is InlineHeading) return
        if (row.orientation == LinearLayout.HORIZONTAL) {
            children.forEachIndexed { index, child ->
                val lp = child.layoutParams as? LinearLayout.LayoutParams ?: return@forEachIndexed
                val next = children.getOrNull(index + 1)
                val actionPair = child is Button && child !is CompoundButton && next is Button && next !is CompoundButton
                var gap = if (next == null) 0 else
                    (px(row.context, if (actionPair) ACTION_DP else COMPONENT_DP) -
                        opticalSafety(child) - opticalSafety(next)).coerceAtLeast(0)
                val previous = children.getOrNull(index-1)
                val besideGraphic = previous is ObjectCardIcon || previous is OpticalFoldIndicator ||
                    previous?.embeddedChoice() != null || previous is RexMeeArtworkView
                var start = if (besideGraphic) -OpticalSpacing.columnBearing(child) else 0
                if (previous != null && previous === children.first() && opticalSafety(previous) > 0 &&
                    previous.isClickable && (child.isClickable || child.isLongClickable)) {
                    val slot = previous.layoutParams as LinearLayout.LayoutParams
                    start = maxOf(start,px(row.context,48)-row.paddingLeft-slot.width-slot.rightMargin)
                    child.expandIndependentTouch(row)
                }
                if (besideGraphic && child is RexMeeTextView && !child.isTextSelectable && child.background == null)
                    VisualAlignment.groupedText(child)
                if (next != null && opticalSafety(next) > 0 && child is RexMeeTextView &&
                    child.gravity and android.view.Gravity.END == android.view.Gravity.END) {
                    gap = (gap - OpticalSpacing.trailing(child)).coerceAtLeast(0)
                }
                // Reserve only the part of the trailing hit region not covered
                // by the visual inset, ink and gap when its peer also acts.
                if (next != null && next === children.last() && next.isClickable && opticalSafety(next) > 0 &&
                    (child.isClickable || child.isLongClickable)) {
                    val slot = (next.layoutParams as LinearLayout.LayoutParams).width
                    gap = maxOf(gap,px(row.context,48)-slot-row.paddingRight)
                    val touch = px(row.context,48)
                    if (child.minimumWidth < touch) child.minimumWidth = touch
                    child.expandIndependentTouch(row)
                }
                if (lp.leftMargin != start || lp.rightMargin != gap) {
                    lp.leftMargin = start
                    lp.rightMargin = gap
                    child.layoutParams = lp
                }
                // Existing label columns sometimes use their own left padding as
                // the image gap. The parent now owns the gap instead.
                if (child is LinearLayout && child.background == null &&
                    child.orientation == LinearLayout.VERTICAL &&
                    child.paddingLeft > 0 && child.paddingRight == 0) {
                    child.setPadding(0, child.paddingTop, 0, child.paddingBottom)
                }
            }
        } else if (children.all { it is TextView && it !is Button && it !is EditText &&
                    it !is CompoundButton && it.background == null }) {
            children.forEachIndexed { index, child ->
                val lp = child.layoutParams as? LinearLayout.LayoutParams ?: return@forEachIndexed
                val gap = if (index == 0) 0 else px(row.context, LINE_DP)
                if (lp.topMargin != gap || lp.bottomMargin != 0) {
                    lp.topMargin = gap
                    lp.bottomMargin = 0
                    child.layoutParams = lp
                }
                if (child.paddingLeft == 0 && child.paddingRight == 0)
                    child.setPadding(0, 0, 0, 0)
            }
        }
        children.filterIsInstance<LinearLayout>()
            .filter { it.background == null && (it.orientation == LinearLayout.HORIZONTAL ||
                (0 until it.childCount).all { j -> it.getChildAt(j) is TextView }) }
            .forEach(::layoutChildren)
    }
}

internal fun View.applyCardGeometry() = CardGeometry.apply(this)

/** Used for standalone cards as well as grouped rows. Children added after
 * construction (including loading/expansion) receive the same spacing at measure. */
internal class RexMeeCardColumn(context: Context) : LinearLayout(context) {
    init { orientation = VERTICAL }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        applyCardGeometry()
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
