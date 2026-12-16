package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

internal enum class FlowTone(val light: Int, val dark: Int) {
    PREVIEW(0xD0F4EE, 0x144741),
    ACTIVE(0xDCE9FF, 0x223D63),
    DONE(0xDCF5D7, 0x20472C),
    WARNING(0xFFE9BC, 0x543917),
    ERROR(0xFFE1DF, 0x592B31);

    fun fill(palette: RexMeeColors) =
        (if (Color.luminance(palette.surface) < .5f) dark else light) or Color.BLACK
}

internal fun View.flowBlock(tone: FlowTone, palette: RexMeeColors) {
    fun px(n: Int) = context.rexDp(n.toFloat()).toInt()
    background = roundedFill(context, tone.fill(palette), 14f)
    setPadding(px(14), px(10), px(14), px(10))
}

internal fun HubWidgets.groupRow(row: View, index: Int, count: Int): LinearLayout.LayoutParams {
    val ctx = row.context
    val palette = rowPalette()
    val outer = ctx.rexDp(20f).toFloat()
    val inner = ctx.rexDp(4f).toFloat()
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    val shape = GradientDrawable().apply {
        setColor(palette.subtle)
        cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
    }
    row.removeSurfaceShadow()
    row.elevation = 0f
    row.stateListAnimator = null
    row.minimumHeight = maxOf(row.minimumHeight, ctx.rexDp(48f).toInt())
    row.background = RippleDrawable(ColorStateList.valueOf(palette.selected), shape, null)
    return LinearLayout.LayoutParams(-1, -2).apply {
        if (index > 0) topMargin = ctx.rexDp(2f).toInt().coerceAtLeast(1)
    }
}

internal fun styleFlowButtons(dialog: AlertDialog, palette: RexMeeColors) {
    for (id in intArrayOf(AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_POSITIVE)) {
        val button = dialog.getButton(id) ?: continue
        val primary = id == AlertDialog.BUTTON_POSITIVE
        button.apply {
            fun px(dp: Int) = context.rexDp(dp.toFloat()).toInt()
            // AlertController may impose a fixed height, weight and inset background.
            (parent as? LinearLayout)?.apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                isBaselineAligned = false
                showDividers = LinearLayout.SHOW_DIVIDER_NONE
                layoutParams = layoutParams.apply { height = -2 }
            }
            (layoutParams as? LinearLayout.LayoutParams)?.let {
                it.width = -2
                it.height = -2
                it.weight = 0f
                it.gravity = Gravity.CENTER_VERTICAL
                it.setMargins(0, 0, 0, 0)
                it.marginStart = if (primary) px(8) else 0
                it.marginEnd = 0
                layoutParams = it
            }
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
            val ink = if (!primary) palette.accent else if (Color.luminance(palette.accent) > .35f)
                Color.BLACK else Color.WHITE
            setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(Color.argb(140, Color.red(ink), Color.green(ink), Color.blue(ink)), ink)))
            background = RippleDrawable(ColorStateList.valueOf(palette.selected),
                if (primary) roundedFill(context, palette.accent, 999f) else null,
                roundedFill(context, Color.WHITE, 999f))
            val pad = px(if (primary) 20 else 10)
            setPadding(pad, px(6), pad, px(6))
            minHeight = px(48)
            minimumHeight = minHeight
            minWidth = px(if (primary) 112 else 48)
            minimumWidth = minWidth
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
