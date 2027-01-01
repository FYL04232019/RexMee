package com.rexmee.app.ui

import kotlin.math.*

/** D65 Lab/LCh tone policy. Hue is retained through gamut mapping; the mesh
 * always contains opaque sRGB values. No white/black compositing. */
internal object PerceptualTone {
    data class Tone(val l: Double, val c: Double, val h: Double)
    data class Band(val lowL: Double, val highL: Double, val lowC: Double, val highC: Double)
    data class Mean(val l: Double, val c: Double) {
        fun within(b: Band, tolerance: Double = 0.0) =
            l in (b.lowL-tolerance)..(b.highL+tolerance) &&
                c in (b.lowC-tolerance)..(b.highC+tolerance)
    }
    val darkBand = Band(28.0,43.0,22.0,55.0)

    fun tone(rgb: Int): Tone {
        val lab = GroupColorPool.lab(rgb)
        return Tone(lab[0], hypot(lab[1],lab[2]), atan2(lab[2],lab[1])*180/PI)
    }
    fun mean(samples: List<Int>): Mean {
        val tones = samples.map(::tone)
        return Mean(tones.map { it.l }.average(),tones.map { it.c }.average())
    }
    private fun linearRgb(l: Double, c: Double, h: Double): DoubleArray {
        val a = c*cos(h*PI/180); val b = c*sin(h*PI/180)
        val y = (l+16)/116; val x = y+a/500; val z = y-b/200
        fun inverse(n: Double) = if (n*n*n > .008856) n*n*n else (n-16.0/116)/7.787
        val xx = inverse(x)*.95047; val yy = inverse(y); val zz = inverse(z)*1.08883
        return doubleArrayOf(3.2404542*xx-1.5371385*yy-.4985314*zz,
            -.9692660*xx+1.8760108*yy+.0415560*zz,
            .0556434*xx-.2040259*yy+1.0572252*zz)
    }
    fun color(l: Double,c: Double,h: Double): Int {
        val light = l.coerceIn(2.0,98.0)
        var chroma = c.coerceAtLeast(0.0)
        var rgb = linearRgb(light,chroma,h)
        if (rgb.any { it < 0 || it > 1 }) {
            // Radially reduce chroma on the same L*/hue, never clip channels
            // independently and change a semantic color into another hue.
            var lo = 0.0; var hi = chroma
            repeat(18) {
                val mid = (lo+hi)/2
                if (linearRgb(light,mid,h).all { it in 0.0..1.0 }) lo = mid else hi = mid
            }
            chroma = lo
            rgb = linearRgb(light,chroma,h)
        }
        fun encode(v: Double): Int {
            val x = v.coerceIn(0.0,1.0)
            return ((if (x <= .0031308) 12.92*x else 1.055*x.pow(1.0/2.4)-.055)*255).roundToInt().coerceIn(0,255)
        }
        return -0x1000000 or (encode(rgb[0]) shl 16) or (encode(rgb[1]) shl 8) or encode(rgb[2])
    }
    fun adjust(rgb: Int, dl: Double, scale: Double, dh: Double = 0.0,
               dark: Boolean): Int {
        val t = tone(rgb)
        // Small reserve for quantization and filtering: sufficiently dark
        // for white ink or sufficiently bright for black and blue ink.
        val l = (t.l+dl).coerceIn(if (dark) 13.0 else 60.0,if (dark) 40.0 else 96.0)
        return color(l,t.c*scale,t.h+dh)
    }
    fun ordinaryBase(rgb: Int, dark: Boolean): Int {
        val t = tone(rgb)
        val l = if (dark) (40+(t.l-58)*.16).coerceIn(37.0,43.0)
                else (75+(t.l-58)*.20).coerceIn(70.0,81.0)
        val c = if (dark) (25+t.c*.32).coerceIn(38.0,56.0)
                else (34+t.c*.32).coerceIn(46.0,69.0)
        var result = color(l,c,t.h)
        // Avoid pale low-chroma blue/pink/cyan circle faces at the sRGB edge.
        // A small same-family move within the lightness band can recover
        // chroma without whitening or inventing a new hue.
        if (!dark) {
            var targetL = l
            while (tone(result).c < 36.0 && targetL > 72.0) {
                targetL -= .5
                result = color(targetL,c,t.h)
            }
        }
        return result
    }
    fun variant(rgb: Int, amount: Double): Int {
        if (amount == 0.0) return rgb
        val dark = tone(rgb).l < 52
        // Selected/disabled fills remain in the same perceptual family;
        // state-specific foreground/selection indicators remain authoritative.
        val disabled = amount >= .27
        val delta = if (disabled) (if (dark) -1.5 else 1.0) else -1.8
        return adjust(rgb,delta,if (disabled) .90 else 1.04,dark=dark)
    }
    fun ordinaryStops(base: Int, seed: Int): List<Int> {
        val dark = tone(base).l < 52
        if (!dark) return LightDecoration.ordinary(base)
        return originalStops(base,seed,dark)
    }
    // The dark allocator previously constrained each pair against both
    // original themes. Keep those reference samples for its graph only.
    fun allocationStops(base: Int, seed: Int, darkAllocation: Boolean): List<Int> =
        if (darkAllocation) originalStops(base,seed,tone(base).l < 52) else ordinaryStops(base,seed)

    private fun originalStops(base: Int, seed: Int, dark: Boolean): List<Int> {
        val sign = if (seed and 1 == 0) 1 else -1
        val lightness = doubleArrayOf(10.0,-6.0,6.0,-10.0,0.0)
        // Preserve sufficient lightness difference even when the dark
        // theme's brightest anchor reaches its contrast ceiling.
        if (dark) { lightness[1] = -11.0; lightness[3] = -16.0 }
        val chroma = doubleArrayOf(.94,1.04,.98,1.05,1.0)
        val hue = doubleArrayOf(-4.0,2.0,4.0,-2.0,0.0)
        return strengthen(lightness.indices.map { i -> adjust(base,lightness[i],chroma[i],hue[i]*sign,dark) },dark)
    }
    private fun strong(stops: List<Int>,margin: Double = 0.0): Boolean {
        val labs = sampled(stops)
        val span = labs.maxOf { it[0] } - labs.minOf { it[0] }
        val d2 = labs.maxOf { a -> labs.maxOf { b -> a.indices.sumOf { (a[it]-b[it]).pow(2) } } }
        return span >= ColorMesh.MIN_LIGHTNESS_SPREAD + margin &&
            d2 >= (ColorMesh.MIN_COLOR_SPREAD + margin).pow(2)
    }
    private fun strengthen(stops: List<Int>,dark: Boolean): List<Int> {
        if (strong(stops)) return stops
        var best = stops
        for (step in 1..12) {
            val v = step*2.5
            val deltas = listOf(v,-v,.7*v,-v,0.0)
            val candidate = stops.mapIndexed { i,c ->
                if (i==4) c else adjust(c,deltas[i],1.0,dark=dark)
            }
            if (strong(candidate,.25)) return candidate
            if (strong(candidate)) best = candidate
        }
        return best
    }
    fun state(stops: List<Int>,mode: Int,dark: Boolean,strengthControlled: Boolean = false): List<Int> {
        val dl = when (mode) { 1 -> -1.2; 2 -> if (dark) -1.0 else 1.0; else -> -2.0 }
        val dc = when (mode) { 1 -> 1.035; 2 -> .86; else -> 1.025 }
        val changed = stops.map { adjust(it,dl,dc,dark=dark) }
        return if (strengthControlled && mode!=2) strengthen(changed,dark) else changed
    }
    /** Compare corresponding real inner mesh positions, not source RGB.
     * Evaluate the ordinary allocator's enabled, selected, pressed and
     * disabled states; actual key-region distinctions survive interaction. */
    fun variants(base: Int, seed: Int, darkAllocation: Boolean = false): List<List<DoubleArray>> {
        val dark = tone(base).l < 52
        return listOf(0.0,.14,.27).flatMap { amount ->
            val fill = variant(base,amount)
            val stops = allocationStops(fill,seed,darkAllocation)
            (0..3).map { mode ->
                val actual = when {
                    mode == 0 -> stops
                    !dark && !darkAllocation -> LightDecoration.ordinary(fill,mode)
                    else -> state(stops,mode,dark,strengthControlled=true)
                }
                sampled(actual)
            }
        }
    }
    fun sampled(stops: List<Int>): List<DoubleArray> = ColorMesh.inner(stops).map(GroupColorPool::lab)
    fun separated(a: List<DoubleArray>,b: List<DoubleArray>,minimum: Double): Boolean =
        a.indices.all { i -> a[i].indices.sumOf { c -> (a[i][c]-b[i][c]).pow(2) } >= minimum*minimum }

    /** Public panels keep the original five hue identities and all compliant
     * pixels. Only out-of-band normal fields receive a small perceptual shift. */
    fun darkPanel(stops: List<Int>): List<Int> {
        val b = darkBand
        var result = stops
        repeat(12) {
            val m = mean(ColorMesh.inner(result))
            if (m.within(b)) return result
            val dl = (m.l.coerceIn(b.lowL+.35,b.highL-.35)-m.l).coerceIn(-7.0,7.0)
            val dc = (m.c.coerceIn(b.lowC+.6,b.highC-.6)/m.c.coerceAtLeast(1.0)).coerceIn(.85,1.15)
            result = result.map { adjust(it,dl,dc,dark=true) }
        }
        return result
    }
    // Ordinary foregrounds stay on the card hue. Keep a reserve for the
    // legacy identity swatch as well as the rendered field and its states.
    private val inks = java.util.concurrent.ConcurrentHashMap<Int,Int>()
    fun cardInk(fill: Int) = inks.computeIfAbsent(fill) {
        val t = tone(fill)
        val dark = t.l < 52
        val center = if (dark) t.h else tone(LightDecoration.ordinary(fill).last()).h
        val level = if (dark) 90.0 else 30.0
        val preferred = color(level,45.0,center)
        if (GroupColorPool.contrast(fill,preferred) >= 4.55) preferred
        else color(level + if (dark) 5.0 else -5.0,45.0,center)
    }
}

/** Single interpolation implementation shared by Android and the pure
 * color allocator. Nine interior samples are taken from the same 72² mesh. */
internal object ColorMesh {
    const val N = 72
    const val MIN_LIGHTNESS_SPREAD = 6.0
    const val MIN_COLOR_SPREAD = 8.0
    private val positions = listOf(.25,.50,.75).map { (it*(N-1)).roundToInt() }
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
    fun pixel(stops: List<Int>,i: Int): Int {
        val w = weights[i]
        var r = 32768; var g = 32768; var b = 32768
        for (j in w.indices) {
            val c = stops[j]
            r += w[j] * (c shr 16 and 255)
            g += w[j] * (c shr 8 and 255)
            b += w[j] * (c and 255)
        }
        return -0x1000000 or ((r shr 16) shl 16) or ((g shr 16) shl 8) or (b shr 16)
    }
    fun pixels(stops: List<Int>): IntArray = IntArray(N*N) { pixel(stops,it) }
    fun inner(stops: List<Int>) = positions.flatMap { y -> positions.map { x -> pixel(stops,y*N+x) } }
}
