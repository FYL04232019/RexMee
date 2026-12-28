package com.rexmee.app.ui

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import java.util.WeakHashMap
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Geometry belongs to the painted View. No background replacement or extra touch target. */
internal enum class SurfaceDepth { CARD, FLOATING, SHEET }

internal object ExteriorDepth {
    private data class Binding(val role: SurfaceDepth, val row: Int = -1)
    private val bindings = WeakHashMap<View, Binding>()
    fun clear(view: View) {
        bindings.remove(view)
        (view.background as? DiffuseDrawable)?.face = null
    }
    fun bind(view: View, role: SurfaceDepth, colors: RexMeeColors, row: Int = -1, capsule: Boolean = true) {
        bindings[view] = Binding(role, row)
        val surface = view.background as? DiffuseDrawable ?: return
        surface.face = if (role == SurfaceDepth.FLOATING)
            FloatingFace(view.context,colors,capsule)
        else null
        view.invalidateOutline()
    }

    // Blur a compact silhouette on a software bitmap once, never a window-sized
    // layer or a hardware Paint mask. Extend only the constant middle spans.
    private data class Tile(val role: SurfaceDepth, val width: Int, val height: Int,
                            val top: Float, val bottom: Float)
    private val cache = object : LruCache<Tile, Bitmap>(3 * 1024 * 1024) {
        override fun sizeOf(key: Tile, value: Bitmap) = value.byteCount
    }
    private fun outline(rect: RectF, top: Float, bottom: Float) = Path().apply {
        addRoundRect(rect, floatArrayOf(top,top,top,top,bottom,bottom,bottom,bottom), Path.Direction.CW)
    }
    private fun raster(tile: Tile, pad: Int): Bitmap {
        val w = tile.width + 2 * pad
        val h = tile.height + 2 * pad
        val bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val shape = outline(RectF(pad.toFloat(),pad.toFloat(),(w-pad).toFloat(),(h-pad).toFloat()),
            tile.top,tile.bottom)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val direction = if (tile.role == SurfaceDepth.SHEET) -1 else 1
        fun layer(dy: Float, sigma: Float, opacity: Float) {
            // Raster coordinates are dp. Invert SkBlurMask::ConvertRadiusToSigma.
            paint.maskFilter = BlurMaskFilter((sigma - .5f) / .57735f, BlurMaskFilter.Blur.NORMAL)
            paint.color = Color.argb((255 * opacity).roundToInt(), 2, 6, 23)
            canvas.save()
            canvas.translate(0f, dy * direction)
            canvas.drawPath(shape, paint)
            canvas.restore()
        }
        if (tile.role == SurfaceDepth.CARD) {
            layer(4f, 6f, .04f)
            layer(1f, 1f, .06f)
        } else {
            layer(10f, 15f, .10f)
            layer(3f, 5f, .14f)
        }
        return bitmap
    }

    private val filter = Paint(Paint.FILTER_BITMAP_FLAG)
    private fun project(canvas: Canvas, bounds: RectF, density: Float, top: Float, bottom: Float,
                        spec: Binding, alpha: Float) {
        val card = spec.role == SurfaceDepth.CARD
        val pad = if (card) 24 else 57
        val spread = pad * density
        if (canvas.quickReject(bounds.left-spread,bounds.top-spread,bounds.right+spread,
                bounds.bottom+spread, Canvas.EdgeType.AA)) return
        val limit = minOf(bounds.width(),bounds.height()) / 2f
        val upper = minOf(limit,top)
        val lower = minOf(limit,bottom)
        val fixed = ceil(maxOf(upper,lower)/density).toInt() + pad
        val cap = 2 * fixed + 2
        val width = (bounds.width()/density).roundToInt().coerceIn(1,cap)
        val height = (bounds.height()/density).roundToInt().coerceIn(1,cap)
        val key = Tile(spec.role, width, height, upper/density, lower/density)
        val image = cache.get(key) ?: raster(key,pad).also { cache.put(key,it) }
        val save = canvas.save()
        canvas.clipOutPath(outline(bounds,upper,lower))
        filter.alpha = (255 * alpha).roundToInt()
        val cut = fixed + pad
        fun cuts(size: Int) = if (size == cap) intArrayOf(0, cut, cut+2, size+2*pad)
            else intArrayOf(0, size+2*pad)
        fun spans(size: Int, start: Float, end: Float) = if (size == cap)
            floatArrayOf(start-spread, start+fixed*density, end-fixed*density, end+spread)
            else floatArrayOf(start-spread,end+spread)
        val sx = cuts(width)
        val sy = cuts(height)
        val dx = spans(width,bounds.left,bounds.right)
        val dy = spans(height,bounds.top,bounds.bottom)
        val src = Rect()
        val dst = RectF()
        for (y in 1..sy.lastIndex) for (x in 1..sx.lastIndex) {
            if (x == 2 && y == 2) continue // fully inside
            src.set(sx[x-1],sy[y-1],sx[x],sy[y])
            dst.set(dx[x-1],dy[y-1],dx[x],dy[y])
            canvas.drawBitmap(image,src,dst,filter)
        }
        canvas.restoreToCount(save)
    }

    fun clipSheet(canvas: Canvas, view: View) {
        val corners = (view.background as? DiffuseDrawable)?.cornerRadii ?: return
        canvas.clipPath(outline(RectF(0f,0f,view.width.toFloat(),view.height.toFloat()),corners[0],corners[4]))
    }

    /** Project from the window within the sheet transform before the opaque surface. */
    fun sheet(canvas: Canvas, view: View) {
        val spec = bindings[view] ?: return
        val corners = (view.background as? DiffuseDrawable)?.cornerRadii ?: return
        project(canvas,RectF(0f,0f,view.width.toFloat(),view.height.toFloat()),
            view.context.rexDp(1f),corners[0],corners[4],spec,1f)
    }

    // A transparent ring can reveal a neighbouring caster. Exclude every
    // floating outline in this host from the entire projection pass, including
    // actions nested inside the transparent toolbar slot.
    private fun cutouts(parent: ViewGroup): Path? {
        var result: Path? = null
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child.visibility != View.VISIBLE || child.alpha <= 0f || child.width == 0 || child.height == 0) continue
            val surface = child.background as? DiffuseDrawable
            val path = when {
                surface?.face != null && bindings[child]?.role == SurfaceDepth.FLOATING -> {
                    val radius = surface.outerRadius(child.width,child.height)
                    outline(RectF(0f,0f,child.width.toFloat(),child.height.toFloat()),radius,radius)
                }
                surface == null && child is ViewGroup && child !is RexMeeShadowHost ->
                    cutouts(child)?.apply { offset(-child.scrollX.toFloat(),-child.scrollY.toFloat()) }
                else -> null
            } ?: continue
            if (!child.matrix.isIdentity) path.transform(child.matrix)
            if (result == null) result = Path()
            result.addPath(path,child.left.toFloat(),child.top.toFloat())
        }
        return result
    }

    fun children(canvas: Canvas, parent: ViewGroup, alpha: Float = 1f) {
        val saved = canvas.save()
        cutouts(parent)?.let { canvas.clipOutPath(it) }
        projectChildren(canvas,parent,alpha)
        canvas.restoreToCount(saved)
    }

    private fun projectChildren(canvas: Canvas, parent: ViewGroup, alpha: Float) {
        var i = 0
        while (i < parent.childCount) {
            val child = parent.getChildAt(i++)
            if (child.visibility != View.VISIBLE || child.alpha <= 0f || child.width == 0 || child.height == 0) continue
            val saved = canvas.save()
            canvas.translate(child.left.toFloat(),child.top.toFloat())
            if (!child.matrix.isIdentity) canvas.concat(child.matrix)
            val opacity = alpha * child.alpha
            val binding = bindings[child]
            val surface = child.background as? DiffuseDrawable
            if (surface != null && binding != null) {
                // Consecutive rows form one exterior. No caster at each inner radius.
                var last = child
                var row = binding.row
                while (row >= 0 && i < parent.childCount) {
                    val next = parent.getChildAt(i)
                    if (next.visibility != View.VISIBLE || bindings[next]?.row != row + 1 ||
                        next.left != child.left || next.right != child.right || next.top < last.bottom) break
                    last = next
                    row++
                    i++
                }
                val tail = last.background as? DiffuseDrawable ?: surface
                val bounds = RectF(0f,0f,child.width.toFloat(),(last.bottom-child.top).toFloat())
                project(canvas,bounds,child.context.rexDp(1f),
                    surface.cornerRadii?.get(0) ?: surface.outerRadius(child.width,child.height),
                    tail.cornerRadii?.get(4) ?: tail.outerRadius(last.width,last.height),binding,opacity)
            } else if (child is ViewGroup && surface == null && child !is RexMeeShadowHost) {
                if (child is ScrollView && (child.getChildAt(0)?.height ?: 0) > child.height)
                    canvas.clipRect(-parent.width,0,parent.width+child.width,child.height)
                canvas.translate(-child.scrollX.toFloat(),-child.scrollY.toFloat())
                projectChildren(canvas,child,opacity)
            }
            canvas.restoreToCount(saved)
        }
    }
}
