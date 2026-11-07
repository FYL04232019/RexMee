package com.rexmee.app.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * A single page-level search entry, vertically aligned with the independent AI
 * circle. All optional actions are separate round pills, never a shared plate.
 * Only UI ownership lives here: the hosting screen still performs its own search.
 */
internal class RexMeeFloatingSearch(
    private val activity: Activity,
    private val colors: RexMeeColors
) {
    internal data class Choice(val title: String, val select: (String) -> Unit)
    internal data class Spec(
        val placeholder: String,
        val initialQuery: String = "",
        val scopeLabel: String? = null,
        val choices: List<Choice> = emptyList(),
        val submit: (String) -> Unit
    )

    private fun dp(value: Int) = activity.rexDp(value.toFloat()).toInt()
    private val stack = RexMeeShadowHost(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.END
        clipChildren = false
        clipToPadding = false
    }
    val view: FrameLayout = FrameLayout(activity).apply {
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren = false
        clipToPadding = false
        isClickable = false
        addView(stack, FrameLayout.LayoutParams(-2, -2,
            Gravity.END or Gravity.BOTTOM).apply {
            // Same trailing edge as the 56dp AI circle: tabs right padding = 18dp.
            rightMargin = dp(18)
            // AI top: 68dp from bottom; preserve a 12dp vertical gap.
            bottomMargin = dp(80)
        })
        visibility = View.GONE
    }

    private var active: Spec? = null
    private var expanded = false
    private var choicesOpen = false
    private var typed = ""
    private var field: EditText? = null

    fun currentQuery(): String = field?.text?.toString() ?: typed

    fun configure(spec: Spec?) {
        hideKeyboard()
        active = spec
        typed = spec?.initialQuery.orEmpty()
        expanded = false
        choicesOpen = false
        render()
    }

    fun collapse(): Boolean {
        if (!expanded) return false
        typed = currentQuery()
        hideKeyboard()
        expanded = false
        choicesOpen = false
        render()
        return true
    }

    private fun hideKeyboard() {
        val current = field ?: return
        val ime = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        ime?.hideSoftInputFromWindow(current.windowToken, 0)
        current.clearFocus()
    }

    private fun pill(text: String, onTap: (() -> Unit)?): TextView =
        TextView(activity).apply {
            this.text = text
            textSize = 13f
            setTextColor(colors.text)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(16), 0, dp(16), 0)
            background = roundedFill(activity, colors.subtle, 24f)
            cleanSurfaceShadow(activity, 1.5f)
            isClickable = onTap != null
            isFocusable = onTap != null
            if (onTap != null) setOnClickListener { onTap() }
        }

    private fun addPill(text: String, onTap: (() -> Unit)? = null) {
        stack.addView(pill(text, onTap),
            LinearLayout.LayoutParams(-2, dp(42)).apply { bottomMargin = dp(8) })
    }

    private fun showKeyboard() {
        val input = field ?: return
        input.post {
            if (!expanded || field !== input || view.visibility != View.VISIBLE) return@post
            input.requestFocus()
            val keyboard = activity.getSystemService(Context.INPUT_METHOD_SERVICE)
                as? InputMethodManager
            keyboard?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun render() {
        stack.removeAllViews()
        field = null
        val spec = active
        view.visibility = if (spec == null) View.GONE else View.VISIBLE
        if (spec == null) return

        if (expanded) {
            if (choicesOpen) {
                spec.choices.take(5).forEach { choice ->
                    addPill(choice.title) {
                        val value = currentQuery()
                        collapse()
                        choice.select(value)
                    }
                }
                if (spec.choices.size > 5) {
                    addPill("其他来源…") {
                        val value = currentQuery()
                        RexMeeDialogs.options(activity, "选择来源",
                            spec.choices.map { it.title }.toTypedArray()) { i ->
                            collapse()
                            spec.choices[i].select(value)
                        }
                    }
                }
            }
            spec.scopeLabel?.let { label ->
                addPill(label) {
                    if (spec.choices.size > 1) {
                        typed = currentQuery()
                        choicesOpen = !choicesOpen
                        render()
                    }
                }
            }

            val input = EditText(activity).apply {
                isSingleLine = true
                imeOptions = EditorInfo.IME_ACTION_SEARCH
                hint = spec.placeholder
                textSize = 14f
                setTextColor(colors.text)
                setHintTextColor(colors.secondaryText)
                background = roundedFill(activity, colors.surface, 25f)
                cleanSurfaceShadow(activity, 1.5f)
                setPadding(dp(16), 0, dp(16), 0)
                setText(typed)
                setSelection(text.length)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        typed = s?.toString().orEmpty()
                    }
                    override fun afterTextChanged(s: Editable?) {}
                })
                setOnEditorActionListener { _, _, _ ->
                    execute()
                    true
                }
            }
            field = input
            stack.addView(input, LinearLayout.LayoutParams(
                minOf(dp(280), activity.resources.displayMetrics.widthPixels - dp(36)),
                dp(48)).apply { bottomMargin = dp(8) })
        }

        val button = FrameLayout(activity).apply {
            isClickable = true
            isFocusable = true
            contentDescription = if (expanded) "执行当前页面搜索" else "展开当前页面搜索"
            background = roundedFill(activity, colors.subtle, 28f)
            cleanSurfaceShadow(activity, 3f)
            addView(materialSymbolView(activity, com.rexmee.app.R.drawable.ms_search,
                colors.accent), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            setOnClickListener {
                if (expanded) execute() else {
                    expanded = true
                    render()
                    showKeyboard()
                }
            }
        }
        stack.addView(button, LinearLayout.LayoutParams(dp(56), dp(56)))
    }

    private fun execute() {
        val spec = active ?: return
        val value = currentQuery().trim()
        collapse()
        spec.submit(value)
    }
}
