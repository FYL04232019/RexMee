package com.rexmee.app.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/**
 * Shared spacing contract for adjacent app-owned controls.
 *
 * Unlike inserting a spacer View, leftMargin leaves each button's own rounded background
 * untouched and does not create overlapping touch targets. Existing explicit gaps count
 * towards the required minimum, so no double spacing occurs.
 *
 * Text, icons, list contents, and regular navigation tabs are not modified.
 */
internal class RexMeeActionRow(context: Context) : LinearLayout(context) {
    private val minActionGap = (context.rexDp(8f) + 0.5f).toInt()

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        val index = indexOfChild(child)
        if (index < 1 || !child.isClickable) return
        val previous = getChildAt(index - 1)
        if (!previous.isClickable) return

        val before = previous.layoutParams as? LinearLayout.LayoutParams ?: return
        val after = child.layoutParams as? LinearLayout.LayoutParams ?: return
        val currentGap = before.rightMargin + after.leftMargin
        if (currentGap < minActionGap) {
            after.leftMargin += minActionGap - currentGap
            child.layoutParams = after
        }
    }
}
