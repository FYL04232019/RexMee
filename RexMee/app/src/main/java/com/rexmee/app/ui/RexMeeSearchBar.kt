package com.rexmee.app.ui

import android.content.Context
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Shared visual-only search row for Discover, Drive, and Organize.
 * The caller owns the search semantics (site request, cloud GET, snapshot filter).
 */
internal object RexMeeSearchBar {
    fun create(
        context: Context,
        colors: RexMeeColors,
        field: EditText,
        description: String,
        leadingIcon: Int? = null,
        leadingDescription: String = "",
        onLeading: (() -> Unit)? = null,
        onSearch: () -> Unit
    ): LinearLayout {
        fun dp(value: Int) = (context.rexDp(value.toFloat()) + 0.5f).toInt()
        val row = RexMeeActionRow(context)
        if (leadingIcon != null && onLeading != null) {
            val toggle = FrameLayout(context).apply {
                background = roundedFill(context, colors.selected, 12f)
                contentDescription = leadingDescription
                isClickable = true
                isFocusable = true
                addView(materialSymbolView(context, leadingIcon, colors.accent),
                    FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
                setOnClickListener {
                    onLeading()
                    isSelected = !isSelected
                    contentDescription = if (isSelected) "收起搜索站点列表" else leadingDescription
                }
            }
            row.addView(toggle, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                rightMargin = dp(8)
            })
        }
        row.addView(field, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            rightMargin = dp(8)
        })
        val button = FrameLayout(context).apply {
            background = roundedFill(context, colors.selected, 12f)
            contentDescription = description
            isClickable = true
            isFocusable = true
            addView(materialSymbolView(context,
                com.rexmee.app.R.drawable.ms_search, colors.accent),
                FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            setOnClickListener { onSearch() }
        }
        row.addView(button, LinearLayout.LayoutParams(dp(48), dp(48)))
        return row
    }
}
