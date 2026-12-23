package com.rexmee.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.InsetDrawable
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton

/** Keep the native stateful control drawable at the physical trailing edge
 * without forcing RTL (which is ignored when the application disables RTL). */
internal fun <T : CompoundButton> T.trailingChoice(colors: RexMeeColors): T = apply {
    val native = requireNotNull(buttonDrawable).mutate()
    // The platform drawable includes its own transparent inset. Retain its
    // intrinsic size and native state list; center it in a common slot rather
    // than setting a 24dp child View which clips the native drawing.
    val nativeWidth = native.intrinsicWidth.coerceAtLeast(1)
    val slot = maxOf(context.rexDp(48f).toInt(), nativeWidth)
    val left = (slot - nativeWidth) / 2
    val indicator = InsetDrawable(native, left, 0, slot - nativeWidth - left, 0)
    setButtonDrawable(null as android.graphics.drawable.Drawable?)
    setCompoundDrawablesWithIntrinsicBounds(null, null, indicator, null)
    compoundDrawablePadding = context.rexDp(8f).toInt()
    textDirection = View.TEXT_DIRECTION_FIRST_STRONG
    gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
    background = null
    backgroundTintList = null
    compoundDrawableTintList = ColorStateList.valueOf(colors.text)
    minimumHeight = context.rexDp(48f).toInt()
    setPadding(context.rexDp(12f).toInt(), context.rexDp(6f).toInt(),
        context.rexDp(12f).toInt(), context.rexDp(6f).toInt())
}

/** Tint the original native indicator regardless of whether it is a standalone
 * button drawable or has been moved to the right of the row's label. */
internal fun CompoundButton.tintChoice(ink: Int) {
    val color = ColorStateList.valueOf(ink)
    if (buttonDrawable == null && compoundDrawables[2] != null) {
        if (compoundDrawableTintList?.defaultColor != ink) compoundDrawableTintList = color
    } else if (buttonTintList?.defaultColor != ink) buttonTintList = color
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
    (if (multiple) CheckBox(context) else RadioButton(context)).trailingChoice(colors).apply {
        isChecked = checked
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setPadding(0, 0, 0, 0)
        compoundDrawablePadding = 0
        minimumWidth = selectionSlotWidth()
        minimumHeight = selectionSlotHeight()
    }

internal fun CompoundButton.selectionSlotWidth(): Int =
    maxOf(context.rexDp(48f).toInt(), compoundDrawables[2]?.intrinsicWidth ?: 0)

internal fun CompoundButton.selectionSlotHeight(): Int =
    maxOf(context.rexDp(48f).toInt(), compoundDrawables[2]?.intrinsicHeight ?: 0)

internal fun FrameLayout.addCenteredSelection(indicator: CompoundButton) {
    addView(indicator, FrameLayout.LayoutParams(indicator.selectionSlotWidth(),
        indicator.selectionSlotHeight(), Gravity.CENTER))
}

internal fun LinearLayout.addSelectionIndicator(colors: RexMeeColors, checked: Boolean,
                                                multiple: Boolean = false): CompoundButton {
    val indicator = selectionIndicator(context, colors, checked, multiple)
    val holder = FrameLayout(context).apply { addCenteredSelection(indicator) }
    addView(holder, LinearLayout.LayoutParams(indicator.selectionSlotWidth(),
        indicator.selectionSlotHeight()))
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
