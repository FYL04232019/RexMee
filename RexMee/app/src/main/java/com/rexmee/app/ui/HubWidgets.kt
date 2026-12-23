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
            if (secondary) PageTextRoles.markSecondary(this)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(0f, 1.1f)
        }
    fun heading(value: String) = text(value, 21f, true).apply { setPadding(0, px(5), 0, px(6)) }
    fun subheading(value: String) = text(value, 16f, true)
    fun caption(value: String) = text(value, 12f, secondary = true)
    /** Every continuous group goes through groupRow, including information rows. */
    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun groupText(value: String, role: GroupRole, size: Float = 14f, bold: Boolean = false) =
        text(value, size, bold).apply {
            setSingleLine(false)
            maxLines = Int.MAX_VALUE
            ellipsize = null
            hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
        }

    fun field(label: String, value: TextView, role: GroupRole, short: Boolean = false): LinearLayout =
        LinearLayout(context).apply {
            colorKey("field:$role:$label")
            orientation = if (short) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            setPadding(px(12), px(8), px(12), px(8))
            val labelView = groupText(label, role, if (short) 14f else 13f, true)
            value.setSingleLine(false)
            value.maxLines = Int.MAX_VALUE
            value.ellipsize = null
            if (short) {
                addView(labelView, LinearLayout.LayoutParams(0, -2, 2f).apply { rightMargin = px(8) })
                addView(value, LinearLayout.LayoutParams(0, -2, 3f))
            } else {
                addView(labelView, LinearLayout.LayoutParams(-1, -2))
                addView(value, LinearLayout.LayoutParams(-1, -2))
            }
        }

    fun field(label: String, value: String, role: GroupRole, short: Boolean = false): LinearLayout =
        field(label, groupText(value, role), role, short).apply {
            // For repeated metadata without an object ID, the actual field value
            // disambiguates the same label; caller-supplied IDs take precedence.
            colorKey("field:$role:$label:$value")
        }

    fun group(host: LinearLayout, rows: List<View>, role: GroupRole = GroupRole.LIST) {
        if (rows.isEmpty()) return
        val section = column()
        rows.forEachIndexed { i, row -> section.addView(row, groupRow(row, i, rows.size, current = row.isSelected, role = role)) }
        host.addView(section, LinearLayout.LayoutParams(-1, -2).apply {
            if (host.childCount > 0) topMargin = px(12)
        })
    }

    /** A collapsed section hides its actual content, including its touch targets. */
    fun collapsible(title: String, body: View, initiallyExpanded: Boolean = false,
                    compact: Boolean = false, role: GroupRole = GroupRole.LIST,
                    summary: TextView? = null, accessibilityLabel: String? = null,
                    onExpandedChanged: (Boolean) -> Unit = {}): LinearLayout {
        val host = column()
        val header = LinearLayout(context).apply {
            colorKey("fold:$role:$title")
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(px(12), px(8), px(12), px(8))
        }
        val label = groupText(title, role, if (compact) 15f else 16f, !compact)
        val toggle = foldIndicator(context, colors.text)
        val heading = if (summary == null) label else column().apply {
            addView(label)
            addView(summary)
        }
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(toggle, toggle.foldIndicatorParams())
        host.addView(header, groupRow(header, 0, 1, role = role))
        // A plain body is the continuation of this group's header. Structured
        // child groups remain separate so their role and geometry stay intact.
        if (body is TextView) {
            body.colorKey("fold-body:$role:$title")
            body.setPadding(px(12), px(8), px(12), px(8))
            host.addView(body, groupRow(body, 1, 2, role = role))
        } else host.addView(body, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(12) })
        fun display(expanded: Boolean) {
            body.visibility = if (expanded) View.VISIBLE else View.GONE
            if (body is TextView) header.layoutParams = groupRow(header, 0, if (expanded) 2 else 1, role = role)
            toggle.showFoldState(expanded)
            header.contentDescription = accessibilityLabel ?: (title + if (expanded) "，已展开，点击收起" else "，已收起，点击展开")
            header.isSelected = expanded
        }
        display(initiallyExpanded)
        header.setOnClickListener {
            val expanded = body.visibility != View.VISIBLE
            display(expanded)
            onExpandedChanged(expanded)
        }
        return host
    }
    fun appendGroupRow(host: LinearLayout, row: View, selected: Boolean = false, role: GroupRole = GroupRole.LIST) {
        val index = host.childCount
        if (index > 0) {
            val last = host.getChildAt(index - 1)
            last.layoutParams = groupRow(last, index - 1, index + 1, last.isSelected, role)
        }
        host.addView(row, groupRow(row, index, index + 1, selected, role))
    }
    fun addSection(host: LinearLayout, section: View) {
        host.addView(section, LinearLayout.LayoutParams(-1, -2).apply {
            if (host.childCount > 0) topMargin = px(12)
        })
    }
    /** Unpainted row; only groupRow owns its final surface. */
    fun listRow(): LinearLayout = RexMeeCardColumn(context).apply {
        applyCardGeometry()
    }
    fun panel(): LinearLayout = RexMeeCardColumn(context).apply {
        orientation = LinearLayout.VERTICAL
        SurfaceInk.ordinary(this,"panel",colors,16f)
        cleanSurfaceShadow(context, 1.5f)
        applyCardGeometry()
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
            Tone.SCORE -> 0xFFFF8A00 to 0xFF402000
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
        flatActionButton(context, value, colors, primary, 13f, onClick)
    /** App-owned icon controls only use bundled Google Material Symbols vectors. */
    fun iconAction(resource: Int, description: String, onClick: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            SurfaceInk.ordinary(this,description,colors,12f)
            contentDescription = description
            isClickable = true
            isFocusable = true
            addView(materialSymbolView(context, resource, colors.accent),
                FrameLayout.LayoutParams(px(24), px(24), Gravity.CENTER))
            setOnClickListener { onClick() }
        }

    fun objectIcon(resource: Int) = ObjectCardIcon(context, resource, colors)
    fun objectIconParams() = LinearLayout.LayoutParams(px(48), px(48)).apply { rightMargin = px(12) }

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
        line.addView(objectIcon(iconRes), objectIconParams())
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
            SurfaceInk.ordinary(this,"back:$label",colors,12f)
            contentDescription = "返回" + label
            isClickable = true
            isFocusable = true
            addView(materialSymbolView(context, com.rexmee.app.R.drawable.ms_arrow_back, colors.accent),
                LinearLayout.LayoutParams(px(20), px(20)).apply { rightMargin = px(6) })
            addView(text(label, 13f).apply { setTextColor(colors.accent) })
            setOnClickListener { onClick() }
        }
    /** A single editable row, not a second independent input-shaped card.
     * Only the unhandled label/row area forwards to the editor. Native editor
     * touch, cursor placement, selection and long press stay untouched. */
    fun editableField(label: String, editor: EditText, key: String = "field:$label"): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            colorKey(key)
            minimumHeight = px(48)
            val name = text(label).apply {
                // The editor already carries the accessible field label.
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            editor.contentDescription = label
            addView(name, LinearLayout.LayoutParams(px(80), -2))
            addView(editor, LinearLayout.LayoutParams(0, -2, 1f))
            applyCardGeometry()
            setOnClickListener {
                if (editor.isEnabled && editor.requestFocus()) {
                    val ime = context.getSystemService(Context.INPUT_METHOD_SERVICE)
                        as? android.view.inputmethod.InputMethodManager
                    ime?.showSoftInput(editor, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                }
            }
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    fun input(hintValue: String, multiline: Boolean = false,
              role: InputRole = InputRole.STANDALONE) = flatTextInput(context, colors, role).apply {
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
