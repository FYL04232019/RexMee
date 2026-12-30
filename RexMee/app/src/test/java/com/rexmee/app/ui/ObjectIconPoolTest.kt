package com.rexmee.app.ui

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ObjectIconPoolTest {
    @Test fun actualOpaquePairsAreChromaticReadableAndDiverse() {
        for (dark in listOf(false,true)) {
            val pairs = (0 until ObjectIconPool.size).map { ObjectIconPool.pair(it,dark) }
            assertEquals(24,pairs.map { it.circle }.distinct().size)
            assertEquals(24,pairs.map { it.symbol }.distinct().size)
            for ((circle,symbol) in pairs) {
                for (color in listOf(circle,symbol)) {
                    assertEquals(255,color ushr 24)
                    val channels = listOf((color ushr 16) and 255,(color ushr 8) and 255,color and 255)
                    assertTrue(channels.maxOrNull()!! - channels.minOrNull()!! >= 20)
                }
                assertTrue(GroupColorPool.contrast(circle,symbol) >= 3)
                assertTrue(GroupColorPool.distance(circle,symbol) >= GroupColorPool.MIN_DISTANCE)
            }
            for (card in 0 until GroupColorPool.size)
                assertTrue((0 until ObjectIconPool.size).count { ObjectIconPool.compatibleWithCard(card,it,dark) } >= 16)
        }
    }

    @Test fun paginationAndReorderKeepUniqueAdjacentPairsWithoutChangingCards() {
        val random = Random(141)
        for (dark in listOf(false,true)) repeat(200) {
            val ids = (0 until 72).map { GroupColorPool.Key(141,GroupColorPool.hash("fixture:$it")) }
            val cards = GroupColorPool.assign(ids,darkTheme=dark)
            val items = ids.mapIndexed { i,key -> ObjectIconPool.Item(key,cards[i]) }
            val first = ObjectIconPool.assign(items.take(18),emptyMap(),dark)
            val prior = items.take(18).map { it.key }.zip(first).toMap()
            val all = ObjectIconPool.assign(items,prior,dark)
            assertEquals(first,all.take(18))
            fun verify(input: List<ObjectIconPool.Item>, output: List<Int>) {
                output.chunked(ObjectIconPool.size).forEach { assertEquals(it.size,it.distinct().size) }
                output.zipWithNext().forEach { (a,b) -> assertTrue(ObjectIconPool.compatibleNeighbors(a,b,dark)) }
                input.zip(output).forEach { (item,icon) -> assertTrue(ObjectIconPool.compatibleWithCard(item.card,icon,dark)) }
            }
            verify(items,all)
            val saved = ids.zip(all).toMap()
            assertEquals(all,ObjectIconPool.assign(items,saved,dark))
            val moved = items.take(24).shuffled(random)
            verify(moved,ObjectIconPool.assign(moved,saved,dark))
        }
    }
}
