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
import android.view.View

/** UI-03: theme-aware panels shared by Sources, Drives, Organize and AI.
 * Presentation only: all persistent data and side effects remain in their existing owners.
 */
internal class HubWidgets(private val context: Context, private val colors: RexMeeColors) {
    internal fun rowPalette() = colors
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
    /** A real collapsed section: hidden rows are not visible or focusable until opened. */
    fun collapsible(title: String, body: View, initiallyExpanded: Boolean = false,
                    compact: Boolean = false): LinearLayout {
        val host = if (compact) LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        } else panel()
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
        }
        val label = if (compact) text(title, 15f) else subheading(title)
        val toggle = caption("")
        if (compact) {
            header.minimumHeight = px(48)
            header.setPadding(px(3), px(6), px(3), px(6))
            toggle.setTextColor(colors.accent)
            toggle.setPadding(px(8), 0, 0, 0)
        }
        header.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(toggle)
        host.addView(header, LinearLayout.LayoutParams(-1, if (compact) -2 else px(42)))
        host.addView(body, LinearLayout.LayoutParams(-1, -2))
        if (compact) host.addView(divider(), LinearLayout.LayoutParams(-1, 1))
        fun display(expanded: Boolean) {
            body.visibility = if (expanded) View.VISIBLE else View.GONE
            toggle.text = if (expanded) "收起  ▴" else "展开  ▾"
            header.contentDescription = title + if (expanded) "，已展开，点击收起" else "，已收起，点击展开"
            header.isSelected = expanded
        }
        display(initiallyExpanded)
        header.setOnClickListener { display(body.visibility != View.VISIBLE) }
        return host
    }
    fun panel(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedFill(context, colors.surface, 16f)
        cleanSurfaceShadow(context, 1.5f)
        setPadding(px(16), px(15), px(16), px(15))
    }
    enum class Tone { NEUTRAL, SUCCESS, INFO, SERIES, YEAR, SCORE, WARNING }

    fun pill(value: String, selected: Boolean = false) = badge(value, when (value) {
        "已安装", "已启用", "已添加", "Key 已保存", "已安装较新版本" -> Tone.SUCCESS
        "身份待核对" -> Tone.WARNING
        else -> if (selected) Tone.INFO else Tone.NEUTRAL
    })

    fun badge(value: String, tone: Tone) = text(value, 11f, true).apply {
        val dark = android.graphics.Color.luminance(colors.surface) < 0.5f
        val (fill, ink) = when (tone) {
            Tone.SUCCESS -> if (dark) 0xFF123E2B to 0xFFA0F4BD else 0xFFD7F9E3 to 0xFF096B36
            Tone.NEUTRAL -> if (dark) 0xFF313B49 to 0xFFDDE5EF else 0xFFE9EDF3 to 0xFF475569
            Tone.INFO -> if (dark) 0xFF18385C to 0xFFB4DAFF else 0xFFDBEBFF to 0xFF154E99
            Tone.SERIES -> if (dark) 0xFF412C60 to 0xFFE0C7FF else 0xFFEFE3FF to 0xFF6834A3
            Tone.YEAR -> if (dark) 0xFF284523 to 0xFFD2F7AD else 0xFFE2F6CE to 0xFF33671B
            Tone.WARNING -> if (dark) 0xFF543516 to 0xFFFFD599 else 0xFFFFEAC5 to 0xFF854300
            Tone.SCORE -> 0xFFFF8A00 to 0xFFFFFFFF
        }
        includeFontPadding = false
        gravity = Gravity.CENTER
        val inset = (context.rexDp(6f) + 0.5f).toInt()
        setPadding(inset, inset, inset, inset)
        setTextColor(ink.toInt())
        background = object : android.graphics.drawable.GradientDrawable() {
            override fun onBoundsChange(bounds: android.graphics.Rect) {
                super.onBoundsChange(bounds)
                cornerRadius = bounds.height() / 2f
            }
        }.apply { setColor(fill.toInt()) }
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

    /** The whole plugin card opens its actions. */
    fun pluginCard(
        name: String, version: String, enabled: Boolean, iconRes: Int,
        onActions: () -> Unit
    ): LinearLayout {
        val card = panel().apply {
            isClickable = true
            isFocusable = true
            contentDescription = name + " · 插件操作"
            setOnClickListener { onActions() }
        }
        val line = row()
        val iconBox = FrameLayout(context).apply {
            background = roundedFill(context, colors.selected, 24f)
            addView(materialSymbolView(context, iconRes, colors.accent),
                FrameLayout.LayoutParams(px(24), px(24), Gravity.CENTER))
        }
        line.addView(iconBox, LinearLayout.LayoutParams(px(48), px(48)).apply {
            rightMargin = px(12)
        })
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(threadLabel(name))
            addView(caption("v" + version).apply { setPadding(0, px(4), 0, 0) })
        }
        body.minimumHeight = px(48)
        line.isBaselineAligned = false
        line.addView(body, LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(pill(if (enabled) "已启用" else "未启用", enabled))
        card.addView(line)
        return card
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
    // All app-owned horizontal action bars share an 8dp minimum control gap.
    fun row(): LinearLayout = RexMeeActionRow(context)
    fun threadLabel(value: String) = text(value, 14f, true).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    fun gap(v: Int) = android.view.View(context).apply { minimumHeight = px(v) }
    fun divider() = android.view.View(context).apply { setBackgroundColor(colors.outline) }
}
