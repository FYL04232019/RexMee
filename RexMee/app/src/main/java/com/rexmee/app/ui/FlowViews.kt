package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import kotlin.math.roundToInt
import android.widget.LinearLayout
import android.widget.TextView

internal enum class FlowTone {
    PREVIEW, ACTIVE, DONE, WARNING, ERROR;
    fun fill(palette: RexMeeColors) = palette.flowFill(this)
}

/** Paint only foregrounds on the grouped surface. Nested badges, independent
 * buttons, image tiles and input fields keep their own contrasting surfaces.
 * No business view/listener or displayed value is replaced. */
private fun View.paintGroupForeground(ink: Int, disabledInk: Int, root: Boolean = true) {
    if (!root && background != null && this !is android.widget.CompoundButton) return
    when (this) {
        is TextView -> {
            setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(disabledInk, ink)))
            if (this is android.widget.CompoundButton) {
                buttonTintList = ColorStateList.valueOf(if (isEnabled) ink else disabledInk)
            }
            if (this is android.widget.EditText) setHintTextColor(ink)
            else {
                setSingleLine(false)
                maxLines = Int.MAX_VALUE
                ellipsize = null
            }
        }
        is android.widget.ImageView -> if (colorFilter != null) setColorFilter(ink)
        is ViewGroup -> for (i in 0 until childCount) getChildAt(i).paintGroupForeground(ink, disabledInk, false)
    }
}

internal fun View.flowBlock(tone: FlowTone, palette: RexMeeColors) {
    fun px(n: Int) = context.rexDp(n.toFloat()).toInt()
    removeSurfaceShadow()
    elevation = 0f
    stateListAnimator = null
    background = roundedFill(context, tone.fill(palette), 20f)
    minimumHeight = maxOf(minimumHeight, px(48))
    setPadding(px(14), px(10), px(14), px(10))
    paintGroupForeground(palette.flowInk(), palette.flowInk())
}

internal fun HubWidgets.groupRow(row: View, index: Int, count: Int, current: Boolean = false,
                                 role: GroupRole = GroupRole.LIST): LinearLayout.LayoutParams {
    val ctx = row.context
    val palette = rowPalette()
    val outer = ctx.rexDp(20f).toFloat()
    val inner = ctx.rexDp(4f).toFloat()
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    val shape = GradientDrawable().apply {
        setColor(when {
            !row.isEnabled -> palette.groupDisabledFill(role)
            current -> palette.groupSelectedFill(role)
            else -> palette.groupFill(role)
        })
        cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
    }
    row.removeSurfaceShadow()
    row.elevation = 0f
    row.stateListAnimator = null
    row.minimumHeight = maxOf(row.minimumHeight, ctx.rexDp(48f).toInt())
    row.isSelected = current
    row.backgroundTintList = null
    row.background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape, null)
    row.paintGroupForeground(if (row.isEnabled) palette.groupInk(role) else palette.groupDisabledInk(),
        if (row.isEnabled) palette.groupInk(role) else palette.groupDisabledInk())
    return LinearLayout.LayoutParams(-1, -2).apply {
        if (index > 0) topMargin = ctx.rexDp(2f).toInt().coerceAtLeast(1)
    }
}

internal fun styleFlowButtons(dialog: AlertDialog, palette: RexMeeColors) {
    val buttons = listOfNotNull(dialog.getButton(AlertDialog.BUTTON_NEUTRAL), dialog.getButton(AlertDialog.BUTTON_NEGATIVE),
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)).filter { it.visibility != View.GONE }
    val original = buttons.firstOrNull()?.parent as? ViewGroup ?: return
    if (original is FlowFooter || buttons.any { it.parent !== original }) return
    val container = original.parent as? ViewGroup ?: return
    val index = container.indexOfChild(original)
    val footer = FlowFooter(original.context).apply { id = original.id }
    // Keep AlertController's actual buttons, including their listeners and enabled state.
    for (button in buttons) {
        val primary = button === dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        original.removeView(button)
        footer.addView(button, -2, -2)
        button.paintFlowAction(palette, primary)
    }
    container.removeViewAt(index)
    container.addView(footer, index, original.layoutParams.apply {
        width = -1
        height = -2
    })
}

/** Own the painted bounds independently of the platform button bar and its spacer. */
internal fun flowActions(palette: RexMeeColors, primary: android.widget.TextView,
                         cancel: android.widget.TextView? = null): ViewGroup =
    FlowFooter(primary.context).apply {
        listOfNotNull(cancel, primary).forEach {
            it.paintFlowAction(palette, it === primary)
            addView(it, -2, -2)
        }
    }

private fun android.widget.TextView.paintFlowAction(palette: RexMeeColors, primary: Boolean) {
        apply {
            fun px(dp: Int) = context.rexDp(dp.toFloat()).roundToInt()
            setSingleLine(false)
            maxLines = Int.MAX_VALUE
            ellipsize = null
            gravity = Gravity.CENTER
            textSize = 15f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            includeFontPadding = false
            stateListAnimator = null
            elevation = 0f
            backgroundTintList = null
            val ink = if (primary) palette.buttonText else palette.secondaryActionInk()
            setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(Color.argb(140, Color.red(ink), Color.green(ink), Color.blue(ink)), ink)))
            background = RippleDrawable(ColorStateList.valueOf(palette.selected),
                roundedFill(context, if (primary) palette.accent else palette.secondaryActionFill(), 999f),
                roundedFill(context, Color.WHITE, 999f))
            val pad = px(16)
            setPadding(pad, px(6), pad, px(6))
            minHeight = px(48)
            minimumHeight = minHeight
            minWidth = px(48)
            minimumWidth = minWidth
        }
}

private class FlowFooter(context: android.content.Context) : ViewGroup(context) {
    private val gap = context.rexDp(8f).roundToInt()
    private val side = context.rexDp(16f).roundToInt()
    private var stacked = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limit = MeasureSpec.getSize(widthMeasureSpec)
        val available = (limit - 2 * side).coerceAtLeast(0)
        val maxWidth = MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST)
        val natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        var total = 0
        var tallest = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.measure(maxWidth, natural)
            total += child.measuredWidth + if (i == 0) 0 else gap
            tallest = maxOf(tallest, child.measuredHeight)
        }
        stacked = total > available
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.measure(MeasureSpec.makeMeasureSpec(child.measuredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(tallest, MeasureSpec.EXACTLY))
        }
        val height = 2 * gap + if (stacked) childCount * tallest + (childCount - 1) * gap else tallest
        // AlertDialogLayout reserves this height before assigning space to the scroll body.
        if (minimumHeight != height) minimumHeight = height
        setMeasuredDimension(limit, resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var end = width - side
        var bottom = height - gap
        for (i in childCount - 1 downTo 0) {
            val child = getChildAt(i)
            child.layout(end - child.measuredWidth, bottom - child.measuredHeight, end, bottom)
            if (stacked) bottom = child.top - gap else end = child.left - gap
        }
    }
}

internal fun flowHeading(host: Activity, title: CharSequence, tone: FlowTone): LinearLayout {
    val palette = RexMeeDialogs.palette(host)
    val margin = host.rexDp(16f).toInt()
    return LinearLayout(host).apply {
        setPadding(margin, margin / 2, margin, margin / 2)
        addView(TextView(host).apply {
            text = title
            textSize = 19f
            setTextColor(palette.text)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
            flowBlock(tone, palette)
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }, LinearLayout.LayoutParams(-1, -2))
    }
}

internal fun transferPreview(host: Activity, colors: RexMeeColors, path: String,
                             names: List<String>, warning: String? = null): View {
    val ui = HubWidgets(host, colors)
    fun px(n: Int) = host.rexDp(n.toFloat()).roundToInt()
    return ui.column().apply {
        setPadding(px(16), px(8), px(16), px(8))
        ui.group(this, listOf(ui.field("目标目录", path, GroupRole.TARGET)), GroupRole.TARGET)
        val count = ui.groupText("待转存 ${names.size} 项", GroupRole.PLAN, 16f, true).apply {
            setPadding(px(12), px(8), px(12), px(8))
        }
        ui.group(this, listOf(count) + names.map { name ->
            ui.groupText(name, GroupRole.PLAN).apply { setPadding(px(12), px(8), px(12), px(8)) }
        }, GroupRole.PLAN)
        warning?.let { addView(ui.caption(it).apply { flowBlock(FlowTone.WARNING, colors) }) }
    }
}
