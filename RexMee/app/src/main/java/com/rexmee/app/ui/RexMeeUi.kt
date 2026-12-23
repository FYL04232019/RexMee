package com.rexmee.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.EditText
import android.view.View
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
    fun pageFill(route: PageRoute): Int = PageColorPool.fill(route, Color.luminance(surface) < .5f)
    // Owner authorized this token only for naked page captions; card/controls
    // continue using the original secondaryText and black/white GroupColorPool ink.
    fun pageSecondaryText(): Int = if (Color.luminance(surface) < .5f) secondaryText else 0xff47576a.toInt()
    // Only the explicitly marked, exposed stop/refresh text actions may
    // use this contrast compensation. The shared accent token never changes.
    fun pageBlueActionText(): Int =
        if (Color.luminance(surface) < .5f) 0xff72b6ff.toInt() else 0xff1052c0.toInt()

    /** One indexed color family in both themes; identity is independent of GroupRole. */
    fun groupColors(): IntArray = GroupColorPool.colors(Color.luminance(surface) < .5f)
    fun groupFill(identity: Int): Int = groupColors()[identity]
    fun groupInk(fill: Int): Int = GroupColorPool.ink(fill)
    fun groupSelectedFill(identity: Int): Int = GroupColorPool.variant(groupFill(identity), .14)
    fun groupDisabledFill(identity: Int): Int = GroupColorPool.variant(groupFill(identity), .27)
    fun flowFill(tone: FlowTone): Int = when (tone) {
        FlowTone.PREVIEW -> 0xFF00776C.toInt()
        FlowTone.ACTIVE -> 0xFF1669F2.toInt()
        FlowTone.DONE -> 0xFF18753B.toInt()
        FlowTone.WARNING -> 0xFF9D5104.toInt()
        FlowTone.ERROR -> 0xFFB72B43.toInt()
    }
    fun flowInk(): Int = Color.WHITE
    fun secondaryActionFill(): Int = if (Color.luminance(surface) < .5f) selected else Color.rgb(228, 236, 247)
    fun secondaryActionInk(): Int = if (Color.luminance(surface) < .5f) text else Color.rgb(32, 52, 79)
    companion object {
        fun forDark(dark: Boolean) = if (dark) RexMeeColors(
            Color.rgb(9, 19, 35), Color.rgb(17, 31, 49), Color.rgb(25, 43, 64),
            Color.rgb(244, 248, 255), Color.rgb(170, 187, 207), Color.rgb(62, 156, 255),
            Color.rgb(47, 66, 86), Color.rgb(23, 66, 113), Color.BLACK
        ) else RexMeeColors(
            Color.rgb(246, 247, 249), Color.WHITE, Color.rgb(239, 244, 250),
            Color.rgb(22, 34, 52), Color.rgb(103, 117, 134), Color.rgb(22, 105, 242),
            Color.rgb(225, 233, 241), Color.rgb(228, 240, 255), Color.WHITE
        )
    }
}

internal enum class GroupRole { LIST, ACTION, CHOICE, TARGET, PLAN, PARAMETER, ORIGINAL, ASSET }

internal fun Context.rexDp(dp: Float): Float = dp * resources.displayMetrics.density

/** Single-layer rounded fill; the drawable never paints a border or fake shadow. */
internal fun roundedFill(context: Context, fill: Int, radius: Float = 14f): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = context.rexDp(radius)
    }

/**
 * Shadows belong to the layout behind each surface, never to its background.
 * Drawing in the same bounded background was the source of clipped grey rims.
 * Existing fills, radii, positions and colors are kept untouched.
 */
private data class RexMeeShadowSpec(
    val fill: Int, val radius: Float, val floating: Boolean
)
private val rexmeeShadowSpecs = java.util.WeakHashMap<View, RexMeeShadowSpec>()

internal fun View.removeSurfaceShadow() {
    if (rexmeeShadowSpecs.remove(this) != null) (parent as? View)?.invalidate()
}

internal class RexMeeShadowHost(context: Context) : android.widget.LinearLayout(context) {
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowRect = RectF()

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    // The full-screen chrome host paints the top/bottom shadows itself. Other
    // containers continue using their original local shadow drawing contract.
    internal var drawOwnShadows: Boolean = true

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (drawOwnShadows) {
            for (i in 0 until childCount) drawShadowsOf(canvas, getChildAt(i))
        }
    }

    internal fun drawShadowsInto(canvas: Canvas, coordinateRoot: android.view.ViewGroup) {
        for (i in 0 until childCount) {
            drawShadowsOf(canvas, getChildAt(i), coordinateRoot)
        }
    }

    private fun drawShadowsOf(canvas: Canvas, child: View,
                              coordinateRoot: android.view.ViewGroup = this) {
        if (child.visibility != View.VISIBLE || child.width <= 0 || child.height <= 0) return
        rexmeeShadowSpecs[child]?.let { spec ->
            val bounds = android.graphics.Rect(0, 0, child.width, child.height)
            if (coordinateRoot === this) offsetDescendantRectToMyCoords(child, bounds)
            else coordinateRoot.offsetDescendantRectToMyCoords(child, bounds)
            shadowRect.set(bounds)
            val d = resources.displayMetrics.density
            // Parent-first drawing: the normal opaque child will cover the filled
            // shapes, leaving only clean, freely expanding shadows around its edge.
            shadowPaint.color = spec.fill
            shadowPaint.alpha = 255
            val farBlur = (if (spec.floating) 12f else 8f) * d
            val farY = (if (spec.floating) 3f else 2f) * d
            val nearBlur = (if (spec.floating) 5f else 3f) * d
            val nearY = (if (spec.floating) 1.2f else 0.8f) * d
            val farColor = Color.argb(if (spec.floating) 18 else 10, 2, 6, 23)
            val nearColor = Color.argb(if (spec.floating) 15 else 8, 2, 6, 23)
            shadowPaint.setShadowLayer(farBlur, 0f, farY, farColor)
            canvas.drawRoundRect(shadowRect, spec.radius, spec.radius, shadowPaint)
            shadowPaint.setShadowLayer(nearBlur, 0f, nearY, nearColor)
            canvas.drawRoundRect(shadowRect, spec.radius, spec.radius, shadowPaint)
            shadowPaint.clearShadowLayer()
        }
        // Toolbar action lives one level deeper than the title/leading pills.
        if (child is android.view.ViewGroup) {
            for (i in 0 until child.childCount) {
                drawShadowsOf(canvas, child.getChildAt(i), coordinateRoot)
            }
        }
    }
}

/**
 * Top/bottom chrome shadows are rendered against a full-screen canvas, not
 * inside their 56dp/72dp parent bounds. This is a drawing-only layer: the
 * floating controls remain in their original place and touch order.
 */
internal class RexMeeChromeLayer(context: Context) : FrameLayout(context) {
    internal var topChrome: RexMeeShadowHost? = null
    internal var bottomChrome: RexMeeShadowHost? = null

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child.visibility == View.VISIBLE &&
            (child === topChrome || child === bottomChrome)) {
            (child as RexMeeShadowHost).drawShadowsInto(canvas, this)
        }
        return super.drawChild(canvas, child, drawingTime)
    }
}

internal fun View.cleanSurfaceShadow(context: Context, heightDp: Float) {
    val original = background as? GradientDrawable ?: return
    val fill = original.color?.defaultColor ?: return
    rexmeeShadowSpecs[this] = RexMeeShadowSpec(
        fill = fill, radius = original.cornerRadius, floating = heightDp >= 3f
    )
    // No native elevation and no custom background: only the parent casts shadow.
    stateListAnimator = null
    translationZ = 0f
    elevation = 0f
    clipToOutline = false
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


/** Shared small animated indicator for operations that must leave controls accessible. */
internal fun inlineLoadingSpinner(context: Context, colors: RexMeeColors): ProgressBar =
    ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply {
        isIndeterminate = true
        indeterminateTintList = ColorStateList.valueOf(colors.accent)
        contentDescription = "正在加载"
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

/** Only existing left-side object icons in ordinary grouped cards use this
 * container. Independent action and state icons keep their original components. */
internal class ObjectCardIcon(context: Context, resource: Int, private val colors: RexMeeColors) :
    FrameLayout(context) {
    private val symbol = materialSymbolView(context, resource, colors.accent)
    internal var identityIndex = -1
        private set
    internal var pairing = ObjectIconPool.pair(0, Color.luminance(colors.surface) < .5f)
        private set
    init {
        val size = context.rexDp(24f).toInt()
        addView(symbol, LayoutParams(size, size, Gravity.CENTER))
        applyIdentity(0)
    }
    internal fun applyIdentity(index: Int) {
        if (identityIndex == index) return
        identityIndex = index
        pairing = ObjectIconPool.pair(index, Color.luminance(colors.surface) < .5f)
        background = roundedFill(context, pairing.circle, 24f)
        symbol.setColorFilter(pairing.symbol)
    }
}
