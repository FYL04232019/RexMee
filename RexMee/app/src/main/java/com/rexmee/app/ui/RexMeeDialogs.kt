package com.rexmee.app.ui

import android.app.Activity
import com.rexmee.app.core.MovieTitleChoice
import android.app.Dialog
import android.graphics.Color
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Shared bottom sheet shell for app-owned menus, alerts, forms and reviews. */
internal object RexMeeDialogs {
    private fun dp(activity: Activity, n: Int) =
        activity.rexDp(n.toFloat()).toInt()

    fun palette(activity: Activity): RexMeeColors {
        val typed = TypedValue()
        val got = activity.theme.resolveAttribute(android.R.attr.colorBackground, typed, true)
        val value = if (got && typed.type in TypedValue.TYPE_FIRST_COLOR_INT..
            TypedValue.TYPE_LAST_COLOR_INT) typed.data else Color.WHITE
        val luminance = (Color.red(value) * 299 + Color.green(value) * 587 +
            Color.blue(value) * 114) / 1000
        return RexMeeColors.forDark(luminance < 135)
    }

    fun installAlertSheet(activity: Activity, dialog: android.app.AlertDialog, actions: AlertActions) {
        val window = dialog.window ?: return
        configureBottomWindow(window)
        val softInput = window.attributes.softInputMode
        window.setSoftInputMode((softInput and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val decor = window.decorView
        trackEditors(window)
        // AlertController installs its native title, custom view and buttons
        // during show(). Mount those same views before their first frame.
        decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                decor.viewTreeObserver.removeOnPreDrawListener(this)
                if (activity.isFinishing || activity.isDestroyed || !dialog.isShowing) return true
                val host = decor.findViewById<FrameLayout>(android.R.id.content) ?: return true
                val panel = host.getChildAt(0) ?: return true
                styleFlowButtons(dialog, palette(activity), actions)
                val focused = panel.findFocus()
                // Only AlertController's chrome. Preserve the supplied custom view.
                panel.background = null
                if (panel is ViewGroup) for (i in 0 until panel.childCount) {
                    val child = panel.getChildAt(i)
                    if (child.background !is DiffuseDrawable) child.background = null
                }
                host.removeView(panel)
                val sheet = bottomSheet(activity, dialog, palette(activity), contentPadding = 0)
                sheet.addView(panel, LinearLayout.LayoutParams(-1, -2))
                host.addView(bottomOverlay(activity, dialog, sheet), FrameLayout.LayoutParams(-1, -1))
                focused?.requestFocus()
                updateNavigationAppearance(window, palette(activity))
                animateBottomSheet(activity, sheet)
                return false
            }
        })
    }

    // AlertController inspects the custom view only at installation. Dynamic
    // forms also need to participate in IME focus on the first user touch.
    private fun trackEditors(window: Window) {
        val decor = window.decorView
        val alternate = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        fun editor(view: View): Boolean {
            if (view.visibility != View.VISIBLE) return false
            if (view.isEnabled && view.isFocusable && view.onCheckIsTextEditor()) return true
            if (view is ViewGroup) for (i in 0 until view.childCount) {
                if (editor(view.getChildAt(i))) return true
            }
            return false
        }
        fun sync(focus: View?) {
            val attrs = window.attributes
            if (attrs.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0) return
            val editable = focus != null && focus.isShown && focus.isEnabled && focus.onCheckIsTextEditor() ||
                editor(decor)
            if ((attrs.flags and alternate != 0) == editable) {
                if (editable) window.clearFlags(alternate) else window.addFlags(alternate)
            }
        }
        // Native editors own cursor positioning, click, showSoftInput and
        // hardware keyboard handling. Never focus a newly inserted editor.
        decor.viewTreeObserver.addOnGlobalLayoutListener { sync(decor.findFocus()) }
        decor.viewTreeObserver.addOnGlobalFocusChangeListener { _, focus -> sync(focus) }
    }

    data class Action(val label: String, val hint: String?, val key: String, val run: () -> Unit) {
        constructor(label: String, run: () -> Unit) : this(label, null, label, run)
        constructor(label: String, hint: String?, run: () -> Unit) : this(label, hint, label, run)
    }

    fun actions(activity: Activity, title: String, choices: List<Action>,
                values: Map<String, String> = emptyMap()) =
        optionSheet(activity, title, choices.map { it.label }, selectedIndex = null, hints = choices.map { it.hint },
            values = choices.map { values[it.label] }, keys = choices.map { if (it.key == it.label) "operation:" + it.key else it.key }) { choice ->
            choices[choice].run()
        }

    fun options(activity: Activity, title: String, choices: Array<String>,
                selectedIndex: Int? = null, keys: List<String>? = null, onSelected: (Int) -> Unit) =
        optionSheet(activity, title, choices.asList(), selectedIndex, keys = keys, onSelected = onSelected)

    fun groupedOptions(activity: Activity, title: String, choices: List<String>,
                       groups: List<String>, current: Int, footer: String, onSelected: (Int) -> Unit) =
        optionSheet(activity, title, choices + footer, current, groups = groups + "", onSelected = onSelected)

    fun mainMenu(activity: Activity, choices: List<Action>): Dialog? =
        optionSheet(activity, "RexMee", choices.map { it.label }, null,
            keys = choices.map { "main:" + it.key }) { choices[it].run() }

    private fun optionSheet(activity: Activity, title: String, choices: List<String>,
                            selectedIndex: Int?, hints: List<String?> = emptyList(),
                            groups: List<String>? = null, values: List<String?> = emptyList(), keys: List<String>? = null, onSelected: (Int) -> Unit): Dialog? {
        if (activity.isFinishing || activity.isDestroyed || choices.isEmpty()) return null
        val colors = palette(activity)
        val dialog = bottomDialog(activity)
        val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        rows.colorScope("menu:$title")
        val widgets = HubWidgets(activity, colors)
        val role = if (selectedIndex == null) GroupRole.ACTION else GroupRole.CHOICE
        var groupStart = 0
        for (i in choices.indices) {
            val group = groups?.get(i)
            val first = i == 0 || groups?.get(i - 1) != group
            if (first) groupStart = i
            if (first && !group.isNullOrEmpty()) {
                rows.addView(widgets.text(group, 14f, true).apply {
                    setPadding(dp(activity, 4), dp(activity, 12), 0, dp(activity, 8))
                })
            }
            val titleText = choices[i]
            val hint = hints.getOrNull(i)
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(activity, 48)
                setPadding(dp(activity, 14), dp(activity, 7),
                    dp(activity, 14), dp(activity, 7))
                isClickable = true
                isFocusable = true
                contentDescription = if (hint == null) titleText else "$titleText，$hint"
                setOnClickListener {
                    dialog.dismiss()
                    onSelected(i)
                }
            }
            val label = RexMeeTextView(activity).apply {
                text = titleText
                textSize = 15f
                setTextColor(colors.text)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
            val body = if (hint == null) label else LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(label)
                addView(RexMeeTextView(activity).apply {
                    text = hint
                    textSize = 12f
                    setTextColor(colors.secondaryText)
                    setPadding(0, dp(activity, 3), 0, 0)
                })
            }
            row.addView(body, LinearLayout.LayoutParams(0, -2, 1f))
            val value = values.getOrNull(i)
            if (value != null) {
                row.contentDescription = "$titleText，$value"
                row.addView(widgets.text(value, 13f, secondary = true).apply {
                    setPadding(dp(activity, 8), 0, 0, 0)
                })
            }
            if (selectedIndex != null) row.addSelectionIndicator(colors, selectedIndex == i)
            row.colorKey(keys?.get(i) ?: "operation:$titleText")
            val params = widgets.groupRow(row, i - groupStart,
                if (groups == null) choices.size else
                    (groupStart until choices.size).takeWhile { groups[it] == group }.size, selectedIndex == i, role)
            if (first && i > 0 && group.isNullOrEmpty()) params.topMargin = dp(activity, 12)
            rows.addView(row, params)
        }
        showBottomMenu(activity, dialog, colors, title, rows)
        return dialog
    }

    /** Compact two-line TMDB title radio sheet. No linked-text decoration. */
    fun titleOptions(activity: Activity, choices: List<MovieTitleChoice>,
                     selectedKey: String, onSelected: (MovieTitleChoice) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed || choices.isEmpty()) return
        val colors = palette(activity)
        val dialog = bottomDialog(activity)
        val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val widgets = HubWidgets(activity, colors)
        choices.forEachIndexed { index, choice ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(activity, 48)
                setPadding(dp(activity, 12), dp(activity, 8),
                    dp(activity, 12), dp(activity, 8))
                isClickable = true
                isFocusable = true
                contentDescription = choice.title + "，" + choice.label
                setOnClickListener {
                    dialog.dismiss()
                    onSelected(choice)
                }
            }

            val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(RexMeeTextView(activity).apply {
                text = choice.title
                textSize = 16f
                setTextColor(colors.text)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 3
            })
            texts.addView(RexMeeTextView(activity).apply {
                text = choice.label
                textSize = 13f
                setTextColor(colors.secondaryText)
            })
            row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            row.addSelectionIndicator(colors, choice.key == selectedKey)
            row.colorKey("title:" + choice.key)
            rows.addView(row, widgets.groupRow(row, index, choices.size, choice.key == selectedKey, GroupRole.CHOICE))
        }
        showBottomMenu(activity, dialog, colors, title = null, rows = rows)
    }

    fun bottomDialog(activity: Activity): Dialog = BottomMenuDialog(activity).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setCancelable(true)
    }

    private fun showBottomMenu(activity: Activity, dialog: Dialog, colors: RexMeeColors,
                               title: String?, rows: LinearLayout) {
        val maxListHeight = (activity.resources.displayMetrics.heightPixels * 0.62f).toInt()
        val scroll = object : ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val mode = MeasureSpec.getMode(heightMeasureSpec)
                val allowedHeight = if (mode == MeasureSpec.UNSPECIFIED) maxListHeight
                    else minOf(maxListHeight, MeasureSpec.getSize(heightMeasureSpec))
                super.onMeasure(widthMeasureSpec,
                    MeasureSpec.makeMeasureSpec(allowedHeight, MeasureSpec.AT_MOST))
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            addView(rows)
        }
        val sheet = bottomSheet(activity, dialog, colors, contentPadding = SheetGeometry.SIDE_DP, scroll = scroll)
        if (!title.isNullOrBlank()) {
            dialog.setTitle(title)
            sheet.addView(RexMeeTextView(activity).apply {
                text = title
                textSize = 16f
                setTextColor(colors.text)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(activity, 8), 0, dp(activity, 8))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isAccessibilityHeading = true
            }, LinearLayout.LayoutParams(-1, -2))
        }
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        showBottomSheet(activity, dialog, sheet, colors)
    }

    fun showStatus(activity: Activity, message: String, tone: FlowTone) {
        val colors = palette(activity)
        val dialog = bottomDialog(activity)
        val sheet = bottomSheet(activity, dialog, colors, contentPadding = SheetGeometry.SIDE_DP)
        sheet.addView(RexMeeTextView(activity).apply {
            text = message
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(colors.text)
            flowBlock(tone, colors)
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(activity, 48)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(activity, 6) })
        showBottomSheet(activity, dialog, sheet, colors)
    }

    /** Same title and result-card hierarchy for App and plugin update checks. */
    fun updateStatus(activity: Activity, message: String, tone: FlowTone): android.app.AlertDialog {
        val colors = palette(activity)
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 16), dp(activity, 8), dp(activity, 16), dp(activity, 8))
            addView(HubWidgets(activity, colors).subheading(message).apply {
                flowBlock(tone, colors)
                gravity = Gravity.CENTER_VERTICAL
            }, LinearLayout.LayoutParams(-1, -2))
        }
        return RexMeeAlertBuilder(activity).setTitle("检查更新").setView(body).create()
    }

    fun showModelPicker(activity: Activity, dialog: Dialog, heading: View, rows: View) {
        val colors = palette(activity)
        val scroll = ScrollView(activity).apply { addView(rows) }
        val sheet = bottomSheet(activity, dialog, colors, contentPadding = SheetGeometry.SIDE_DP, scroll = scroll)
        heading.setPadding(0, dp(activity, 6), 0, dp(activity, 4))
        sheet.addView(heading, LinearLayout.LayoutParams(-1, -2))
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        showBottomSheet(activity, dialog, sheet, colors)
    }

    /** Compact result with the shared handle, theme and bounded scroll area. */
    fun showBottomResult(activity: Activity, dialog: Dialog, content: View) {
        val colors = palette(activity)
        val scroll = ScrollView(activity).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            addView(content, FrameLayout.LayoutParams(-1, -2))
        }
        val sheet = bottomSheet(activity, dialog, colors, contentPadding = SheetGeometry.SIDE_DP, scroll = scroll)
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        showBottomSheet(activity, dialog, sheet, colors)
    }

    fun showBottomForm(activity: Activity, dialog: Dialog, content: View) {
        val colors = palette(activity)
        val sheet = bottomSheet(activity, dialog, colors, contentPadding = 0, expanded = true)
        sheet.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        showBottomSheet(activity, dialog, sheet, colors)
    }

    fun showBottomReview(activity: Activity, dialog: Dialog, heading: View,
                         scroll: ScrollView, footer: View) {
        val colors = palette(activity)
        val sheet = bottomSheet(activity, dialog, colors, contentPadding = SheetGeometry.SIDE_DP, scroll = scroll)
        SheetGeometry.enclosedReview(heading,scroll,footer)
        sheet.addView(ReviewContent(activity, heading, scroll, footer), LinearLayout.LayoutParams(-1, -2))
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        showBottomSheet(activity, dialog, sheet, colors)
    }

    /** Give the list only the height left after measuring the fixed heading and actions. */
    private class ReviewContent(
        activity: Activity,
        private val heading: View,
        private val scroll: ScrollView,
        private val footer: View
    ) : ViewGroup(activity) {
        init {
            addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        private val sectionGap = dp(activity, SheetGeometry.SECTION_DP)
        private var headingGap = 0
        private var footerGap = 0
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val available = MeasureSpec.getSize(heightMeasureSpec)
            val bounded = MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED
            val natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            footer.measure(widthMeasureSpec, natural)
            heading.measure(widthMeasureSpec, natural)
            val hasHeading = heading.visibility == View.VISIBLE && heading.measuredHeight > 0
            val hasFooter = footer.visibility == View.VISIBLE && footer.measuredHeight > 0
            val hasScroll = scroll.visibility == View.VISIBLE && scroll.childCount > 0 && scroll.getChildAt(0).visibility == View.VISIBLE
            headingGap = if (hasHeading && (hasScroll || hasFooter)) sectionGap else 0
            footerGap = if (hasFooter && hasScroll) sectionGap else 0
            val fixedHeight = heading.measuredHeight + footer.measuredHeight + headingGap + footerGap
            val listHeight = if (bounded) MeasureSpec.makeMeasureSpec(
                (available - fixedHeight).coerceAtLeast(0), MeasureSpec.AT_MOST) else natural
            scroll.measure(widthMeasureSpec, listHeight)
            setMeasuredDimension(
                resolveSize(maxOf(heading.measuredWidth, scroll.measuredWidth, footer.measuredWidth),
                    widthMeasureSpec),
                resolveSize(fixedHeight + scroll.measuredHeight, heightMeasureSpec)
            )
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            val width = right - left
            val listTop = heading.measuredHeight + headingGap
            val footerTop = listTop + scroll.measuredHeight + footerGap
            heading.layout(0, 0, width, heading.measuredHeight)
            scroll.layout(0, listTop, width, listTop + scroll.measuredHeight)
            footer.layout(0, footerTop, width, footerTop + footer.measuredHeight)
        }
    }

    private fun bottomSheet(activity: Activity, dialog: Dialog, colors: RexMeeColors,
                            contentPadding: Int, scroll: ScrollView? = null,
                            expanded: Boolean = false): BottomMenuLayout {
        val side = dp(activity, contentPadding)
        val topRadius = dp(activity, 22).toFloat()
        val contentBottom = dp(activity, 10)
        val sheet = BottomMenuLayout(activity, scroll, expanded, dialog::cancel).apply {
            SurfaceInk.install(this, colors)
            cleanSurfaceShadow(colors, SurfaceDepth.SHEET)
            background = colors.panel(activity, Diffusion.Panel.SHEET, 0f).apply {
                cornerRadii = floatArrayOf(topRadius, topRadius, topRadius, topRadius, 0f, 0f, 0f, 0f)
            }
            setPadding(side, 0, side, contentBottom)
            setOnApplyWindowInsetsListener { _, insets ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bars = insets.getInsets(
                        WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout())
                    val keyboard = insets.isVisible(WindowInsets.Type.ime())
                    setPadding(side + bars.left, 0, side + bars.right,
                        contentBottom + if (keyboard) 0 else bars.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    setPadding(side + insets.stableInsetLeft, 0,
                        side + insets.stableInsetRight, contentBottom + insets.stableInsetBottom)
                }
                insets
            }
        }
        val handle = View(activity).apply {
            contentDescription = "收起弹层"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.isDismissable = true
                    info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS)
                }

                override fun performAccessibilityAction(host: View, action: Int, args: android.os.Bundle?): Boolean {
                    if (action != AccessibilityNodeInfo.ACTION_DISMISS)
                        return super.performAccessibilityAction(host, action, args)
                    dialog.cancel()
                    return true
                }
            }
            background = roundedFill(activity, Diffusion.panel(Diffusion.Panel.SHEET,colors.darkTheme).foreground, 2f).also { SurfaceInk.solidMark(this,it) }

        }
        sheet.addView(handle, LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(activity, 9)
            bottomMargin = dp(activity, 9)
        })
        if (dialog is BottomMenuDialog) dialog.sheet = sheet
        return sheet
    }

    private fun bottomOverlay(activity: Activity, dialog: Dialog, sheet: View) =
        object : FrameLayout(activity) {
            // A full-window canvas can project above the panel even when Android
            // clips the child's display list. Reuse the XML slide's own matrix.
            private val transform = android.view.animation.Transformation()
            private var previousY = Float.NaN
            private val position = ViewTreeObserver.OnPreDrawListener {
                if (previousY != sheet.y || sheet.animation != null) {
                    previousY = sheet.y
                    invalidate()
                }
                true
            }

            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                viewTreeObserver.addOnPreDrawListener(position)
            }
            override fun onDetachedFromWindow() {
                viewTreeObserver.removeOnPreDrawListener(position)
                super.onDetachedFromWindow()
            }

            override fun drawChild(canvas: android.graphics.Canvas, child: View, drawingTime: Long): Boolean {
                if (child === sheet && child.visibility == View.VISIBLE) {
                    val saved = canvas.save()
                    canvas.translate(child.left.toFloat(),child.top.toFloat())
                    val slide = child.animation
                    if (slide != null && !slide.hasEnded()) {
                        if (slide.isInitialized && slide.hasStarted()) {
                            transform.clear()
                            slide.getTransformation(drawingTime,transform)
                            canvas.concat(transform.matrix)
                        } else if (dialog !is BottomMenuDialog || !dialog.closing) {
                            canvas.translate(0f,child.height.toFloat())
                        }
                    }
                    canvas.concat(child.matrix)
                    ExteriorDepth.sheet(canvas,child)
                    canvas.restoreToCount(saved)
                }
                return super.drawChild(canvas,child,drawingTime)
            }
        }.apply {
            clipChildren = false
            clipToPadding = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { dialog.cancel() }
            addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            setOnApplyWindowInsetsListener { _, insets ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val top = insets.getInsets(
                        WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
                    val keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom
                    setPadding(0, top, 0, keyboard)
                } else {
                    @Suppress("DEPRECATION")
                    setPadding(0, insets.stableInsetTop, 0, 0)
                }
                insets
            }
        }

    private fun showBottomSheet(activity: Activity, dialog: Dialog, sheet: View, colors: RexMeeColors) {
        dialog.setContentView(bottomOverlay(activity, dialog, sheet))
        dialog.window?.let(::configureBottomWindow)
        dialog.show()
        dialog.window?.let { updateNavigationAppearance(it, colors) }
        animateBottomSheet(activity, sheet)
    }

    /** Place the panel inside a full-window host so only its contents avoid the navigation area. */
    private fun configureBottomWindow(window: Window) = with(window) {
        setBackgroundDrawableResource(android.R.color.transparent)
        setDimAmount(0.32f)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND or
            WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        statusBarColor = Color.TRANSPARENT
        navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setDecorFitsSystemWindows(false)
            attributes = attributes.apply { setFitInsetsTypes(0) }
        } else {
            @Suppress("DEPRECATION")
            decorView.systemUiVisibility = decorView.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
        setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
    }

    private fun updateNavigationAppearance(window: Window, colors: RexMeeColors) {
        val darkNavigationIcons = Color.luminance(colors.surface) > 0.5f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (darkNavigationIcons) mask else 0, mask)
        } else {
            @Suppress("DEPRECATION")
            val light = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (darkNavigationIcons)
                window.decorView.systemUiVisibility or light
            else window.decorView.systemUiVisibility and light.inv()
        }
    }

    private fun animateBottomSheet(activity: Activity, sheet: View) {
        sheet.requestApplyInsets()
        sheet.startAnimation(AnimationUtils.loadAnimation(activity, com.rexmee.app.R.anim.rexmee_bottom_menu_enter))
    }

    private class BottomMenuDialog(activity: Activity) :
        Dialog(activity, com.rexmee.app.R.style.RexMeeBottomMenuWindow) {
        var sheet: View? = null
        var closing = false
            private set

        override fun dispatchTouchEvent(event: MotionEvent): Boolean =
            closing || super.dispatchTouchEvent(event)

        private var allowCancel = true
        override fun setCancelable(flag: Boolean) {
            allowCancel = flag
            super.setCancelable(flag)
        }
        override fun cancel() {
            if (!allowCancel) return
            if (closing) return
            val panel = sheet
            if (!isShowing || panel == null || !panel.isLaidOut) {
                super.cancel()
                return
            }
            closing = true
            val slide = AnimationUtils.loadAnimation(context, com.rexmee.app.R.anim.rexmee_bottom_menu_exit)
            slide.setAnimationListener(object : Animation.AnimationListener {
                override fun onAnimationStart(animation: Animation) = Unit
                override fun onAnimationRepeat(animation: Animation) = Unit
                override fun onAnimationEnd(animation: Animation) {
                    panel.post { finishCancel() }
                }
            })
            panel.startAnimation(slide)
        }

        private fun finishCancel() = super.cancel()
    }

    private class BottomMenuLayout(
        activity: Activity,
        private val scroll: ScrollView?,
        private val expanded: Boolean,
        private val dismiss: () -> Unit
    ) : LinearLayout(activity) {
        override fun dispatchDraw(canvas: android.graphics.Canvas) {
            val saved = canvas.save()
            ExteriorDepth.clipSheet(canvas,this)
            ExteriorDepth.children(canvas,this)
            canvas.restoreToCount(saved)
            super.dispatchDraw(canvas)
        }

        private val onScroll = android.view.ViewTreeObserver.OnScrollChangedListener { invalidate() }
        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            viewTreeObserver.addOnScrollChangedListener(onScroll)
        }
        override fun onDetachedFromWindow() {
            viewTreeObserver.removeOnScrollChangedListener(onScroll)
            super.onDetachedFromWindow()
        }

        private val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
        private val dismissDistance = dp(activity, 56)
        private var startX = 0f
        private var startY = 0f
        private var dragAllowed = false
        private var dragging = false

        init {
            orientation = VERTICAL
            isClickable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val maxHeight = (MeasureSpec.getSize(heightMeasureSpec) * 0.90f).toInt()
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                return
            }
            val mode = if (expanded) MeasureSpec.EXACTLY else MeasureSpec.AT_MOST
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxHeight, mode))
        }

        private fun start(event: MotionEvent) {
            animate().cancel()
            translationY = 0f
            startX = event.rawX
            startY = event.rawY
            val contentTop = getChildAt(1)?.top ?: height
            dragAllowed = event.y < contentTop || (scroll != null &&
                (event.y < scroll.top || !scroll.canScrollVertically(-1)))
            dragging = false
        }

        private fun shouldDrag(event: MotionEvent): Boolean {
            val distance = event.rawY - startY
            return dragAllowed && distance > touchSlop &&
                distance > kotlin.math.abs(event.rawX - startX)
        }

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> start(event)
                MotionEvent.ACTION_MOVE -> if (shouldDrag(event)) {
                    dragging = true
                    return true
                }
            }
            return super.onInterceptTouchEvent(event)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (dragging || shouldDrag(event)) {
                    dragging = true
                    translationY = (event.rawY - startY - touchSlop).coerceAtLeast(0f)
                    return true
                }
                MotionEvent.ACTION_UP -> if (dragging) {
                    dragging = false
                    val distance = (event.rawY - startY - touchSlop).coerceAtLeast(0f)
                    if (distance >= dismissDistance) dismiss()
                    else animate().translationY(0f).setDuration(140).start()
                    return true
                }
                MotionEvent.ACTION_CANCEL -> if (dragging) {
                    dragging = false
                    animate().translationY(0f).setDuration(140).start()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }
}

