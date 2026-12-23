package com.rexmee.app.ui

import android.graphics.Color
import com.rexmee.app.core.DiscoveryCategory
import kotlin.math.roundToInt

/** Stable, coordinated category identities. These fields use exactly the
 * same five-point Diffusion raster and destination drawing as every page. */
internal object DiscoveryPalette {
    fun categoryBase(category: DiscoveryCategory): Int = when (category) {
        DiscoveryCategory.TRENDING -> 0xFFCD5A13.toInt()
        DiscoveryCategory.MOVIES -> 0xFF1A76D8.toInt()
        DiscoveryCategory.SERIES -> 0xFF943FD0.toInt()
        DiscoveryCategory.TOP_RATED -> 0xFF0C8B65.toInt()
    }

    private fun hue(category: DiscoveryCategory): Float =
        FloatArray(3).also { Color.colorToHSV(categoryBase(category),it) }[0]

    fun categoryBadge(category: DiscoveryCategory): Diffusion.Field {
        val base = categoryBase(category)
        val hsv = FloatArray(3).also { Color.colorToHSV(base,it) }
        val hueOffsets = floatArrayOf(-5f, 2f, 5f, -2f, 0f)
        val values = floatArrayOf(.08f,-.06f,.045f,-.10f,0f)
        val anchors = hueOffsets.indices.map { i -> Color.HSVToColor(floatArrayOf(
            (hsv[0]+hueOffsets[i]+360f)%360f, hsv[1], (hsv[2]+values[i]).coerceIn(.3f,.99f))) }
        return Diffusion.fixedBadge(anchors, 200 + category.ordinal)
    }

    /** Same warm orange/gold identity in every poster and theme. */
    fun ratingBadge(): Diffusion.Field = Diffusion.fixedBadge(listOf(
        0xFFDF9508.toInt(), 0xFFB74810.toInt(), 0xFFD67E0D.toInt(),
        0xFFBB5810.toInt(), 0xFFCC6D0A.toInt()),210)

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

    /** Darker or lighter same-hue underline as appropriate;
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
