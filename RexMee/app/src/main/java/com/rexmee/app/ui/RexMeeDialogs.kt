package com.rexmee.app.ui

import android.app.Activity
import com.rexmee.app.core.MovieTitleChoice
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Global app-owned option sheet. Confirmations, credential forms and poster
 * previews remain Android AlertDialogs, globally styled via styles.xml.
 * No action is automatically authorized: onSelected fires only after a tap.
 */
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

    /**
     * Center alerts: 24dp side margins, max 560dp, 75% viewport height.
     * Built-in title/positive-negative button panels remain outside a
     * scrollable content panel (including wrapped custom views).
     */
    fun installAlertSizing(activity: Activity, dialog: android.app.AlertDialog) {
        val window = dialog.window ?: return
        val width = (activity.resources.displayMetrics.widthPixels -
            dp(activity, 48)).coerceAtLeast(dp(activity, 200))
            .coerceAtMost(dp(activity, 560))
        val maxHeight = (activity.resources.displayMetrics.heightPixels * 0.75f).toInt()

        // Set width and gravity while the dialog is still detached so its first frame is centered.
        window.setGravity(Gravity.CENTER)
        window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        val decor = window.decorView
        decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                decor.viewTreeObserver.removeOnPreDrawListener(this)
                if (activity.isFinishing || activity.isDestroyed || !dialog.isShowing ||
                    decor.height <= maxHeight) return true

                // Measure wrapped content once, then lay out an oversized alert before it is drawn.
                window.setLayout(window.attributes.width, maxHeight)
                return false
            }
        })
    }

    data class Action(val label: String, val run: () -> Unit)

    fun actions(activity: Activity, title: String, choices: List<Action>) =
        optionSheet(activity, title, choices.map { it.label }, selectedIndex = null) { choice ->
            choices[choice].run()
        }

    fun options(activity: Activity, title: String, choices: Array<String>,
                selectedIndex: Int? = null, onSelected: (Int) -> Unit) =
        optionSheet(activity, title, choices.asList(), selectedIndex, onSelected)

    private fun optionSheet(activity: Activity, title: String, choices: List<String>,
                            selectedIndex: Int?, onSelected: (Int) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed || choices.isEmpty()) return
        val colors = palette(activity)
        val dialog = bottomMenuDialog(activity)
        val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        for (i in choices.indices) {
            val titleText = choices[i]
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(activity, 52)
                setPadding(dp(activity, 14), dp(activity, 7),
                    dp(activity, 14), dp(activity, 7))
                isClickable = true
                isFocusable = true
                contentDescription = titleText
                background = RippleDrawable(ColorStateList.valueOf(colors.selected),
                    roundedFill(activity, colors.surface, 12f), null)
                setOnClickListener {
                    dialog.dismiss()
                    onSelected(i)
                }
            }
            row.addView(TextView(activity).apply {
                text = titleText
                textSize = 15f
                setTextColor(colors.text)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (selectedIndex == i) {
                row.addView(materialSymbolView(activity,
                    com.rexmee.app.R.drawable.ms_check_circle_filled, colors.accent),
                    LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20)))
            }
            rows.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        showBottomMenu(activity, dialog, colors, title, rows)
    }

    /** Compact two-line TMDB title radio sheet. No linked-text decoration. */
    fun titleOptions(activity: Activity, choices: List<MovieTitleChoice>,
                     selectedKey: String, onSelected: (MovieTitleChoice) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed || choices.isEmpty()) return
        val colors = palette(activity)
        val dialog = bottomMenuDialog(activity)
        val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        choices.forEach { choice ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(activity, 66)
                setPadding(dp(activity, 12), dp(activity, 8),
                    dp(activity, 12), dp(activity, 8))
                isClickable = true
                isFocusable = true
                contentDescription = choice.title + "，" + choice.label
                background = RippleDrawable(ColorStateList.valueOf(colors.selected),
                    roundedFill(activity, colors.surface, 12f), null)
                setOnClickListener {
                    dialog.dismiss()
                    onSelected(choice)
                }
            }
            row.addView(materialSymbolView(activity,
                if (choice.key == selectedKey)
                    com.rexmee.app.R.drawable.ms_check_circle_filled
                else com.rexmee.app.R.drawable.ms_radio_button_unchecked,
                if (choice.key == selectedKey) colors.accent else colors.secondaryText),
                LinearLayout.LayoutParams(dp(activity, 22), dp(activity, 22)).apply {
                    rightMargin = dp(activity, 14)
                })
            val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(activity).apply {
                text = choice.title
                textSize = 16f
                setTextColor(colors.text)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 3
            })
            texts.addView(TextView(activity).apply {
                text = choice.label
                textSize = 13f
                setTextColor(colors.secondaryText)
            })
            row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            rows.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        showBottomMenu(activity, dialog, colors, title = null, rows = rows)
    }

    private fun bottomMenuDialog(activity: Activity) = Dialog(activity).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setCancelable(true)
        setCanceledOnTouchOutside(true)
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
        val side = dp(activity, 8)
        val topRadius = dp(activity, 22).toFloat()
        val contentBottom = dp(activity, 10)
        val sheet = BottomMenuLayout(activity, scroll, dialog::cancel).apply {
            background = GradientDrawable().apply {
                setColor(colors.surface)
                cornerRadii = floatArrayOf(topRadius, topRadius, topRadius, topRadius, 0f, 0f, 0f, 0f)
            }
            setPadding(side, 0, side, contentBottom)
            setOnApplyWindowInsetsListener { _, insets ->
                val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    insets.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()).bottom
                else insets.systemWindowInsetBottom
                setPadding(side, 0, side, contentBottom + bottom)
                insets
            }
        }
        val handle = View(activity).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = roundedFill(activity, colors.secondaryText, 2f)
            alpha = 0.38f
        }
        sheet.addView(handle, LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(activity, 9)
            bottomMargin = dp(activity, 9)
        })
        if (!title.isNullOrBlank()) {
            dialog.setTitle(title)
            sheet.addView(TextView(activity).apply {
                text = title
                textSize = 16f
                setTextColor(colors.text)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 14), dp(activity, 8))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isAccessibilityHeading = true
            }, LinearLayout.LayoutParams(-1, -2))
        }
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        dialog.setContentView(sheet)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setGravity(Gravity.BOTTOM)
            setWindowAnimations(com.rexmee.app.R.style.RexMeeBottomMenuAnimation)
            setDimAmount(0.32f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            navigationBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isNavigationBarContrastEnforced = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setDecorFitsSystemWindows(false)
            } else {
                @Suppress("DEPRECATION")
                decorView.systemUiVisibility = decorView.systemUiVisibility or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            }
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
        dialog.window?.let { window ->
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
        sheet.requestApplyInsets()
    }

    private class BottomMenuLayout(
        activity: Activity,
        private val scroll: ScrollView,
        private val dismiss: () -> Unit
    ) : LinearLayout(activity) {
        private val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
        private val dismissDistance = dp(activity, 56)
        private var startX = 0f
        private var startY = 0f
        private var startedInList = false
        private var dragging = false

        init {
            orientation = VERTICAL
            isClickable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        private fun start(event: MotionEvent) {
            animate().cancel()
            translationY = 0f
            startX = event.rawX
            startY = event.rawY
            startedInList = event.y >= scroll.top
            dragging = false
        }

        private fun shouldDrag(event: MotionEvent): Boolean {
            val distance = event.rawY - startY
            return distance > touchSlop && distance > kotlin.math.abs(event.rawX - startX) &&
                (!startedInList || !scroll.canScrollVertically(-1))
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
