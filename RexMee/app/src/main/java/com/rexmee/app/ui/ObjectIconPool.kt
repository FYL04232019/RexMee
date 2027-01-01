package com.rexmee.app.ui

/** The card allocator owns identity. A disk and its glyph are functions of
 * that slot, never another draw from a second color pool. */
internal object ObjectIconPool {
    data class Pairing(val stops: List<Int>, val symbol: Int) {
        val circle get() = stops.last()
    }

    private val light by lazy { build(false) }
    private val dark by lazy { build(true) }
    private fun build(night: Boolean) = GroupColorPool.colors(night).mapIndexed { index, base ->
        val card = PerceptualTone.ordinaryStops(base,index)
        val hue = PerceptualTone.tone(card.last()).h
        val level = if (night) 50.0 else 65.0
        val stops = LightDecoration.labOffsets.mapIndexed { i, offset ->
            val variation = when (i) { 0,2 -> -1; 1,3 -> 1; else -> 0 }
            PerceptualTone.color(level + variation * 5.0, 50.0, hue + offset)
        }
        Pairing(stops, PerceptualTone.color(if (night) 95.0 else 25.0, 50.0, hue))
    }
    fun pair(index: Int, dark: Boolean) = (if (dark) this.dark else light)[index]
}
