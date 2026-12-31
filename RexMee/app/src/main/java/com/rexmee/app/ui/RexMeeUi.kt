package com.rexmee.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.EditText
import android.view.View
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Button
import com.rexmee.app.core.RexMeeDestinations

internal enum class ActionRole { ORDINARY, PRIMARY, SECONDARY, DANGER, STOP }

/** UI-01 color tokens. Light/dark use the exact same geometry. */
internal data class RexMeeColors(
    val background: Int, val surface: Int, val subtle: Int,
    val text: Int, val secondaryText: Int, val accent: Int,
    val outline: Int, val selected: Int, val buttonText: Int
) {
    fun pageFill(route: PageRoute): Int = PageColorPool.fill(route, Color.luminance(surface) < .5f)
    // Starting ink for exposed captions. SurfaceInk validates the full field.
    fun pageSecondaryText(): Int = if (Color.luminance(surface) < .5f) secondaryText else 0xff47576a.toInt()
    // Retain the established blue hue where the ordinary accent lacks contrast.
    fun pageBlueActionText(): Int = blueActionText(lightInk = Color.luminance(surface) < .5f)
    fun blueActionText(lightInk: Boolean): Int =
        if (lightInk) 0xff91c8ff.toInt() else 0xff0a3986.toInt()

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
    fun posterScore() = 0xFFB74810.toInt()
    fun flowInk(): Int = if (darkTheme) Color.WHITE else Color.BLACK
    fun flowField(tone: FlowTone): Diffusion.Field = Diffusion.semantic(flowFill(tone),darkTheme,Color.WHITE)
    fun stopFill(): Int = 0xffae3510.toInt()
    fun stopField() = actionField(ActionRole.STOP)
    fun primaryActionField() = actionField(ActionRole.PRIMARY)
    fun actionField(role: ActionRole): Diffusion.Field = when (role) {
        ActionRole.PRIMARY -> Diffusion.semantic(accent, darkTheme)
        ActionRole.DANGER -> flowField(FlowTone.ERROR)
        ActionRole.SECONDARY, ActionRole.STOP -> {
            val base = if (role == ActionRole.STOP) stopFill() else selected
            if (darkTheme) Diffusion.single(base) else Diffusion.Field(
                RenderedColorPolicy.button(role), Color.BLACK, base, semanticBase = base, buttonRole = role)
        }
        ActionRole.ORDINARY -> error("Ordinary actions require a color identity")
    }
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

/** Chrome is projected by the full-window parent immediately before its child.
 * Scrolling content projects in its own coordinates, moving with the list. */
internal class RexMeeShadowHost(context: Context, private val equalChromeHeight: Boolean = false,
    private val squareChromePeers: Boolean = false) :
    android.widget.LinearLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        if (equalChromeHeight && orientation == HORIZONTAL) {
            // Detached circular navigation controls retain a true circle when
            // the adjacent segmented pill requires more room for scaled text.
            if (squareChromePeers) {
                val bar = ChromeMetrics(context).bar
                val squares = (0 until childCount).map(::getChildAt).filter {
                    val params = it.layoutParams
                    it.visibility != GONE && params.width == bar && params.height == bar
                }
                try {
                    var target = bar
                    for (attempt in 0 until 4) {
                        val required = (0 until childCount).map(::getChildAt)
                            .filter { it.visibility != GONE }.maxOfOrNull { it.measuredHeight } ?: bar
                        if (required <= target || squares.isEmpty()) break
                        target = required
                        for (child in squares) {
                            child.layoutParams.width = target
                            child.layoutParams.height = target
                        }
                        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
                    }
                } finally {
                    for (child in squares) {
                        child.layoutParams.width = bar
                        child.layoutParams.height = bar
                    }
                }
            }
            val h = equalizeChromeChildren(heightMeasureSpec)
            setMeasuredDimension(measuredWidth, resolveSize(h,heightMeasureSpec))
        }
    }
    init { clipChildren = false; clipToPadding = false }
    override fun dispatchDraw(canvas: android.graphics.Canvas) {
        if (parent !is RexMeeChromeLayer) ExteriorDepth.children(canvas,this)
        super.dispatchDraw(canvas)
    }
}

internal class RexMeeChromeLayer(context: Context) : FrameLayout(context) {
    override fun drawChild(canvas: android.graphics.Canvas, child: View, drawingTime: Long): Boolean {
        if (child is RexMeeShadowHost && child.visibility == View.VISIBLE && child.alpha > 0f) {
            val saved = canvas.save()
            canvas.translate(child.left.toFloat(),child.top.toFloat())
            canvas.concat(child.matrix)
            ExteriorDepth.children(canvas,child,child.alpha)
            canvas.restoreToCount(saved)
        }
        return super.drawChild(canvas,child,drawingTime)
    }
    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed,left,top,right,bottom)
        invalidate()
    }
}

internal fun View.removeSurfaceShadow() {
    ExteriorDepth.clear(this)
    stateListAnimator = null
    translationZ = 0f
    elevation = 0f
}

internal fun View.cleanSurfaceShadow(colors: RexMeeColors, role: SurfaceDepth, capsule: Boolean = true) {
    removeSurfaceShadow()
    clipToOutline = false
    ExteriorDepth.bind(this,role,colors,capsule = capsule)
}

/** All app-owned EditText widgets use one input factory; only a painted standalone field owns its own surface.
 * A card field is reached via its whole row. A compound field (composer/model
 * actions) owns its independent touch area but inherits the composite surface. */
internal enum class InputRole { STANDALONE, CARD_FIELD, COMPOUND_FIELD }

internal fun flatTextInput(context: Context, colors: RexMeeColors,
                           role: InputRole = InputRole.STANDALONE): EditText = EditText(context).apply {
    textSize = 15f
    backgroundTintList = null
    val fill = colors.groupFill(GroupColorPool.preferred(GroupColorPool.hash("input")))
    val field = Diffusion.ordinary(fill)
    // Keep the existing preferred ink; SurfaceInk reconciles embedded text
    // and hints against the actual parent surface, including focus changes.
    setTextColor(field.ink)
    setHintTextColor(field.ink)
    if (role == InputRole.STANDALONE)
        SurfaceInk.ordinary(this,"input",colors,12f)
    else background = null
    val minimum = if (role == InputRole.CARD_FIELD) 0 else context.rexDp(48f).toInt()
    minHeight = minimum
    minimumHeight = minimum
    if (role == InputRole.CARD_FIELD) {
        includeFontPadding = false
        setPadding(0, 0, 0, 0)
    } else {
        val h = context.rexDp(12f).toInt()
        val v = context.rexDp(10f).toInt()
        setPadding(h, v, h, v)
    }
}

/**
 * Single source of truth for every app-owned action button. Android Material's
 * default Button carries a StateListAnimator even when elevation is assigned 0;
 * when the view changes state that animator may reapply a raised shadow.
 *
 * Press feedback uses the same opaque field as the shared footer.
 */
internal fun flatActionButton(
    context: Context, value: String, palette: RexMeeColors, role: ActionRole,
    fontSizeSp: Float = 13f, onClick: () -> Unit
): Button = RexMeeButton(context).apply {
    text = value
    isAllCaps = false
    textSize = fontSizeSp
    minWidth = 0
    minimumWidth = 0
    minHeight = context.rexDp(48f).toInt()
    minimumHeight = context.rexDp(48f).toInt()

    // The native widget has a themed animator and background tint of its own.
    stateListAnimator = null
    elevation = 0f
    translationZ = 0f
    backgroundTintList = null
    semanticAction(palette, role, 12f)
    setOnClickListener { onClick() }
}

/**
 * App-owned icons reuse official Google Material Symbols Outlined VectorDrawable
 * resources. No custom Canvas geometry, no Lucide and no runtime icon downloads.
 */
internal fun materialSymbolView(context: Context, resId: Int, ink: Int): android.widget.ImageView =
    android.widget.ImageView(context).apply {
        setImageResource(resId)
        SurfaceInk.register(this,resId)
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
        SurfaceInk.register(this,icon)
        setColorFilter(ink)
        scaleType = ScaleType.FIT_CENTER
    }
}

internal class RexMeeMenuIcon(context: Context, ink: Int) :
    android.widget.ImageView(context) {
    init {
        setImageResource(com.rexmee.app.R.drawable.ms_menu)
        SurfaceInk.register(this,com.rexmee.app.R.drawable.ms_menu)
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
        SurfaceInk.register(this,icon)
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
        background = colors.panel(context, Diffusion.Panel.LOADING, 0f)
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
        val field = Diffusion.ordinary(pairing.circle,index)
        val hsv = FloatArray(3)
        Color.colorToHSV(pairing.symbol,hsv)
        if (SurfaceInk.limits(field).contrast(pairing.symbol) < 3)
            pairing = pairing.copy(symbol = SurfaceInk.symbol(hsv[0], field))
        background = DiffuseDrawable(field,pairing.circle).apply { cornerRadius = context.rexDp(24f) }
        symbol.setColorFilter(pairing.symbol)
    }
}
