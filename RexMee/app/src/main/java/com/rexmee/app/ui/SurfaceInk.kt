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
        return measure(field.pixels()).also { bounds.put(field,it) }
    }

    private val overlays = android.util.LruCache<Pair<Diffusion.Field,Int>,Limits>(16)
    fun compositeLimits(field: Diffusion.Field, material: Int): Limits {
        val key = field to material
        overlays.get(key)?.let { return it }
        val pixels = field.pixels()
        val alpha = Color.alpha(material)
        fun blend(base: Int, top: Int) = (base * (255-alpha) + top * alpha + 127) / 255
        for (i in pixels.indices) {
            val c = pixels[i]
            pixels[i] = Color.rgb(blend(Color.red(c),Color.red(material)),
                blend(Color.green(c),Color.green(material)),blend(Color.blue(c),Color.blue(material)))
        }
        return measure(pixels).also { overlays.put(key,it) }
    }

    private fun measure(pixels: IntArray): Limits {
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
        return Limits(low,high)
    }

    // Search within the blue family. Never blend into ordinary text. An identity
    // that cannot support the minimum chroma is rejected before allocation.
    private data class BlueKey(val range: Limits, val ordinaryInk: Int, val accent: Int)
    private val blueCache = android.util.LruCache<BlueKey,Int>(512)
    private fun blueActionInk(colors: RexMeeColors, range: Limits, ordinaryInk: Int,
                              enabled: Boolean): Int {
        if (!enabled) return ordinaryInk
        val key = BlueKey(range,ordinaryInk,colors.accent)
        blueCache.get(key)?.let { return it }
        val light = ordinaryInk == Color.WHITE
        val base = colors.blueActionText(light)
        val result = when {
            range.contrast(colors.accent) >= 4.5 -> colors.accent
            range.contrast(base) >= 4.5 -> base
            else -> {
                // RGB chroma >= 64, hue 204–224°. Test every rounded candidate.
                var ink = base
                for (c in 128 downTo 64) {
                    val candidate = if (light) Color.rgb(255-c,255-c*2/5,255)
                        else Color.rgb(0,c*4/15,c)
                    ink = candidate
                    if (range.contrast(candidate) >= 4.5) break
                }
                ink
            }
        }
        blueCache.put(key,result)
        return result
    }
    private val slots = mutableMapOf<Pair<Boolean,Int>,Boolean>()
    fun supportsBlue(colors: RexMeeColors, index: Int): Boolean =
        slots.getOrPut(colors.darkTheme to index) {
            listOf(colors.groupFill(index),colors.groupSelectedFill(index),colors.groupDisabledFill(index)).all { fill ->
                val field = Diffusion.ordinary(fill,index)
                (0..3).all { state ->
                    val actual = field.state(state)
                    limits(actual).contrast(blueActionInk(colors,actual)) >= 4.5
                }
            }
        }

    fun requiresBlue(view: View): Boolean {
        if (view is TextView) return PageTextRoles.isActionText(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            val child = view.getChildAt(i)
            val bg = child.background
            if (bg != null && !(bg is android.graphics.drawable.ColorDrawable && Color.alpha(bg.color) == 0)) continue
            if (requiresBlue(child)) return true
        }
        return false
    }
    fun initialSlot(view: View, colors: RexMeeColors, start: Int): Int {
        if (!requiresBlue(view)) return start
        return (0 until GroupColorPool.size).map { (start + it * 7) % GroupColorPool.size }
            .first { supportsBlue(colors,it) }
    }

    internal fun blueActionInk(colors: RexMeeColors, field: Diffusion.Field,
                               enabled: Boolean = true): Int =
        if (enabled) blueActionInk(colors,limits(field),field.ink,true) else field.foreground

    /** Return false for ordinary labels, independently painted buttons, inputs,
     * radios and checks. Do not infer an action from a text color or text label. */
    fun applyBlueAction(view: TextView, colors: RexMeeColors, field: Diffusion.Field): Boolean {
        if (!PageTextRoles.isActionText(view)) return false
        val target = blueActionInk(colors,field,view.isEnabled)
        if (view.currentTextColor != target) view.setTextColor(target)
        return true
    }

    // Some App-owned hosts use an opaque solid surface, rather than a mesh.
    // Only designated bare text actions are projected against those surfaces.
    private fun applyBlueActionOnSolid(view: TextView, colors: RexMeeColors): Boolean {
        if (!PageTextRoles.isActionText(view)) return false
        var node: View? = view
        while (node != null) {
            val bg = node.background
            val fill = when (bg) {
                null -> null
                is DiffuseDrawable -> return applyBlueAction(view,colors,bg.active)
                is android.graphics.drawable.ColorDrawable -> bg.color
                is android.graphics.drawable.GradientDrawable -> bg.color?.defaultColor ?: return false
                else -> return false
            }
            if (fill != null && Color.alpha(fill) != 0) {
                if (Color.alpha(fill) != 255) return false
                val y = GroupColorPool.luminance(fill)
                val target = blueActionInk(colors,Limits(y,y),GroupColorPool.ink(fill),view.isEnabled)
                if (view.currentTextColor != target) view.setTextColor(target)
                return true
            }
            node = node.parent as? View
        }
        return false
    }

    private val symbols = WeakHashMap<ImageView,Long>()
    fun register(view: ImageView, resource: Int) { symbols[view] = GroupColorPool.hash(view.resources.getResourceEntryName(resource)) }
    private val originals = WeakHashMap<TextView,Pair<Int,Int>>()
    private data class Ordinary(val key: String, val preserveInk: Boolean)
    private val ordinary = WeakHashMap<View,Ordinary>()
    private val assigned = WeakHashMap<View,Int>()
    fun ordinary(view: View, key: String, colors: RexMeeColors, radius: Float, preserveInk: Boolean = view is EditText) {
        ordinary[view] = Ordinary(key,preserveInk)
        val slot = GroupColorPool.preferred(GroupColorPool.hash(key))
        decorate(view,colors,initialSlot(view,colors,slot),view.context.rexDp(radius))
    }
    fun releaseOrdinary(view: View) {
        ordinary.remove(view)
        assigned.remove(view)
        previous.remove(view)
    }
    private fun decorate(view: View, colors: RexMeeColors, slot: Int, radius: Float) {
        assigned[view] = slot
        val fill = colors.groupFill(slot)
        val floating = (view.background as? DiffuseDrawable)?.face
        view.background = DiffuseDrawable(Diffusion.ordinary(fill,slot,preserveInk = ordinary.getValue(view).preserveInk), fill,true).apply {
            cornerRadius = radius
            face = floating
        }
        if (view is TextView) {
            val ink = (view.background as DiffuseDrawable).active.foreground
            view.setTextColor(ink)
            if (view is EditText) view.setHintTextColor(ink)
        }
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
    private val destinations = WeakHashMap<View,Int>()
    private val titles = WeakHashMap<TextView,Unit>()
    fun destination(item: View, id: Int) { destinations[item] = id }
    fun title(view: TextView) { titles[view] = Unit }

    private data class ChromeKey(val field: Diffusion.Field, val id: Int?, val selected: Boolean,
                                 val pressed: Boolean, val material: Int?)
    private val chromeCache = android.util.LruCache<ChromeKey,Int>(128)

    // Destination identity is independent of order and visibility. The icon
    // and caption share one decision at the stricter text threshold.
    fun chromeInk(field: Diffusion.Field, id: Int?, selected: Boolean, pressed: Boolean,
                  material: Int?, colors: RexMeeColors): Int {
        val key = ChromeKey(field,id,selected,pressed,material)
        chromeCache.get(key)?.let { return it }
        val base = limits(field)
        val overlay = material?.let { compositeLimits(field,it) }
        // Include the bare field along the antialiased indicator edges.
        val range = if (overlay == null) base else Limits(min(base.minY,overlay.minY),max(base.maxY,overlay.maxY))
        val dark = field.ink == Color.WHITE
        val hue = if (id == null) PerceptualTone.tone(field.stops.last()).h else (id * 145.0 + 15.0) % 360.0
        val accent = if (selected) FloatArray(3).also { Color.colorToHSV(colors.accent,it) } else null
        val start = if (dark) 85 else 35
        val direction = if (dark) 1 else -1
        for (step in 0..35) {
            val level = (start + direction * step).toDouble()
            fun at(l: Double) = if (accent == null) PerceptualTone.color(l,45.0,hue)
                else LightDecoration.atLightness(accent[0].toDouble(),accent[1].toDouble(),l)
            val candidate = at(level)
            if (range.contrast(candidate) >= 4.55) {
                val result = if (pressed) at((level + direction * 5).coerceIn(5.0,95.0)) else candidate
                return result.also { chromeCache.put(key,it) }
            }
        }
        error("No readable chrome foreground for $key")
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
        val dark = colors.darkTheme
        val used = mutableSetOf<Int>()
        val iconSlots = mutableSetOf<Int>()
        var last = -1
        var lastIcon = -1
        fun choose(id: Long, prior: Int?, seen: MutableSet<Int>, before: Int, blue: Boolean = false): Int {
            fun allowed(slot: Int) = !blue || supportsBlue(colors,slot)
            if (seen.size == GroupColorPool.size) seen.clear()
            val start = prior ?: GroupColorPool.preferred(id)
            for (i in 0 until GroupColorPool.size) {
                val slot = (start + i*7)%GroupColorPool.size
                if (allowed(slot) && slot !in seen && (before < 0 || GroupColorPool.compatible(before,slot,dark))) return slot
            }
            // A stricter rendered-region constraint can exhaust the eligible
            // unused subset. Reuse only a compatible slot, not a near collision.
            return (0 until GroupColorPool.size).filter { allowed(it) &&
                (before < 0 || GroupColorPool.compatible(before,it,dark)) }
                .minBy { (it-start+GroupColorPool.size)%GroupColorPool.size }
        }
        fun walk(v: View, parent: Diffusion.Field?, parentSemantic: Boolean, key: Long, parentTabInk: Int? = null) {
            if (v.visibility != View.VISIBLE || v is android.webkit.WebView) return
            if (v is ObjectCardIcon) {
                parent?.cardIndex?.let(v::applyIdentity)
                return
            }
            val identity = GroupedRowColors.stableKey(v) ?: key
            val bg = v.background
            if (bg is DiffuseDrawable && ordinary.containsKey(v) && GroupedRowColors.identityIndex(v) == null) {
                // Hint is static display metadata, never use the user's input
                // content (including a password) as a surface identity.
                val label = if (v is EditText) v.hint?.toString().orEmpty() else ""
                val id = GroupColorPool.hash(ordinary.getValue(v).key+(if (v is EditText) ":"+label else "")) xor identity
                val slot = choose(id,previous[v],used,last,requiresBlue(v))
                used.add(slot); last = slot; previous[v] = slot
                if (assigned[v] != slot) decorate(v,colors,slot,bg.cornerRadius)
            }
            val surface = v.background
            val field = when (surface) {
                is NavigationIndicator -> parent
                is DiffuseDrawable -> surface.active
                null -> parent
                is android.graphics.drawable.ColorDrawable -> if (Color.alpha(surface.color)==0) parent else null
                else -> if (v is CompoundButton) parent else null
            }
            val tabInk = destinations[v]?.let { id ->
                field?.let { chromeInk(it,id,v.isSelected,v.isPressed,(surface as? NavigationIndicator)?.material,colors) }
            } ?: parentTabInk.takeIf { field === parent }
            // Semantic state icons and text retain the fixed state ink. Nested
            // independently painted controls still resolve their own fields.
            val semantic = if (surface is DiffuseDrawable) surface.semanticStatus
                else field != null && field === parent && parentSemantic
            if (v is TextView && (if (field != null) applyBlueAction(v,colors,field)
                    else applyBlueActionOnSolid(v,colors))) {
                // Explicit text actions are complete; do not run the ordinary
                // text/semantic fallback which would overwrite the blue ink.
                originals.remove(v)
            } else if (field != null && v is TextView) {
                val current = v.currentTextColor
                val old = originals[v]
                val original = if (old?.second == current) old.first else current
                val range = limits(field)
                val target = when {
                    tabInk != null -> tabInk
                    semantic -> field.ink
                    titles.containsKey(v) -> chromeInk(field,null,false,v.isPressed,null,colors)
                    field.cardInk != null && v !is EditText -> field.cardInk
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
                val tint = tabInk ?: field.cardInk ?: if (semantic) field.ink else {
                    val slot = choose(identity xor res,previous[v],iconSlots,lastIcon)
                    previous[v] = slot; iconSlots.add(slot); lastIcon = slot
                    val hue = (slot * 137.508f)%360f
                    symbol(hue,field,!v.isEnabled)
                }
                if (lastTint[v] != tint || v.colorFilter == null) { v.setColorFilter(tint); lastTint[v] = tint }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i),field,semantic,identity,tabInk)
        }
        walk(root,null,false,0L)
    }
}

internal fun TextView.semanticAction(colors: RexMeeColors, role: ActionRole, radius: Float) {
    backgroundTintList = null
    if (role == ActionRole.ORDINARY) {
        SurfaceInk.ordinary(this, "action:$text", colors, radius)
        return
    }
    setTextColor(paintActionSurface(colors, role, radius))
}

internal fun View.paintActionSurface(colors: RexMeeColors, role: ActionRole, radius: Float): Int {
    SurfaceInk.releaseOrdinary(this)
    val field = colors.actionField(role)
    background = DiffuseDrawable(field, field.seed, interactive = true,
        semanticStatus = !colors.darkTheme || role == ActionRole.STOP).apply {
        cornerRadius = context.rexDp(radius)
    }
    return field.ink
}
