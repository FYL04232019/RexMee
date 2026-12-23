package com.rexmee.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton

/** Common native choice appearance. The leading content is LTR even though
 * the platform compound button is laid out on the trailing edge. */
internal fun <T : CompoundButton> T.trailingChoice(colors: RexMeeColors): T = apply {
    layoutDirection = View.LAYOUT_DIRECTION_RTL
    textDirection = View.TEXT_DIRECTION_FIRST_STRONG
    gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
    background = null
    backgroundTintList = null
    buttonTintList = ColorStateList.valueOf(colors.text)
    minimumHeight = context.rexDp(48f).toInt()
    setPadding(context.rexDp(12f).toInt(), context.rexDp(6f).toInt(),
        context.rexDp(12f).toInt(), context.rexDp(6f).toInt())
}

internal fun radioChoice(context: Context, colors: RexMeeColors, label: String,
                         checked: Boolean = false): RadioButton =
    RadioButton(context).trailingChoice(colors).apply {
        text = label
        textSize = 15f
        isChecked = checked
        isSelected = checked
    }

/** For rows with multiple text fields or separate browsing actions.
 * Visual indicator itself is not a second action; the caller owns semantics. */
internal fun selectionIndicator(context: Context, colors: RexMeeColors,
                                checked: Boolean, multiple: Boolean): CompoundButton =
    (if (multiple) CheckBox(context) else RadioButton(context)).apply {
        isChecked = checked
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        minimumWidth = 0
        minimumHeight = 0
        setPadding(0, 0, 0, 0)
        background = null
        buttonTintList = ColorStateList.valueOf(colors.text)
    }

internal fun LinearLayout.addSelectionIndicator(colors: RexMeeColors, checked: Boolean,
                                                multiple: Boolean = false): CompoundButton {
    val indicator = selectionIndicator(context, colors, checked, multiple)
    val hitSize = context.rexDp(48f).toInt()
    val indicatorSize = context.rexDp(24f).toInt()
    val holder = FrameLayout(context).apply {
        addView(indicator, FrameLayout.LayoutParams(indicatorSize, indicatorSize, Gravity.CENTER))
    }
    addView(holder, LinearLayout.LayoutParams(hitSize, hitSize))
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.isCheckable = true
            info.isChecked = indicator.isChecked
        }
    }
    if (android.os.Build.VERSION.SDK_INT >= 30) stateDescription = if (checked) "已选择" else "未选择"
    return indicator
}
