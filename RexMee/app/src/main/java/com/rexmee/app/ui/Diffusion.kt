package com.rexmee.app.ui

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.util.LruCache
import kotlin.math.*

/** One opaque sRGB mesh. Android only scales the finished field; shapes are
 * clipped analytically at destination resolution, including asymmetric rows. */
internal object Diffusion {
    const val N = 72
    private val points = listOf(.09 to .16, .76 to .02, .97 to .76, .29 to .96, .47 to .41)
    private val weights by lazy {
        Array(N*N) { i ->
            val x = (i % N).toDouble()/(N-1)
            val y = (i / N).toDouble()/(N-1)
            val w = DoubleArray(points.size) { j ->
                val (u,v) = points[j]
                val d = .105 + (x-u)*(x-u) + (y-v)*(y-v)
                1.0/(d*d)
            }
            val total = w.sum()
            IntArray(w.size) { (w[it]*65536/total).roundToInt() }
        }
    }
    data class Field(val stops: List<Int>, val ink: Int, val seed: Int, val multi: Boolean = false) {
        fun pixels(): IntArray {
            val table = weights
            return IntArray(N*N) { i ->
                val w = table[i]
                var r = 32768; var g = 32768; var b = 32768
                for (j in w.indices) {
                    val c = stops[j]
                    r += w[j] * (c shr 16 and 255)
                    g += w[j] * (c shr 8 and 255)
                    b += w[j] * (c and 255)
                }
                rgb(r shr 16,g shr 16,b shr 16)
            }
        }
        // Selection, press and disabled states stay in the same hue family.
        fun state(mode: Int): Field {
            if (mode == 0) return this
            val scale = when (mode) { 1 -> 1.09f; 2 -> .54f; else -> .87f }
            val dv = when (mode) { 1 -> .075f; 2 -> -.04f; else -> -.115f }
            return copy(stops = stops.map { shift(it,0f,scale,dv,ink) })
        }
    }
    private fun rgb(r: Int,g: Int,b: Int) = -0x1000000 or (r shl 16) or (g shl 8) or b
    private fun shift(c: Int, hue: Float, scale: Float, dv: Float, ink: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c,hsv)
        hsv[0] = (hsv[0]+hue+360f)%360f
        hsv[1] = (hsv[1]*scale).coerceIn(.19f,.94f)
        hsv[2] = (hsv[2]+dv).coerceIn(.28f,.99f)
        // Leave margin for 8-bit rounding and filtering. Increase value
        // before reducing chroma, never composite against a white layer.
        var result = Color.HSVToColor(hsv)
        repeat(96) {
            val y = GroupColorPool.luminance(result)
            if (if (ink == Color.WHITE) y <= .163 else y >= .204) return result
            if (ink == Color.WHITE) hsv[2] -= .012f
            else if (hsv[2] < .985f) hsv[2] = min(.99f,hsv[2]+.012f)
            else hsv[1] = max(0f,hsv[1]-.012f)
            result = Color.HSVToColor(hsv)
        }
        return result
    }
    fun single(base: Int, seed: Int = base): Field {
        val ink = GroupColorPool.ink(base)
        val sign = if (seed and 1 == 0) 1f else -1f
        return Field(listOf(shift(base,-5f*sign,.88f,.105f,ink), shift(base,3f*sign,1.08f,-.04f,ink),
            shift(base,6f*sign,.91f,.055f,ink),shift(base,-3f*sign,1.13f,-.129f,ink),
            shift(base,0f,1f,0f,ink)),ink,seed)
    }
    /** Fixed semantic badges use the same mesh, not the random object allocator.
     * Constrain each anchor for the approved white foreground. */
    fun fixedBadge(anchors: List<Int>, seed: Int): Field {
        require(anchors.size == points.size)
        return Field(anchors.map { shift(it,0f,1f,0f,Color.WHITE) }, Color.WHITE, seed)
    }
    private fun harmony(hue: Float, dark: Boolean, seed: Int, panel: Boolean): Field {
        val ink = if (dark) Color.WHITE else Color.BLACK
        val turns = if (!panel || seed and 1 == 0) 1f else -1f
        val offsets = floatArrayOf(-38f,19f,50f,-16f,2f)
        val chroma = floatArrayOf(.47f,.38f,.54f,.43f,.33f)
        val colors = offsets.indices.map { i ->
            val h = (hue + turns*offsets[i] + 360f)%360f
            val sat = chroma[i] + (if (panel) .14f else 0f) + (if (dark) .16f else 0f)
            val value = if (dark) (if (panel) .54f else .43f) - i*.028f else .98f-i*.022f
            val hsv = floatArrayOf(h,sat,value)
            var c = Color.HSVToColor(hsv)
            val low = if (panel) .32 else .424
            val high = if (panel) .115 else .073
            while (if (dark) GroupColorPool.luminance(c)>high else GroupColorPool.luminance(c)<low) {
                if (dark) hsv[2] -= .012f
                else if (hsv[2] < .98f) hsv[2] += .01f else hsv[1] -= .01f
                c = Color.HSVToColor(hsv)
            }
            c
        }
        return Field(colors,ink,seed,true)
    }
    // A permutation of the twelve hue sectors, constrained by the paired
    // route graph. Keep mesh direction aligned between related pages so
    // their edges cannot cross the same hue at the same screen position.
    private val sectors = intArrayOf(6,8,10,4,9,5,11,7,1,0,2,3)
    fun page(route: PageRoute, dark: Boolean): Field {
        // Keep the route graph and its paired identities across both themes.
        // Spread hues evenly so two close legacy swatches cannot collapse.
        val slot = PageColorPool.index(route)
        return harmony((sectors[slot]*150f+15f)%360f,dark,slot,false)
    }
    enum class Panel { LEADING, TITLE, ACTION, NAVIGATION, ASSISTANT, SELECTION, SHEET, FOOTER,
        SEARCH, BREADCRUMB, COMPOSER, BROWSER, LOADING, MODEL }
    fun panel(role: Panel,dark: Boolean): Field {
        val slot = role.ordinal
        return harmony((slot*137.508f)%360f,dark,slot,true)
    }
    private val cache = LruCache<Field,Bitmap>(112)
    fun bitmap(field: Field): Bitmap = cache.get(field) ?: Bitmap.createBitmap(
        field.pixels(),N,N,Bitmap.Config.ARGB_8888).also { cache.put(field,it) }
}

internal class DiffuseDrawable(val field: Diffusion.Field, base: Int = field.stops.last(),
                               private val interactive: Boolean = false) : GradientDrawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val path = Path()
    private var mode = 0
    internal var active = field
        private set
    private var dirty = true
    init { setColor(base) }
    override fun isStateful() = interactive
    override fun onStateChange(stateSet: IntArray): Boolean {
        if (!interactive) return false
        val next = when {
            android.R.attr.state_enabled !in stateSet -> 2
            android.R.attr.state_pressed in stateSet -> 3
            android.R.attr.state_selected in stateSet || android.R.attr.state_focused in stateSet -> 1
            else -> 0
        }
        if (mode == next) return false
        mode = next
        active = field.state(mode)
        dirty = true
        invalidateSelf()
        return true
    }
    override fun onBoundsChange(bounds: Rect) { super.onBoundsChange(bounds); dirty = true }
    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        if (dirty) {
            val rect = RectF(bounds)
            val shader = BitmapShader(Diffusion.bitmap(active), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shader.setLocalMatrix(Matrix().apply {
                setRectToRect(RectF(0f,0f,Diffusion.N.toFloat(),Diffusion.N.toFloat()),rect,Matrix.ScaleToFit.FILL)
            })
            paint.shader = shader
            path.reset()
            val radii = cornerRadii
            if (radii != null) path.addRoundRect(rect,radii,Path.Direction.CW)
            else path.addRoundRect(rect,cornerRadius,cornerRadius,Path.Direction.CW)
            dirty = false
        }
        canvas.drawPath(path,paint)
    }
}

internal val RexMeeColors.darkTheme get() = Color.luminance(surface) < .5f
internal fun RexMeeColors.panel(context: Context, role: Diffusion.Panel, radius: Float) =
    DiffuseDrawable(Diffusion.panel(role,darkTheme), interactive = true).apply { cornerRadius = context.rexDp(radius) }
