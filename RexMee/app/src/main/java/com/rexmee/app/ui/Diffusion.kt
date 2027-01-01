package com.rexmee.app.ui

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.util.LruCache
import kotlin.math.*

/** One opaque sRGB mesh. Android only scales the finished field; shapes are
 * clipped analytically at destination resolution, including asymmetric rows. */
internal object Diffusion {
    const val N = ColorMesh.N
    const val MIN_LIGHTNESS_SPREAD = ColorMesh.MIN_LIGHTNESS_SPREAD
    const val MIN_COLOR_SPREAD = ColorMesh.MIN_COLOR_SPREAD
    data class Strength(val lightness: Double, val distance: Double) {
        fun meets(margin: Double = 0.0) =
            lightness >= MIN_LIGHTNESS_SPREAD + margin && distance >= MIN_COLOR_SPREAD + margin
    }
    /** Visible nine points in the actual interpolated field, inside rounded
     * rectangular, circular and pill surfaces, not the unclipped corners. */
    data class Field(val stops: List<Int>, val ink: Int, val seed: Int, val multi: Boolean = false,
                     val strengthControlled: Boolean = false, val perceptual: Boolean = false,
                     val lightBase: Int? = null, val lightHarmony: Harmony? = null, val pageComposite: Boolean = false,
                     val semanticBase: Int? = null, val buttonRole: ActionRole? = null,
                     val cardIndex: Int? = null, val cardInk: Int? = null,
                     val foregroundBase: Int? = null, val foregroundChroma: Int? = null) {
        // ink remains the contrast pole used by the original state transforms.
        val foreground get() = SurfaceInk.foreground(this)
        fun pixels(): IntArray = if (pageComposite) RenderedColorPolicy.page(stops) else ColorMesh.pixels(stops)
        fun strength(): Strength = measureStrength(ColorMesh.inner(stops))
        fun toneMean(): PerceptualTone.Mean = PerceptualTone.mean(ColorMesh.inner(stops))
        // Selection, press and disabled states stay in the same hue family.
        fun state(mode: Int): Field {
            if (mode == 0) return this
            buttonRole?.let { return copy(stops = RenderedColorPolicy.button(it, mode)) }
            semanticBase?.let { return copy(stops = RenderedColorPolicy.semantic(it,mode)) }
            lightBase?.let {
                return copy(stops = if (cardInk == null) LightDecoration.ordinary(it,mode)
                    else LightDecoration.card(it,mode))
            }
            lightHarmony?.let { return copy(stops = it.stops(mode)) }
            val scale = when (mode) { 1 -> 1.09f; 2 -> .54f; else -> .87f }
            val dv = when (mode) { 1 -> .075f; 2 -> -.04f; else -> -.115f }
            val transformed = copy(stops = if (perceptual)
                PerceptualTone.state(stops,mode,ink == Color.WHITE,strengthControlled)
                else stops.map { shift(it,0f,scale,dv,ink) })
            return if (!perceptual && strengthControlled && mode != 2) ensureStrength(transformed) else transformed
        }
    }
    internal fun measureStrength(samples: List<Int>): Strength {
        val labs = samples.map(GroupColorPool::lab)
        val spread = labs.maxOf { it[0] } - labs.minOf { it[0] }
        val distance = labs.maxOf { a -> labs.maxOf { b ->
            sqrt(a.indices.sumOf { (a[it]-b[it]).pow(2) })
        } }
        return Strength(spread,distance)
    }
    private val strengthCache = LruCache<Field,Field>(256)
    /** Preserve compliant surfaces. Strengthen the same field's bright and
     * dark anchors only as much as needed; keep its center, hue and all
     * existing ink-contrast clamps. No geometry or palette replacement. */
    private fun ensureStrength(field: Field): Field {
        strengthCache.get(field)?.let { return it }
        if (field.strength().meets()) return field.also { strengthCache.put(field,it) }
        var best = field
        for (step in 1..12) {
            val v = step*.025f
            val delta = listOf(v,-v,.7f*v,-v,0f)
            val candidate = field.copy(stops = field.stops.mapIndexed { i,c ->
                if (i == 4) c else shift(c,0f,1f,delta[i],field.ink)
            })
            if (candidate.strength().meets(.25)) return candidate.also { strengthCache.put(field,it) }
            if (candidate.strength().meets()) best = candidate
        }
        // All supported colors and enabled states are covered by regressions.
        // Leave the highest passing same-hue field if rounding prevents margin.
        return best.also { strengthCache.put(field,it) }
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
    fun single(base: Int, seed: Int = base, ink: Int = GroupColorPool.ink(base)): Field {
        val sign = if (seed and 1 == 0) 1f else -1f
        return ensureStrength(Field(listOf(shift(base,-5f*sign,.88f,.105f,ink), shift(base,3f*sign,1.08f,-.04f,ink),
            shift(base,6f*sign,.91f,.055f,ink),shift(base,-3f*sign,1.13f,-.129f,ink),
            shift(base,0f,1f,0f,ink)),ink,seed,strengthControlled = true))
    }
    /** Fixed status/action hue. The legacy dark and protected badge path remains exact. */
    fun semantic(base:Int,dark:Boolean,legacyInk:Int=GroupColorPool.ink(base)):Field =
        if(dark) single(base,ink=legacyInk).copy(foregroundBase=base) else Field(RenderedColorPolicy.semantic(base),Color.BLACK,base,
            semanticBase=base)

    /** Ordinary decorative surfaces use the v2.33 perceptual tone policy;
     * fixed semantic badges/status/primary actions keep single() unchanged. */
    fun ordinary(base: Int, seed: Int = base, preserveInk: Boolean = false): Field =
        Field(if (!preserveInk && PerceptualTone.tone(base).l >= 52) LightDecoration.card(base)
              else PerceptualTone.ordinaryStops(base,seed),
            GroupColorPool.ink(base),seed,strengthControlled=true,perceptual=true,
            lightBase=base.takeIf { PerceptualTone.tone(it).l >= 52 },
            cardIndex=seed.takeUnless { preserveInk }, cardInk=if (preserveInk) null else PerceptualTone.cardInk(base))

    /** The approved orange-gold score uses its existing two-tone anchors.
     * It shares the exact mesh and contrast constraint, not the single-hue
     * lightness floor; its chromatic spread is independently verified. */
    fun fixedBadge(anchors: List<Int>, seed: Int): Field {
        require(anchors.size == 5)
        return Field(anchors.map { shift(it,0f,1f,0f,Color.WHITE) }, Color.WHITE, seed)
    }
    data class Harmony(val angles: List<Double>, val saturation: List<Double>, val source: List<Int>) {
        fun stops(mode: Int) = LightDecoration.harmony(angles,saturation,source,mode)
    }
    private val lightFields = LruCache<Triple<Float,Int,Boolean>,Field>(48)
    fun discovery(hue: Float, seed: Int) = harmony(hue,false,seed,false).copy(pageComposite=true)

    private fun harmony(hue: Float, dark: Boolean, seed: Int, panel: Boolean): Field {
        val key = Triple(hue,seed,panel)
        if (!dark) lightFields.get(key)?.let { return it }
        val ink = if (dark) Color.WHITE else Color.BLACK
        val turns = if (!panel || seed and 1 == 0) 1f else -1f
        val offsets = if (dark) listOf(-38f,19f,50f,-16f,2f) else LightDecoration.hsvOffsets.map { it.toFloat() }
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
        if (dark) return Field(if (panel) PerceptualTone.darkPanel(colors) else colors,ink,seed,true,perceptual=panel)
        val harmony = Harmony(LightDecoration.hsvOffsets.map { hue+turns*it },
            chroma.map { it.toDouble() + if (panel) .14 else 0.0 },colors)
        return Field(harmony.stops(0),ink,seed,true,perceptual=true,lightHarmony=harmony)
            .also { lightFields.put(key,it) }
    }
    // A permutation of the twelve hue sectors, constrained by the paired
    // route graph. Keep mesh direction aligned between related pages so
    // their edges cannot cross the same hue at the same screen position.
    private val sectors = intArrayOf(6,8,10,4,9,5,11,7,1,0,2,3)
    private fun pageHue(slot:Int)=(sectors[slot]*150f+15f)%360f

    /** Preserve original slots; only if compositing creates a collision, find
     * the smallest uniform five-degree center correction on the related-slot
     * graph. No route-specific exception, no lowered distance threshold. */
    private val lightPages by lazy {
        val slots=PageRoute.entries.map(PageColorPool::index).distinct().sorted()
        val fields=slots.associateWith{harmony(pageHue(it),false,it,false).copy(pageComposite=true)}.toMutableMap()
        val edges=PageColorPool.relatedRoutes.map{edge->edge.map(PageColorPool::index).sorted()}.distinct()
        fun separates(a:Field,b:Field):Boolean {
            val x=a.pixels();val y=b.pixels()
            return x.indices.all{GroupColorPool.distance(x[it],y[it])>=PageColorPool.MIN_ROUTE_DISTANCE}
        }
        var bad=edges.filter{(a,b)->!separates(fields.getValue(a),fields.getValue(b))}
        val corrected=mutableSetOf<Int>()
        val candidates=(5..30 step 5).flatMap{listOf(-it,it)}
        while(bad.isNotEmpty()){
            val endpoints=bad.flatten().distinct().filter{it !in corrected}.sortedWith(
                compareByDescending<Int>{slot->bad.count{slot in it}}.thenBy{it})
            var changed=false
            for(slot in endpoints){
                val neighbors=edges.filter{slot in it}.map{it.first{n->n!=slot}}
                val replacement=candidates.asSequence().map{offset->
                    harmony(pageHue(slot)+offset,false,slot,false).copy(pageComposite=true)
                }.firstOrNull{f->neighbors.all{separates(f,fields.getValue(it))}}
                if(replacement!=null){fields[slot]=replacement;corrected+=slot;changed=true;break}
            }
            check(changed){"Composited page allocation cannot preserve route separation"}
            bad=edges.filter{(a,b)->!separates(fields.getValue(a),fields.getValue(b))}
        }
        fields.toMap()
    }
    fun page(route: PageRoute, dark: Boolean): Field {
        val slot=PageColorPool.index(route)
        return if(dark) harmony(pageHue(slot),true,slot,false) else lightPages.getValue(slot)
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
                               private val interactive: Boolean = false,
                               val semanticStatus: Boolean = false) : GradientDrawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val path = Path()
    private var mode = 0
    internal var active = field
        private set
    private var dirty = true
    internal var face: FloatingFace? = null
        set(value) {
            if (field === value) return
            field = value
            dirty = true
            invalidateSelf()
        }
    internal fun outerRadius(width: Int, height: Int): Float {
        val limit = minOf(width,height)/2f
        return if (face?.capsule == true) limit else minOf(limit,cornerRadius)
    }
    override fun getOutline(outline: Outline) {
        if (face == null) return super.getOutline(outline)
        outline.setRoundRect(bounds,outerRadius(bounds.width(),bounds.height()))
    }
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
            val radius = face?.fit(rect,outerRadius(bounds.width(),bounds.height())) ?: cornerRadius
            val shader = BitmapShader(Diffusion.bitmap(active), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shader.setLocalMatrix(Matrix().apply {
                setRectToRect(RectF(0f,0f,Diffusion.N.toFloat(),Diffusion.N.toFloat()),rect,Matrix.ScaleToFit.FILL)
            })
            paint.shader = shader
            path.reset()
            val radii = cornerRadii
            if (radii != null) path.addRoundRect(rect,radii,Path.Direction.CW)
            else path.addRoundRect(rect,radius,radius,Path.Direction.CW)
            dirty = false
        }
        face?.draw(canvas)
        canvas.drawPath(path,paint)
    }
}

internal val RexMeeColors.darkTheme get() = Color.luminance(surface) < .5f
internal fun RexMeeColors.panel(context: Context, role: Diffusion.Panel, radius: Float) =
    DiffuseDrawable(Diffusion.panel(role,darkTheme), interactive = true).apply { cornerRadius = context.rexDp(radius) }
