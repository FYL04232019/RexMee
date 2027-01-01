package com.rexmee.app.ui

/** Foreground only: no surface, role assignment, state or layout mutation.
 * Source hue remains stable. Design targets use five-unit steps; gamut
 * mapping and the measured contrast boundary retain their calculation precision. */
internal object ForegroundTone {
    fun resolve(base: Int, lightInk: Boolean, targetChroma: Int = 45,
                minimum: Double = 4.5, contrast: (Int) -> Double): Int {
        val hue = PerceptualTone.tone(base).h
        val levels = if (lightInk) (85..95 step 5).toList() else (35 downTo 5 step 5).toList()
        var best: Int? = null
        var bestChroma = -1.0
        fun consider(level: Double, c: Double): Int? {
            val ink = PerceptualTone.color(level,c,hue)
            if (contrast(ink) < minimum) return null
            val chroma = PerceptualTone.tone(ink).c
            if (chroma > bestChroma) { best = ink; bestChroma = chroma }
            return ink.takeIf { chroma >= minOf(15,targetChroma) - .5 }
        }
        for (l in levels) for (c in targetChroma downTo 5 step 5)
            consider(l.toDouble(),c.toDouble())?.let { return it }
        // Legacy dark semantic faces approach the white contrast pole.
        // Search the actual gamut/contrast boundary, rather than changing
        // the approved backdrops or forcing an unvalidated white foreground.
        // These are measured solver positions, not adjustable design tokens.
        if (lightInk) for (c in targetChroma downTo 5 step 5) {
            var low = 95.0
            var high = 98.0
            // Retain the maximum achievable chroma at the measured boundary.
            // Test the quantized endpoints as well as the solved lightness.
            repeat(16) {
                val mid = (low+high)/2
                if (contrast(PerceptualTone.color(mid,c.toDouble(),hue)) >= minimum) high=mid else low=mid
            }
            for (l in listOf(high,high+.02,high+.05,98.0)) consider(l.coerceAtMost(98.0),c.toDouble())
        }
        return best ?: error("No readable foreground in surface hue family: base=$base minimum=$minimum")
    }
}
