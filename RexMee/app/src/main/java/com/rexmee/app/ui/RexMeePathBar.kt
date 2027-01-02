package com.rexmee.app.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout

/** Shared path surface. Callers own allowed navigation and preserve real path segments. */
internal class RexMeePathBar(context: Context, private val colors: RexMeeColors) : LinearLayout(context) {
    private val ui = HubWidgets(context, colors)
    private fun dp(value: Int) = context.rexDp(value.toFloat()).toInt()
    private val segments = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val scroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        addView(segments)
    }
    init {
        orientation = VERTICAL
        background = colors.panel(context, Diffusion.Panel.BREADCRUMB, 16f)
        cleanSurfaceShadow(colors, SurfaceDepth.CARD)
        setPadding(CardGeometry.px(context, CardGeometry.INSET_DP), dp(6),
            CardGeometry.px(context, CardGeometry.INSET_DP), dp(6))
        scroll.minimumHeight = dp(48)
        addView(scroll, LayoutParams(-1, -2))
    }
    fun showPath(parts: List<String>, separator: String = " / ", prefix: String = "",
                 suffix: String = "", navigate: ((Int) -> Unit)? = null,
                 onWholePath: (() -> Unit)? = null) {
        segments.removeAllViews()
        parts.forEachIndexed { index, part ->
            if (index > 0) segments.addView(ui.caption(separator).apply { gravity = Gravity.CENTER_VERTICAL })
            val label = if (index == 0) prefix + part else part
            val current = index == parts.lastIndex
            segments.addView(ui.text(label, 13f, current).apply {
                setTextColor(if (current) colors.text else colors.secondaryText)
                gravity = Gravity.CENTER_VERTICAL
                isSingleLine = true
                if (!current && navigate != null) {
                    contentDescription = "返回到" + label
                    PageTextRoles.markBareBlueAction(this)
                    setOnClickListener { navigate(index) }
                } else if (onWholePath != null) {
                    contentDescription = "目录导航：" + label
                    setOnClickListener { onWholePath() }
                }
                if (isClickable) minimumWidth = dp(48)
                minimumHeight = dp(48)
            }, LayoutParams(-2, -2))
        }
        if (suffix.isNotEmpty()) segments.addView(ui.caption(suffix).apply { gravity = Gravity.CENTER_VERTICAL })
        contentDescription = prefix + parts.joinToString(separator) + suffix
        setOnClickListener(if (onWholePath == null) null else View.OnClickListener { onWholePath() })
        isClickable = onWholePath != null
        scroll.post { scroll.fullScroll(View.FOCUS_RIGHT) }
    }
}
