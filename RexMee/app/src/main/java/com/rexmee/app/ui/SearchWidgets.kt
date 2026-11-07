package com.rexmee.app.ui

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/** UI-02: shared, theme-aware search widgets. Data and network operations stay in MainActivity. */
internal class SearchWidgets(private val context: Context, private val colors: RexMeeColors) {
    private fun px(dp: Int) = context.rexDp(dp.toFloat()).toInt()
    fun text(value: String, size: Float = 14f, bold: Boolean = false, secondary: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(if (secondary) colors.secondaryText else colors.text)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = true
            setLineSpacing(0f, 1.12f)
        }

    fun heading(value: String): TextView = text(value, 21f, true).apply {
        setPadding(0, px(7), 0, px(9))
    }

    fun caption(value: String): TextView = text(value, 12f, secondary = true)

    fun panel(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedFill(context, colors.surface, 16f)
        cleanSurfaceShadow(context, 1.5f)
        setPadding(px(16), px(16), px(16), px(16))
    }

    fun chip(value: String, highlighted: Boolean = false): TextView = text(value, 11f, highlighted).apply {
        setTextColor(if (highlighted) colors.accent else colors.secondaryText)
        background = roundedFill(context, if (highlighted) colors.selected else colors.subtle, 8f)
        setPadding(px(9), px(6), px(9), px(6))
        gravity = Gravity.CENTER_VERTICAL
    }

    fun chips(values: List<String>): HorizontalScrollView = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        val inner = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        values.distinct().filter { it.isNotBlank() }.take(6).forEach { value ->
            inner.addView(chip(value), LinearLayout.LayoutParams(-2, px(30)).apply { rightMargin = px(6) })
        }
        addView(inner)
    }

    fun action(value: String, prominent: Boolean = false, onClick: () -> Unit): Button =
        flatActionButton(context, value,
            if (prominent) colors.buttonText else colors.accent,
            if (prominent) colors.accent else colors.selected, 13f, onClick)

    /** Shared Material Symbols return control for the Search detail screen. */
    fun backAction(label: String, onClick: () -> Unit): LinearLayout =
        HubWidgets(context, colors).backAction(label, onClick)

    fun input(hintValue: String, current: String): EditText = flatTextInput(context, colors).apply {
        hint = hintValue
        setSingleLine(true)
        setText(current)
    }

    fun resultTitle(value: String): TextView = text(value, 15f, true).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }

    fun divider(): View = View(context).apply { setBackgroundColor(colors.outline) }

    // Match Sources/Drives: adjacent clickable controls never share a visual edge.
    fun row(): LinearLayout = RexMeeActionRow(context)
}
