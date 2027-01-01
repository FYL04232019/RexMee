package com.rexmee.app.ui

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class ObjectIconPoolTest {
    private fun hueError(a: Int, b: Int) =
        abs((PerceptualTone.tone(a).h - PerceptualTone.tone(b).h + 540) % 360 - 180)

    @Test fun allCardStatesOwnTheirDiskGlyphAndText() {
        for (dark in listOf(false,true)) {
            val pool = GroupColorPool.colors(dark)
            val pairs = pool.indices.map { ObjectIconPool.pair(it,dark) }
            assertEquals(24,pairs.map { it.circle }.distinct().size)
            var minimum = 200.0
            var error = 0.0
            for ((i,pair) in pairs.withIndex()) {
                val disk = PerceptualTone.sampled(pair.stops)
                for (j in 0 until i) if (GroupColorPool.compatible(i,j,dark)) {
                    assertTrue(PerceptualTone.separated(disk,PerceptualTone.sampled(pairs[j].stops),22.0))
                }
                for (amount in listOf(0.0,.14,.27)) {
                    val fill = GroupColorPool.variant(pool[i],amount)
                    val center = PerceptualTone.ordinaryStops(fill,i).last()
                    val text = PerceptualTone.cardInk(fill)
                    for (ink in listOf(pair.circle,pair.symbol,text)) {
                        assertEquals(255,ink ushr 24)
                        assertTrue(PerceptualTone.tone(ink).c >= 5)
                        error = maxOf(error,hueError(ink,center))
                    }
                    assertTrue(PerceptualTone.tone(text).l in if (dark) 85.0..96.0 else 24.0..35.0)
                }
                for (state in PerceptualTone.variants(pool[i],i)) {
                    for (k in disk.indices) {
                        val d = kotlin.math.sqrt((0..2).sumOf { j ->
                            val x = state[k][j] - disk[k][j]
                            x*x
                        })
                        minimum = minOf(minimum,d)
                    }
                }
            }
            println("DiscoveryLayout v2.38 dark=$dark diskDelta=$minimum maxHueError=$error")
            assertTrue("disk delta $minimum",minimum >= 5)
            assertTrue("hue $error",error <= 10)
        }
    }

    @Test fun derivedPairsFollowCardAllocationThroughPaginationAndReorder() {
        for (dark in listOf(false,true)) {
            val keys = (0..71).map { GroupColorPool.Key(141,GroupColorPool.hash("fixture:$it")) }
            val initial = GroupColorPool.assign(keys.take(18),darkTheme=dark)
            val cards = GroupColorPool.assign(keys,keys.zip(initial).toMap(),dark)
            val reordered = GroupColorPool.assign(keys.reversed(),keys.zip(cards).toMap(),dark)
            fun verify(slots: List<Int>) {
                slots.map { ObjectIconPool.pair(it,dark) }.chunked(24).forEach {
                    assertEquals(it.size,it.distinct().size)
                }
                slots.zipWithNext().forEach { (a,b) -> assertTrue(GroupColorPool.compatible(a,b,dark)) }
            }
            assertEquals(initial,cards.take(initial.size))
            verify(cards)
            verify(reordered)
        }
    }
}
