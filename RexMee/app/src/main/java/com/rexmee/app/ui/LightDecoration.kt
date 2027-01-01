package com.rexmee.app.ui

import kotlin.math.*
import com.rexmee.app.core.DiscoveryCategory
import com.rexmee.app.ui.PerceptualTone.Band
import com.rexmee.app.ui.PerceptualTone.color
import com.rexmee.app.ui.PerceptualTone.mean
import com.rexmee.app.ui.PerceptualTone.tone

/** Only policy endpoints use a step of five. Never round measured values. */
internal object LightDecoration {
    data class Policy(val band: Band, val hueSpan: Double, val maxSpread: Double? = null) {
        init {
            require(listOfNotNull(band.lowL,band.highL,band.lowC,band.highC,hueSpan,maxSpread)
                .all { it % 5.0 == 0.0 })
        }
    }
    val single = Policy(Band(80.0,85.0,30.0,35.0),30.0,5.0)
    val multi = Policy(Band(75.0,85.0,30.0,65.0),85.0)
    val labOffsets = listOf(-.5,.25,.5,-.25,0.0).map { it * single.hueSpan }
    val hsvOffsets = listOf(-38,19,50,-16,2).map { it * multi.hueSpan / 88 }

    // Preserve the original allocation graph and input meshes. All eligible
    // edges are checked with both sets of actual pixels, including mixed pairs.
    private val fields = java.util.concurrent.ConcurrentHashMap<Long,List<Int>>()
    fun ordinary(base: Int, mode: Int = 0): List<Int> =
        fields.computeIfAbsent((base.toLong() shl 2) or mode.toLong()) { buildSingle(base,mode) }

    private val cardFields = java.util.concurrent.ConcurrentHashMap<Long,List<Int>>()
    fun card(base: Int, mode: Int = 0): List<Int> =
        cardFields.computeIfAbsent((base.toLong() shl 2) or mode.toLong()) {
            buildSingle(base,mode,align = true)
        }

    private fun buildSingle(base: Int, mode: Int, align: Boolean = false): List<Int> {
        val b = single.band
        val t = tone(base)
        // A monotone, periodic spacing correction for crowded families at
        // lower chroma. No reordering, per-slot exceptions or changes to IDs.
        val center = t.h + 4*sin(Math.toRadians(5*t.h))
        val delta = when (mode) { 1 -> -.5; 2 -> .65; 3 -> -.85; else -> 0.0 }
        val offset = if (align) 0.0 else ((t.l-75)*.2).coerceIn(-1.2,1.2)
        val level = (b.lowL+b.highL)/2 + offset + delta
        val chroma = b.highC - when (mode) { 1 -> .7; 2 -> 1.8; 3 -> .6; else -> .9 }
        // Reserve quantization headroom. Darker outer hue anchors
        // preserve chromatic separation near the sRGB red/blue boundary.
        val spread = requireNotNull(single.maxSpread)
        fun build(l: Double, c: Double, amplitude: Double): List<Int> =
            labOffsets.mapIndexed { i, offset ->
                val dl = when (i) { 0,2 -> -amplitude; 1,3 -> amplitude; else -> 0.0 }
                color(l+dl*spread,c,center+offset)
            }
        val normal = build(level,chroma,.45)
        if (mean(ColorMesh.inner(normal)).within(b)) return normal
        if (align) return ordinary(base,mode)
        // At the gamut edge, search the low-L* end of the band first.
        // Quantized channels change discretely. Keep the best attainable
        // chroma without crossing the lightness floor or rotating the hue.
        var best = normal
        var bestC = Double.NEGATIVE_INFINITY
        val amplitude = when (mode) { 1 -> .43; 2 -> .37; 3 -> .47; else -> .45 }
        for (step in 0..10) {
            val candidate = build(b.lowL+.35-step*.05,chroma+1.0,amplitude)
            val m = mean(ColorMesh.inner(candidate))
            if (m.within(b)) return candidate
            if (m.l in b.lowL..b.highL && m.c <= b.highC && m.c > bestC) {
                best = candidate
                bestC = m.c
            }
        }
        return best
    }

    // At a given HSV angle keep the source saturation until V reaches 1.
    // Above that boundary reduce S at V=1. This preserves hue on both legs.
    internal fun atLightness(hue: Double, saturation: Double, level: Double): Int {
        val h = ((hue % 360 + 360) % 360) / 60
        val target = ((level+16)/116).pow(3)
        fun rgb(path: Double): Int {
            val value = minOf(path,1.0)
            val s = saturation * minOf(1.0,2-path)
            fun channel(n: Int): Int {
                val k = (n+h)%6
                return (255 * value * (1-s*minOf(k,4-k,1.0).coerceAtLeast(0.0))).roundToInt()
            }
            return -0x1000000 or (channel(5) shl 16) or (channel(3) shl 8) or channel(1)
        }
        var low = 0.0
        var high = 2.0
        repeat(12) {
            val mid = (low+high)/2
            if (GroupColorPool.luminance(rgb(mid)) < target) low = mid else high = mid
        }
        return rgb((low+high)/2)
    }

    // Keep the existing fixed category indicator readable across every five-color
    // surface and transition. The extra Lab headroom accounts for RGB blending.
    private val fiveAnchorFloor by lazy {
        val y = DiscoveryCategory.entries.maxOf { GroupColorPool.luminance(DiscoveryPalette.accent(it,false)) }
        116.0 * (3.0 * (y + .05) - .05).pow(1.0/3.0) - 16.0 + 2.0
    }
    fun harmony(angles: List<Double>, saturation: List<Double>, source: List<Int>, mode: Int = 0): List<Int> {
        val levels = source.map { tone(it).l }
        val b = multi.band
        val target = (b.lowL+b.highL)/2 + when (mode) { 1 -> -.6; 2 -> .8; 3 -> -1.1; else -> 0.0 }
        var shift = target-levels.average()
        var scale = when (mode) { 1 -> 1.035; 2 -> .86; 3 -> 1.025; else -> 1.0 }
        var result = emptyList<Int>()
        repeat(12) {
            result = angles.indices.map { i ->
                atLightness(angles[i],(saturation[i]*scale).coerceAtMost(.96),(levels[i]+shift).coerceIn(fiveAnchorFloor,96.0))
            }
            val m = mean(ColorMesh.inner(result))
            if (m.within(b)) return result
            shift += (if (m.c < b.lowC+.6) b.lowL+.3 else target) - m.l
            scale = (scale*((b.lowC+b.highC)/2)/m.c).coerceIn(.2,3.0)
        }
        return result
    }
}
