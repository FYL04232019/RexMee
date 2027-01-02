package com.rexmee.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.InsetDrawable
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import java.util.WeakHashMap

import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton

private data class ChoiceInk(val width: Int, val height: Int, val left: Int, val right: Int, val top: Int, val bottom: Int) {
    val visibleHeight get() = bottom - top
}
private val choiceInks = WeakHashMap<CompoundButton, ChoiceInk>()
private val selectionOnly = WeakHashMap<CompoundButton, Boolean>()
private val visualChoice = WeakHashMap<CompoundButton, Boolean>()

/** Measure the union of the native checked/unchecked outline at its
 * intrinsic size, not a hard-coded icon or theme-dependent inner padding. */
private fun nativeChoiceInk(native: Drawable): ChoiceInk {
    val w = native.intrinsicWidth.coerceAtLeast(1)
    val h = native.intrinsicHeight.coerceAtLeast(1)
    val originalState = native.state.copyOf()
    val originalBounds = Rect(native.bounds)
    val bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    var left = w
    var right = 0
    var top = h
    var bottom = 0
    try {
        native.setBounds(0,0,w,h)
        for (enabled in listOf(true,false)) for (checked in listOf(true,false)) {
            native.state = intArrayOf(if (enabled) android.R.attr.state_enabled else -android.R.attr.state_enabled,
                if (checked) android.R.attr.state_checked else -android.R.attr.state_checked)
            native.jumpToCurrentState()
            bitmap.eraseColor(Color.TRANSPARENT)
            native.draw(Canvas(bitmap))
            for (y in 0 until h) for (x in 0 until w) {
                if (Color.alpha(bitmap.getPixel(x,y)) > 16) {
                    left = minOf(left,x)
                    right = maxOf(right,x+1)
                    top = minOf(top,y)
                    bottom = maxOf(bottom,y+1)
                }
            }
        }
    } finally {
        native.state = originalState
        native.jumpToCurrentState()
        native.bounds = originalBounds
        bitmap.recycle()
    }
    // Legacy framework test graphics can return transparent pixels. Never
    // discard drawable bounds in that case; keep the entire native input.
    return ChoiceInk(w,h,if (left < w) left else 0,if (right > 0) right else w, if (bottom > top) top else 0, if (bottom > top) bottom else h)
}

/** The indicator may be the direct child or a holder (the click target).
 * Only indicator-only controls are recognized; labelled native choices are full rows. */
internal fun View.embeddedChoice(): CompoundButton? {
    val control = when (this) {
        is CompoundButton -> this
        is FrameLayout -> if (childCount == 1) getChildAt(0) as? CompoundButton else null
        else -> null
    }
    return control?.takeIf { selectionOnly.containsKey(it) }
}

internal fun CompoundButton.choiceVerticalInset(target: Int, slotHeight: Int): Int {
    val glyph = choiceInks[this] ?: return target
    return (target - (slotHeight - glyph.visibleHeight).coerceAtLeast(0) / 2).coerceAtLeast(0)
}

/** Keep the native stateful control drawable at the physical trailing edge
 * without forcing RTL (which is ignored when the application disables RTL). */
internal fun <T : CompoundButton> T.trailingChoice(colors: RexMeeColors): T = apply {
    val native = requireNotNull(buttonDrawable).mutate()
    // The platform drawable includes its own transparent inset. Retain its
    // intrinsic size and native state list; align the visible ink in a common slot rather
    // than setting a 24dp child View which clips the native drawing.
    val glyph = nativeChoiceInk(native)
    choiceInks[this] = glyph
    val slot = maxOf(context.rexDp(48f).toInt(), glyph.width)
    // Right-align the ACTUAL visible figure inside the slot. A negative
    // trailing inset moves only transparent native pixels out of the slot.
    // Keep a 1px safety margin for antialiasing and state changes.
    val right = 1 - (glyph.width - glyph.right)
    val left = slot - glyph.width - right
    // Remove only verified transparent vertical inset, keeping native bounds
    // and one physical pixel of safety on both edges. Never scale the glyph.
    val top = 1 - glyph.top
    val bottom = 1 - (glyph.height - glyph.bottom)
    val indicator = choiceDrawable(native, glyph, left, top, right, bottom)
    setButtonDrawable(null as android.graphics.drawable.Drawable?)
    setCompoundDrawablesWithIntrinsicBounds(null, null, indicator, null)
    compoundDrawablePadding = CardGeometry.px(context, CardGeometry.COMPONENT_DP)
    textDirection = View.TEXT_DIRECTION_FIRST_STRONG
    gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
    background = null
    backgroundTintList = null
    compoundDrawableTintList = ColorStateList.valueOf(colors.text)
    minimumHeight = context.rexDp(48f).toInt()
    applyCardGeometry()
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
        selectionOnly[this] = true
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setPadding(0, 0, 0, 0)
        compoundDrawablePadding = 0
        minimumWidth = selectionSlotWidth()
        minimumHeight = selectionSlotHeight()
    }

/** In a capsule the entire parent is the touch target. Keep the original
 * drawable bounds and align only the measured ink, including both states. */
internal fun CompoundButton.compactChoice(visualOnly: Boolean = false): CompoundButton = apply {
    require(selectionOnly[this] == true && !isClickable)
    compactChoiceDrawable(visualOnly)
    if (visualOnly) {
        visualChoice[this] = true
        minimumHeight = requireNotNull(compoundDrawables[2]).intrinsicHeight
    }
}

/** Compact ink only; the caller separately owns the touch rectangle. */
private fun CompoundButton.compactChoiceDrawable(visualOnly: Boolean) {
    val glyph = choiceInks.getValue(this)
    val native = requireNotNull((compoundDrawables[2] as InsetDrawable).drawable)
    val visible = glyph.right - glyph.left
    val width = if (visualOnly) visible + 2 else maxOf(context.rexDp(24f).toInt(), visible + 2)
    val start = (width - visible) / 2
    val inset = choiceDrawable(native, glyph, start - glyph.left, 1 - glyph.top,
        width - start - visible - (glyph.width - glyph.right), 1 - (glyph.height - glyph.bottom))
    setCompoundDrawablesWithIntrinsicBounds(null,null,inset,null)
    minimumWidth = width
}

/** The labelled header action owns its actual 48dp hit area, not a
 * second 48dp transparent drawable slot inside that hit area. */
internal fun <T : CompoundButton> T.compactLabelledChoice(): T = apply {
    compactChoiceDrawable(true)
    val ink = Rect()
    val label = text.toString()
    paint.getTextBounds(label,0,label.length,ink)
    val trailing = if (ink.isEmpty) 0 else kotlin.math.ceil(paint.measureText(label)).toInt() - ink.right
    compoundDrawablePadding = (CardGeometry.px(context,CardGeometry.COMPONENT_DP)-1-trailing).coerceAtLeast(0)
    setPadding(0,0,0,0)
    minimumWidth = CardGeometry.px(context,48)
    minimumHeight = CardGeometry.px(context,48)
}

/** Existing independent, empty-label checkbox retains its state/listeners.
 * Move its transparent hit volume out of the card's visual calculation. */
internal fun LinearLayout.addIndependentChoice(control: View) {
    val choice = control as? CompoundButton
    if (choice == null || choice.text.isNotEmpty() || !choiceInks.containsKey(choice)) {
        addView(control)
        return
    }
    selectionOnly[choice] = true
    visualChoice[choice] = true
    choice.compactChoiceDrawable(true)
    choice.compoundDrawablePadding = 0
    choice.setPadding(0,0,0,0)
    choice.minimumHeight = requireNotNull(choice.compoundDrawables[2]).intrinsicHeight
    addView(choice,LinearLayout.LayoutParams(choice.selectionSlotWidth(),choice.minimumHeight))
    minimumHeight = maxOf(minimumHeight,CardGeometry.px(context,48))
    choice.expandIndependentTouch(this)
}

internal fun CompoundButton.isCompactVisualChoice() = visualChoice[this] == true

internal fun LinearLayout.spaceChoiceCapsule(label: android.widget.TextView, indicator: CompoundButton) {
    val glyph = choiceInks.getValue(indicator)
    val spare = indicator.selectionSlotWidth() - (glyph.right - glyph.left)
    val pad = CardGeometry.px(context,CardGeometry.INSET_DP)
    val gap = CardGeometry.px(context,CardGeometry.COMPONENT_DP)
    val ink = Rect()
    val text = label.text.toString()
    label.paint.getTextBounds(text,0,text.length,ink)
    val trailing = if (ink.isEmpty) 0 else kotlin.math.ceil(label.paint.measureText(text)).toInt() - ink.right
    isBaselineAligned = false
    minimumHeight = maxOf(ChromeMetrics(context).bar, indicator.selectionSlotHeight())
    minimumWidth = ChromeMetrics(context).touch
    setPadding((pad - ink.left).coerceAtLeast(0),0,(pad - (spare - spare/2)).coerceAtLeast(0),0)
    label.gravity = Gravity.START or Gravity.CENTER_VERTICAL
    label.setPadding(0,0,(gap - spare/2 - trailing).coerceAtLeast(0),0)
}

internal fun CompoundButton.selectionSlotWidth(): Int =
    maxOf(minimumWidth, compoundDrawables[2]?.intrinsicWidth ?: 0)

internal fun CompoundButton.selectionSlotHeight(): Int =
    maxOf(context.rexDp(48f).toInt(), compoundDrawables[2]?.intrinsicHeight ?: 0)

internal fun FrameLayout.addCenteredSelection(indicator: CompoundButton) {
    addView(indicator, FrameLayout.LayoutParams(indicator.selectionSlotWidth(),
        indicator.selectionSlotHeight(), Gravity.CENTER))
}

internal fun LinearLayout.addSelectionIndicator(colors: RexMeeColors, checked: Boolean,
                                                multiple: Boolean = false): CompoundButton {
    val indicator = selectionIndicator(context, colors, checked, multiple).compactChoice(visualOnly = true)
    // The caller owns the entire row click, so this is a visual slot only.
    // Its measured height is the full native draw area after removing known
    // transparent inset; the surrounding card supplies the visual margins.
    val visualHeight = requireNotNull(indicator.compoundDrawables[2]).intrinsicHeight.coerceAtLeast(1)
    indicator.minimumHeight = visualHeight
    val holder = FrameLayout(context).apply {
        addView(indicator, FrameLayout.LayoutParams(indicator.selectionSlotWidth(), visualHeight, Gravity.CENTER))
    }
    addView(holder, LinearLayout.LayoutParams(indicator.selectionSlotWidth(), visualHeight))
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

// Draw the partial mark within the measured native unchecked square. Keep
// platform state, inset, surface tint, and touch geometry for all three states.
private fun CompoundButton.choiceDrawable(native: Drawable, glyph: ChoiceInk,
    left: Int, top: Int, right: Int, bottom: Int): InsetDrawable {
    if (this !is CheckBox) return InsetDrawable(native, left, top, right, bottom)
    return object : InsetDrawable(native, left, top, right, bottom) {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            super.draw(canvas)
            if (!isActivated) return
            val center = native.bounds.left + (glyph.left + glyph.right) / 2f
            val y = native.bounds.top + (glyph.top + glyph.bottom) / 2f
            val half = (glyph.right - glyph.left) / 4f
            paint.color = compoundDrawableTintList?.defaultColor ?: currentTextColor
            paint.strokeWidth = (glyph.visibleHeight / 9f).coerceAtLeast(1f)
            canvas.drawLine(center-half,y,center+half,y,paint)
        }
    }
}

internal fun CompoundButton.showChoice(value: ReviewChoice) {
    isChecked = value == ReviewChoice.ALL
    isActivated = value == ReviewChoice.PARTIAL
    if (android.os.Build.VERSION.SDK_INT >= 30) stateDescription = when (value) {
        ReviewChoice.NONE -> "未选择"
        ReviewChoice.PARTIAL -> "部分选择"
        ReviewChoice.ALL -> "已选择"
    }
    invalidate()
}
