package com.rexmee.app.ui

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.content.res.ColorStateList
import java.util.WeakHashMap
import kotlin.math.*

/** The bilinear reconstruction of each texel quad is inside its channel
 * box. Luminance is monotone in every channel, so these extrema cover all
 * subpixels, even on non-integral scales and with moving glyph bounds. */
internal object SurfaceInk {
    private val linear = DoubleArray(256) { i ->
        val v = i/255.0
        if (v <= .04045) v/12.92 else ((v+.055)/1.055).pow(2.4)
    }
    data class Limits(val minY: Double, val maxY: Double) {
        fun contrast(ink: Int): Double {
            val y = GroupColorPool.luminance(ink)
            return max((y+.05)/(maxY+.05),(minY+.05)/(y+.05)).coerceAtLeast(1.0)
        }
    }
    private val bounds = android.util.LruCache<Diffusion.Field,Limits>(256)
    fun limits(field: Diffusion.Field): Limits {
        bounds.get(field)?.let { return it }
        val pixels = field.pixels()
        val n = Diffusion.N
        var low = 1.0; var high = 0.0
        for (y in 0 until n-1) for (x in 0 until n-1) {
            val i = y*n+x
            var a = 0.0; var b = 0.0
            for (s in 0..16 step 8) {
                val w = when(s) { 16 -> .2126; 8 -> .7152; else -> .0722 }
                val p = pixels[i] shr s and 255
                val q = pixels[i+1] shr s and 255
                val r = pixels[i+n] shr s and 255
                val t = pixels[i+n+1] shr s and 255
                a += w*linear[(min(min(p,q),min(r,t))-1).coerceAtLeast(0)]
                b += w*linear[(max(max(p,q),max(r,t))+1).coerceAtMost(255)]
            }
            low = min(a,low); high = max(b,high)
        }
        return Limits(low,high).also { bounds.put(field,it) }
    }

    private val symbols = WeakHashMap<ImageView,Long>()
    fun register(view: ImageView, resource: Int) { symbols[view] = GroupColorPool.hash(view.resources.getResourceEntryName(resource)) }
    private val originals = WeakHashMap<TextView,Pair<Int,Int>>()
    private val ordinary = WeakHashMap<View,String>()
    private val assigned = WeakHashMap<View,Int>()
    fun ordinary(view: View, key: String, colors: RexMeeColors, radius: Float) {
        ordinary[view] = key
        val slot = GroupColorPool.preferred(GroupColorPool.hash(key))
        decorate(view,colors,slot,view.context.rexDp(radius))
    }
    fun releaseOrdinary(view: View) {
        ordinary.remove(view)
        assigned.remove(view)
        previous.remove(view)
    }
    private fun decorate(view: View, colors: RexMeeColors, slot: Int, radius: Float) {
        assigned[view] = slot
        val fill = colors.groupFill(slot)
        view.background = DiffuseDrawable(Diffusion.single(fill,slot), fill,true).apply { cornerRadius = radius }
        if (view is TextView) view.setTextColor(colors.groupInk(fill))
    }

    fun symbol(hue: Float, field: Diffusion.Field, muted: Boolean = false): Int {
        val range = limits(field)
        val light = field.ink == Color.WHITE
        val hsv = floatArrayOf(hue,if (muted) .38f else if (light) .54f else .93f,if (light) 1f else .67f)
        repeat(24) {
            val c = Color.HSVToColor(hsv)
            if (range.contrast(c) >= 3.05) return c
            if (light) hsv[1] = max(.10f,hsv[1]-.025f) else hsv[2] = max(.16f,hsv[2]-.025f)
        }
        return Color.HSVToColor(hsv)
    }
    fun install(root: View, colors: RexMeeColors) {
        // Resolve cross-group assignments before choosing the glyph tint,
        // including the first frame of a newly attached bottom sheet.
        fun attach() {
            GroupedRowColors.register(root.rootView)
            root.viewTreeObserver.addOnPreDrawListener {
                reconcile(root,colors)
                true
            }
        }
        if (root.isAttachedToWindow) attach()
        else root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.removeOnAttachStateChangeListener(this)
                attach()
            }
            override fun onViewDetachedFromWindow(v: View) {}
        })
    }
    private val lastTint = WeakHashMap<ImageView,Int>()
    fun forgetTint(view: ImageView) { lastTint.remove(view) }
    private val previous = WeakHashMap<View,Int>()
    fun reconcile(root: View, colors: RexMeeColors) {
        val used = mutableSetOf<Int>()
        val iconSlots = mutableSetOf<Int>()
        var last = -1
        var lastIcon = -1
        fun choose(id: Long, prior: Int?, seen: MutableSet<Int>, before: Int): Int {
            if (seen.size == GroupColorPool.size) seen.clear()
            val start = prior ?: GroupColorPool.preferred(id)
            for (i in 0 until GroupColorPool.size) {
                val slot = (start + i*7)%GroupColorPool.size
                if (slot !in seen && (before < 0 || GroupColorPool.compatible(before,slot))) return slot
            }
            return (0 until GroupColorPool.size).filterNot { it in seen }.maxBy {
                GroupColorPool.distance(colors.groupFill(it),colors.groupFill(before))
            }
        }
        fun walk(v: View, parent: Diffusion.Field?, parentSemantic: Boolean, key: Long) {
            if (v.visibility != View.VISIBLE || v is android.webkit.WebView || v is ObjectCardIcon) return
            val identity = GroupedRowColors.stableKey(v) ?: key
            val bg = v.background
            if (bg is DiffuseDrawable && ordinary.containsKey(v) && GroupedRowColors.identityIndex(v) == null) {
                val id = GroupColorPool.hash(ordinary.getValue(v)) xor identity
                val slot = choose(id,previous[v],used,last)
                used.add(slot); last = slot; previous[v] = slot
                if (assigned[v] != slot) decorate(v,colors,slot,bg.cornerRadius)
            }
            val surface = v.background
            val field = when (surface) {
                is DiffuseDrawable -> surface.active
                null -> parent
                is android.graphics.drawable.ColorDrawable -> if (Color.alpha(surface.color)==0) parent else null
                else -> if (v is CompoundButton) parent else null
            }
            // Semantic state icons and text retain the fixed state ink. Nested
            // independently painted controls still resolve their own fields.
            val semantic = if (surface is DiffuseDrawable) surface.semanticStatus
                else field != null && field === parent && parentSemantic
            if (field != null && v is TextView) {
                val current = v.currentTextColor
                val old = originals[v]
                val original = if (old?.second == current) old.first else current
                val range = limits(field)
                val target = when {
                    semantic -> field.ink
                    PageTextRoles.isBareBlueAction(v) && field.multi && range.contrast(colors.pageBlueActionText())>=4.5 -> colors.pageBlueActionText()
                    Color.alpha(original)==255 && range.contrast(original)>=4.5 -> original
                    original == colors.accent && range.contrast(colors.pageBlueActionText())>=4.5 -> colors.pageBlueActionText()
                    else -> field.ink
                }
                if (target != current) {
                    originals[v] = original to target
                    v.setTextColor(target)
                }
                if (v is EditText && range.contrast(v.currentHintTextColor)<4.5) v.setHintTextColor(field.ink)
                if (v is CompoundButton) v.tintChoice(field.ink)
            }
            if (field != null && v is ProgressBar && v.isIndeterminate) {
                val tint = if (semantic) field.ink else symbol(215f,field)
                if (v.indeterminateTintList?.defaultColor != tint)
                    v.indeterminateTintList = ColorStateList.valueOf(tint)
            }
            if (field != null && v is ImageView) symbols[v]?.let { res ->
                val tint = if (semantic) field.ink else {
                    val slot = choose(identity xor res,previous[v],iconSlots,lastIcon)
                    previous[v] = slot; iconSlots.add(slot); lastIcon = slot
                    val hue = (slot * 137.508f)%360f
                    symbol(hue,field,!v.isEnabled)
                }
                if (lastTint[v] != tint || v.colorFilter == null) { v.setColorFilter(tint); lastTint[v] = tint }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i),field,semantic,identity)
        }
        walk(root,null,false,0L)
    }
}

internal fun TextView.semanticAction(colors: RexMeeColors, primary: Boolean, radius: Float) {
    SurfaceInk.releaseOrdinary(this)
    val base = when {
        !primary -> colors.secondaryActionFill()
        text.toString() in setOf("删除","清除","清空","卸载","移除","确认删除","确认清空") -> colors.flowFill(FlowTone.ERROR)
        else -> colors.accent
    }
    val field = Diffusion.single(base)
    backgroundTintList = null
    background = DiffuseDrawable(field,base,true).apply { cornerRadius = context.rexDp(radius) }
    setTextColor(field.ink)
}
