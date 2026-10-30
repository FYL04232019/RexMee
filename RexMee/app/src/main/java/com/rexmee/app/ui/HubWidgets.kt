package com.rexmee.app.ui

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.FrameLayout

/** UI-03: theme-aware panels shared by Sources, Drives, Organize and AI.
 * Presentation only: all persistent data and side effects remain in their existing owners.
 */
internal class HubWidgets(private val context: Context, private val colors: RexMeeColors) {
    private fun px(v: Int) = context.rexDp(v.toFloat()).toInt()
    fun text(value: String, size: Float = 14f, bold: Boolean = false, secondary: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(if (secondary) colors.secondaryText else colors.text)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(0f, 1.1f)
        }
    fun heading(value: String) = text(value, 21f, true).apply { setPadding(0, px(5), 0, px(6)) }
    fun subheading(value: String) = text(value, 16f, true)
    fun caption(value: String) = text(value, 12f, secondary = true)
    fun panel(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedFill(context, colors.surface, 16f)
        setPadding(px(16), px(15), px(16), px(15))
    }
    fun pill(value: String, selected: Boolean = false) = text(value, 11f, selected, !selected).apply {
        if (selected) setTextColor(colors.accent)
        background = roundedFill(context, if (selected) colors.selected else colors.subtle, 9f)
        setPadding(px(9), px(5), px(9), px(5))
        gravity = Gravity.CENTER
    }
    fun action(value: String, primary: Boolean = false, onClick: () -> Unit): Button =
        flatActionButton(context, value,
            if (primary) colors.buttonText else colors.accent,
            if (primary) colors.accent else colors.selected, 13f, onClick)
    /** App-owned icon controls only use bundled Google Material Symbols vectors. */
    fun iconAction(resource: Int, description: String, onClick: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            background = roundedFill(context, colors.selected, 12f)
            contentDescription = description
            isClickable = true
            isFocusable = true
            addView(materialSymbolView(context, resource, colors.accent),
                FrameLayout.LayoutParams(px(24), px(24), Gravity.CENTER))
            setOnClickListener { onClick() }
        }

    fun backAction(label: String, onClick: () -> Unit): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedFill(context, colors.selected, 12f)
            contentDescription = "返回" + label
            isClickable = true
            isFocusable = true
            addView(materialSymbolView(context, com.rexmee.app.R.drawable.ms_arrow_back, colors.accent),
                LinearLayout.LayoutParams(px(20), px(20)).apply { rightMargin = px(6) })
            addView(text(label, 13f).apply { setTextColor(colors.accent) })
            setOnClickListener { onClick() }
        }
    fun input(hintValue: String, multiline: Boolean = false) = flatTextInput(context, colors).apply {
        hint = hintValue
        if (multiline) {
            minLines = 2; maxLines = 5
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        } else { isSingleLine = true }
    }
    fun row() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    fun threadLabel(value: String) = text(value, 14f, true).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    fun gap(v: Int) = android.view.View(context).apply { minimumHeight = px(v) }
    fun divider() = android.view.View(context).apply { setBackgroundColor(colors.outline) }
}
