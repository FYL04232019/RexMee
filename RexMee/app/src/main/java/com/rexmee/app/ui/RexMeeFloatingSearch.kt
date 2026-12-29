package com.rexmee.app.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * A single page-level search entry, vertically aligned with the independent AI
 * circle. Independent controls remain floating pills; expanded scope choices
 * use the same grouped rows as other choice menus.
 * Only UI ownership lives here: the hosting screen still performs its own search.
 */
internal class RexMeeFloatingSearch(
    private val activity: Activity,
    private val colors: RexMeeColors,
    private val onExpansionChanged: (Boolean) -> Unit = {}
) {
    internal data class Choice(
        val title: String,
        val selected: Boolean = false,
        val key: String = title,
        val select: (String) -> Unit
    )
    internal data class Spec(
        val placeholder: String,
        val initialQuery: String = "",
        val scopeLabel: String? = null,
        val scopeIcon: Int? = null,
        val choices: List<Choice> = emptyList(),
        val onCollapse: (() -> Unit)? = null,
        val submit: (String) -> Unit
    )

    private fun dp(value: Int) = activity.rexDp(value.toFloat()).toInt()
    private val chrome = ChromeMetrics(activity)
    private val stack = RexMeeShadowHost(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.END
        clipChildren = false
        clipToPadding = false
    }
    // The scroll viewport has no surface of its own. Every capsule remains
    // on its own surface; long source lists can scroll above the IME.
    private val scroller = ScrollView(activity).apply {
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren = false
        clipToPadding = false
        isVerticalScrollBarEnabled = false
        isFillViewport = false
        addView(stack, FrameLayout.LayoutParams(-2, -2))
    }
    private var restingBottom = chrome.rest
    fun onNavigationHeight(resting: Int) {
        if (restingBottom == resting) return
        restingBottom = resting
        view.post { avoidKeyboardOverlap() }
    }
    private val keyboardGap = chrome.gap
    private var navigationInsetBottom = 0
    private val visibleFrame = Rect()
    private val screenPosition = IntArray(2)
    private val decorPosition = IntArray(2)
    private var imeBottomInset = 0
    private var imeVisible = false
    private var normalViewportHeight = 0

    val view: FrameLayout = FrameLayout(activity).apply {
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren = false
        clipToPadding = false
        isClickable = false
        addView(scroller, FrameLayout.LayoutParams(-2, -2,
            Gravity.END or Gravity.BOTTOM).apply {
            // Match AI trailing edge and keep the 12dp resting gap.
            leftMargin = chrome.side
            rightMargin = chrome.side
            bottomMargin = restingBottom
        })
        visibility = View.GONE
    }

    init {
        // Both real resize and edge-to-edge IME overlays are supported:
        // if the parent already resized, extra overlap is zero (no double shift).
        view.viewTreeObserver.addOnGlobalLayoutListener { avoidKeyboardOverlap() }
    }

    /**
     * API 30+ IME insets are needed on edge-to-edge windows, where the visible
     * display frame may not shrink. Avoid double-offset if adjustResize already
     * reduced the actual floating host height.
     */
    fun onImeInsets(visible: Boolean, bottom: Int) {
        imeVisible = visible
        imeBottomInset = if (visible) bottom else 0
        view.post { avoidKeyboardOverlap() }
    }

    /** Align the search circle with the AI dock when drawing behind nav bars. */
    fun onSystemNavigationInset(bottom: Int) {
        if (navigationInsetBottom == bottom) return
        navigationInsetBottom = bottom
        view.post { avoidKeyboardOverlap() }
    }

    private fun avoidKeyboardOverlap() {
        if (view.visibility != View.VISIBLE || view.height <= 0) return
        if (!imeVisible) normalViewportHeight = view.height
        activity.window.decorView.getWindowVisibleDisplayFrame(visibleFrame)
        view.getLocationOnScreen(screenPosition)
        val overlayBottom = screenPosition[1] + view.height
        val frameOverlap = (overlayBottom - visibleFrame.bottom).coerceAtLeast(0)
        var overlap = if (frameOverlap > dp(96)) frameOverlap else 0

        // Fallback for edge-to-edge IME layouts with an unchanged visible frame.
        val hostAlreadyResized = normalViewportHeight > 0 &&
            normalViewportHeight - view.height > dp(96)
        if (imeVisible && !hostAlreadyResized && overlap == 0 &&
            imeBottomInset > dp(96)) {
            val decor = activity.window.decorView
            decor.getLocationOnScreen(decorPosition)
            val imeTop = decorPosition[1] + decor.height - imeBottomInset
            overlap = (overlayBottom - imeTop).coerceAtLeast(0)
        }
        // In the resized IME viewport, the AI dock no longer occupies the
        // bottom of the visible area. The previous 80dp resting offset caused
        // the large empty gap in keyboard screenshots. Keep ONLY 12dp there.
        val keyboardShown = imeVisible || hostAlreadyResized || overlap > dp(96)
        val baseMargin = if (keyboardShown) keyboardGap
            else restingBottom + navigationInsetBottom
        // On an overlay/edge-to-edge window add only the real obscured pixels.
        val desiredMargin = (baseMargin + overlap).coerceAtMost(
            (view.height - dp(84)).coerceAtLeast(0))
        val params = scroller.layoutParams as FrameLayout.LayoutParams
        if (params.bottomMargin != desiredMargin) {
            params.bottomMargin = desiredMargin
            scroller.layoutParams = params
        }

        // Never let an expanded source chooser push the search field behind
        // the keyboard or above the visible window. No solid overlay is added.
        val maxHeight = (view.height - view.paddingTop - desiredMargin - chrome.gap).coerceAtLeast(dp(80))
        val desiredHeight = if (stack.measuredHeight > maxHeight) maxHeight else
            FrameLayout.LayoutParams.WRAP_CONTENT
        if (params.height != desiredHeight) {
            params.height = desiredHeight
            scroller.layoutParams = params
            if (desiredHeight != FrameLayout.LayoutParams.WRAP_CONTENT) {
                scroller.post { scroller.fullScroll(View.FOCUS_DOWN) }
            }
        }
    }

    private var active: Spec? = null
    private var expanded = false
    private var choicesOpen = false
    private var lastReportedExpanded = false
    private var typed = ""
    private var field: EditText? = null

    val isExpanded: Boolean get() = active != null && expanded

    /** True only over the actual search capsules, not the full-screen host. */
    fun containsControlAt(rawX: Float, rawY: Float): Boolean {
        if (view.visibility != View.VISIBLE) return false
        val bounds = Rect()
        return scroller.getGlobalVisibleRect(bounds) &&
            bounds.contains(rawX.toInt(), rawY.toInt())
    }

    /**
     * A single backdrop tap dismisses exactly one layer: keyboard, source
     * options, or input panel. No request cancellation or query mutation.
     */
    fun dismissOneLayer(): Boolean {
        if (!isExpanded) return false
        if (imeVisible) {
            hideKeyboard()
            return true
        }
        if (choicesOpen) {
            typed = currentQuery()
            choicesOpen = false
            render()
            return true
        }
        return collapse()
    }

    /** Used only after switching the chosen source and rerendering this page. */
    fun reopenWithoutKeyboard() {
        if (active == null) return
        expanded = true
        choicesOpen = false
        render()
    }

    fun currentQuery(): String = field?.text?.toString() ?: typed

    fun configure(spec: Spec?, keepExpanded: Boolean = false) {
        hideKeyboard()
        active = spec
        typed = spec?.initialQuery.orEmpty()
        expanded = spec != null && keepExpanded && expanded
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
        active?.onCollapse?.invoke()
        return true
    }

    private fun hideKeyboard() {
        val current = field ?: return
        val ime = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        ime?.hideSoftInputFromWindow(current.windowToken, 0)
        current.clearFocus()
    }

    private fun pill(
        text: String, onTap: (() -> Unit)?, selected: Boolean = false
    ): TextView =
        RexMeeTextView(activity).apply {
            this.text = if (selected) "✓  $text" else text
            textSize = 13f
            setTextColor(if (selected) colors.accent else colors.text)
            gravity = Gravity.CENTER
            minimumHeight = chrome.bar
            setPadding(chrome.side, chrome.inset, chrome.side, chrome.inset)
            SurfaceInk.ordinary(this,"filter:$text",colors,ChromeMetrics.RADIUS_DP)
            isSelected = selected
            cleanSurfaceShadow(colors, SurfaceDepth.FLOATING)
            isClickable = onTap != null
            isFocusable = onTap != null
            if (onTap != null) setOnClickListener { onTap() }
        }

    private fun addPill(
        text: String, onTap: (() -> Unit)? = null, selected: Boolean = false
    ) {
        stack.addView(pill(text, onTap, selected),
            LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = chrome.gap })
    }

    private fun addIconPill(iconRes: Int, description: String, onTap: () -> Unit) {
        val button = FrameLayout(activity).apply {
            SurfaceInk.ordinary(this,"filter:$iconRes",colors,ChromeMetrics.RADIUS_DP)
            cleanSurfaceShadow(colors, SurfaceDepth.FLOATING)
            contentDescription = description
            isClickable = true
            isFocusable = true
            addView(materialSymbolView(activity, iconRes, colors.accent),
                FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            setOnClickListener { onTap() }
        }
        stack.addView(button, LinearLayout.LayoutParams(chrome.bar, chrome.bar).apply {
            bottomMargin = chrome.gap
        })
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
        val spec = active
        val visibleExpanded = spec != null && expanded
        if (lastReportedExpanded != visibleExpanded) {
            lastReportedExpanded = visibleExpanded
            onExpansionChanged(visibleExpanded)
        }
        stack.removeAllViews()
        field = null
        view.visibility = if (spec == null) View.GONE else View.VISIBLE
        if (spec == null) return

        if (expanded) {
            if (choicesOpen) {
                // The expanded choices are a grouped list, not independent
                // floating controls. Keep the original scope control separate.
                val ui = HubWidgets(activity, colors)
                val group = ui.column()
                val choices = spec.choices.sortedByDescending { it.selected }.take(3)
                val rows = mutableListOf<TextView>()
                choices.forEach { choice ->
                    rows.add(radioChoice(activity, colors, choice.title, choice.selected).apply {
                        isSelected = choice.selected
                        colorKey(choice.key)
                        setOnClickListener {
                            val value = currentQuery()
                            hideKeyboard()
                            choicesOpen = false
                            // The page callback may rebuild this shared controller.
                            choice.select(value)
                        }
                    })
                }
                if (spec.choices.size > 3) {
                    rows.add(pill("其他来源…", onTap = {
                        val value = currentQuery()
                        RexMeeDialogs.options(activity, "选择来源",
                            spec.choices.map { it.title }.toTypedArray(),
                            spec.choices.indexOfFirst { it.selected }.takeIf { it >= 0 }, keys = spec.choices.map { it.key }) { i ->
                            hideKeyboard()
                            choicesOpen = false
                            spec.choices[i].select(value)
                        }
                    }))
                }
                rows.forEachIndexed { index, row ->
                    group.addView(row, ui.groupRow(row, index, rows.size, row.isSelected, GroupRole.CHOICE))
                }
                stack.addView(group, LinearLayout.LayoutParams(
                    minOf(dp(280), activity.resources.displayMetrics.widthPixels - 2 * chrome.side),
                    -2).apply { bottomMargin = dp(12) })
            }
            spec.scopeLabel?.let { label ->
                val toggleChoices = {
                    if (spec.choices.isNotEmpty()) {
                        typed = currentQuery()
                        // Allow the original filter control to unfold above the input.
                        hideKeyboard()
                        choicesOpen = !choicesOpen
                        render()
                    }
                }
                if (spec.scopeIcon != null) {
                    // Preserve the original Material Symbols filter_list icon.
                    // The selected source name belongs in accessibility only;
                    // do not replace the icon with a visible text capsule.
                    addIconPill(spec.scopeIcon,
                        (if (choicesOpen) "收起搜索站点列表" else "展开搜索站点列表") +
                            "，$label", toggleChoices)
                } else {
                    addPill(label, toggleChoices)
                }
            }

            val input = flatTextInput(activity, colors).apply {
                isSingleLine = true
                imeOptions = EditorInfo.IME_ACTION_SEARCH
                hint = spec.placeholder
                textSize = 14f
                setTextColor(colors.text)
                setHintTextColor(colors.secondaryText)
                (background as? DiffuseDrawable)?.cornerRadius = activity.rexDp(ChromeMetrics.RADIUS_DP)
                minHeight = chrome.bar
                minimumHeight = chrome.bar
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                cleanSurfaceShadow(colors, SurfaceDepth.FLOATING)
                setPadding(chrome.side, chrome.inset, chrome.side, chrome.inset)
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
                minOf(dp(280), activity.resources.displayMetrics.widthPixels - 2 * chrome.side),
                -2).apply { bottomMargin = chrome.gap })
        }

        val button = FrameLayout(activity).apply {
            isClickable = true
            isFocusable = true
            contentDescription = if (expanded) "收起当前页面搜索" else "展开当前页面搜索"
            SurfaceInk.ordinary(this,"search",colors,ChromeMetrics.RADIUS_DP)
            cleanSurfaceShadow(colors, SurfaceDepth.FLOATING)
            addView(materialSymbolView(activity, com.rexmee.app.R.drawable.ms_search,
                colors.accent), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            setOnClickListener {
                if (!expanded) {
                    expanded = true
                    render()
                } else if (currentQuery().isNotBlank()) {
                    // An entered keyword turns this same circle into Search.
                    // Execute the page's original search, not a second UI-only toggle.
                    execute()
                } else {
                    collapse()
                }
            }
        }
        stack.addView(button, LinearLayout.LayoutParams(chrome.bar, chrome.bar))
        if (expanded) {
            // Prevent EditText from stealing focus until it is actually tapped.
            stack.isFocusableInTouchMode = true
            stack.requestFocus()
            scroller.post { scroller.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun execute() {
        val spec = active ?: return
        val value = currentQuery().trim()
        collapse()
        spec.submit(value)
    }
}
