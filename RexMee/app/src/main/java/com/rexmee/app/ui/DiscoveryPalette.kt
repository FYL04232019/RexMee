package com.rexmee.app.ui

import android.graphics.Color
import com.rexmee.app.core.DiscoveryCategory
import kotlin.math.roundToInt

/** Stable, coordinated category identities. These fields use exactly the
 * same five-point Diffusion raster and destination drawing as every page. */
internal object DiscoveryPalette {
    private fun hue(category: DiscoveryCategory) = when (category) {
        DiscoveryCategory.TRENDING -> 206f
        DiscoveryCategory.MOVIES -> 153f
        DiscoveryCategory.SERIES -> 272f
        DiscoveryCategory.TOP_RATED -> 35f
    }

    fun field(category: DiscoveryCategory, dark: Boolean): Diffusion.Field {
        val base = hue(category)
        val shifts = floatArrayOf(-18f, 11f, -26f, 20f, 2f)
        val saturation = floatArrayOf(.29f, .23f, .34f, .25f, .27f)
        val values = floatArrayOf(.90f, .92f, .87f, .94f, .91f)
        val stops = shifts.indices.map { i ->
            Color.HSVToColor(floatArrayOf((base+shifts[i]+360f)%360f,
                saturation[i] + if (dark) .14f else 0f,
                if (dark) values[i] - .54f else values[i]))
        }
        return Diffusion.Field(stops, if (dark) Color.WHITE else Color.BLACK,
            100 + category.ordinal, multi = true)
    }

    /** Darker or lighter same-hue selected chip/underline as appropriate;
     * retain high contrast against the page even during category interpolation. */
    fun accent(category: DiscoveryCategory, dark: Boolean): Int =
        Color.HSVToColor(floatArrayOf(hue(category),
            if (dark) .23f else .73f, if (dark) .94f else .42f))

    fun blendColor(from: Int, to: Int, fraction: Float): Int {
        fun component(shift: Int) =
            (((from shr shift) and 255) * (1f-fraction) + ((to shr shift) and 255) * fraction).roundToInt()
        return Color.rgb(component(16), component(8), component(0))
    }

    fun blend(from: Diffusion.Field, to: Diffusion.Field, fraction: Float): Diffusion.Field {
        if (fraction <= 0f) return from
        if (fraction >= 1f) return to
        return to.copy(stops = from.stops.zip(to.stops).map { (a,b) -> blendColor(a,b,fraction) })
    }
}
