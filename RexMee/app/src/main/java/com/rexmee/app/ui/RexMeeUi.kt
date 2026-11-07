package com.rexmee.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.EditText
import android.view.View
import android.view.ViewOutlineProvider
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Button
import com.rexmee.app.core.RexMeeDestinations

/** UI-01 color tokens. Light/dark use the exact same geometry. */
internal data class RexMeeColors(
    val background: Int, val surface: Int, val subtle: Int,
    val text: Int, val secondaryText: Int, val accent: Int,
    val outline: Int, val selected: Int, val buttonText: Int
) {
    companion object {
        fun forDark(dark: Boolean) = if (dark) RexMeeColors(
            Color.rgb(9, 19, 35), Color.rgb(17, 31, 49), Color.rgb(25, 43, 64),
            Color.rgb(244, 248, 255), Color.rgb(170, 187, 207), Color.rgb(62, 156, 255),
            Color.rgb(47, 66, 86), Color.rgb(23, 66, 113), Color.WHITE
        ) else RexMeeColors(
            Color.rgb(246, 247, 249), Color.WHITE, Color.rgb(239, 244, 250),
            Color.rgb(22, 34, 52), Color.rgb(103, 117, 134), Color.rgb(22, 105, 242),
            Color.rgb(225, 233, 241), Color.rgb(228, 240, 255), Color.WHITE
        )
    }
}

internal fun Context.rexDp(dp: Float): Float = dp * resources.displayMetrics.density

/** Single-layer rounded fill; the drawable never paints a border or fake shadow. */
internal fun roundedFill(context: Context, fill: Int, radius: Float = 14f): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = context.rexDp(radius)
    }

/**
 * One native elevation shadow, strictly following the existing rounded background
 * outline. Never add a grey backing View, drawable glow, blur bitmap or extra layer.
 * The caller supplies only the height; all existing color tokens stay unchanged.
 */
internal fun View.cleanSurfaceShadow(context: Context, heightDp: Float) {
    outlineProvider = ViewOutlineProvider.BACKGROUND
    clipToOutline = true
    stateListAnimator = null
    translationZ = 0f
    elevation = context.rexDp(heightDp)
}

/** All app-owned EditText widgets share a borderless, focus-aware single-layer fill. */
internal fun flatTextInput(context: Context, colors: RexMeeColors): EditText = EditText(context).apply {
    textSize = 15f
    setTextColor(colors.text)
    setHintTextColor(colors.secondaryText)
    backgroundTintList = null
    background = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), roundedFill(context, colors.selected, 12f))
        addState(intArrayOf(), roundedFill(context, colors.subtle, 12f))
    }
    backgroundTintList = null
    minHeight = context.rexDp(48f).toInt()
    minimumHeight = context.rexDp(48f).toInt()
    val h = context.rexDp(12f).toInt()
    val v = context.rexDp(10f).toInt()
    setPadding(h, v, h, v)
}

/**
 * Single source of truth for every app-owned action button. Android Material's
 * default Button carries a StateListAnimator even when elevation is assigned 0;
 * when the view changes state that animator may reapply a raised shadow.
 *
 * Keep exactly one borderless rounded fill and a clipped, flat pressed ripple.
 * System AlertDialog action buttons are intentionally not restyled here.
 */
internal fun flatActionButton(
    context: Context, value: String, ink: Int, fill: Int,
    fontSizeSp: Float = 13f, onClick: () -> Unit
): Button = Button(context).apply {
    text = value
    isAllCaps = false
    textSize = fontSizeSp
    setTextColor(ink)
    minWidth = 0
    minimumWidth = 0
    minHeight = context.rexDp(48f).toInt()
    minimumHeight = context.rexDp(48f).toInt()

    // The native widget has a themed animator and background tint of its own.
    stateListAnimator = null
    elevation = 0f
    translationZ = 0f
    backgroundTintList = null
    background = RippleDrawable(
        ColorStateList.valueOf(Color.argb(34, Color.red(ink), Color.green(ink), Color.blue(ink))),
        roundedFill(context, fill, 12f),
        roundedFill(context, Color.WHITE, 12f)
    )
    backgroundTintList = null
    setOnClickListener { onClick() }
}

/**
 * App-owned icons reuse official Google Material Symbols Outlined VectorDrawable
 * resources. No custom Canvas geometry, no Lucide and no runtime icon downloads.
 */
internal fun materialSymbolView(context: Context, resId: Int, ink: Int): android.widget.ImageView =
    android.widget.ImageView(context).apply {
        setImageResource(resId)
        setColorFilter(ink)
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
    }

internal class RexMeeTabIcon(context: Context, destination: Int, ink: Int) :
    android.widget.ImageView(context) {
    init {
        val icon = when (destination) {
            RexMeeDestinations.SEARCH -> com.rexmee.app.R.drawable.ms_explore
            RexMeeDestinations.SOURCES -> com.rexmee.app.R.drawable.ms_language
            RexMeeDestinations.DRIVES -> com.rexmee.app.R.drawable.ms_cloud
            RexMeeDestinations.ORGANIZE -> com.rexmee.app.R.drawable.ms_folder
            RexMeeDestinations.AI -> com.rexmee.app.R.drawable.ms_auto_awesome
            else -> com.rexmee.app.R.drawable.ms_draft
        }
        setImageResource(icon)
        setColorFilter(ink)
        scaleType = ScaleType.FIT_CENTER
    }
}

internal class RexMeeMenuIcon(context: Context, ink: Int) :
    android.widget.ImageView(context) {
    init {
        setImageResource(com.rexmee.app.R.drawable.ms_menu)
        setColorFilter(ink)
        scaleType = ScaleType.FIT_CENTER
    }
}

internal enum class BrowserAction { CLOSE, BACK, FORWARD, RELOAD, EXTERNAL }
internal class RexMeeBrowserIcon(context: Context, action: BrowserAction, ink: Int) :
    android.widget.ImageView(context) {
    init {
        val icon = when (action) {
            BrowserAction.CLOSE -> com.rexmee.app.R.drawable.ms_close
            BrowserAction.BACK -> com.rexmee.app.R.drawable.ms_arrow_back
            BrowserAction.FORWARD -> com.rexmee.app.R.drawable.ms_arrow_forward
            BrowserAction.RELOAD -> com.rexmee.app.R.drawable.ms_refresh
            BrowserAction.EXTERNAL -> com.rexmee.app.R.drawable.ms_open_in_new
        }
        setImageResource(icon)
        setColorFilter(ink)
        scaleType = ScaleType.FIT_CENTER
    }
}


/** The only ordinary loading visual: a centered spinner, never explanatory copy. */
internal fun centeredLoadingLayer(context: Context, colors: RexMeeColors): FrameLayout =
    FrameLayout(context).apply {
        visibility = View.GONE
        isClickable = true // Block stale content actions during a fresh read.
        isFocusable = true
        setBackgroundColor(colors.background)
        val size = context.rexDp(36f).toInt()
        val spinner = ProgressBar(context).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(colors.accent)
            contentDescription = "加载中"
        }
        addView(spinner, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
    }
