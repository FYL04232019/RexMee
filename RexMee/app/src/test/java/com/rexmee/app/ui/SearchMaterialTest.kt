package com.rexmee.app.ui

import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SearchMaterialTest {
    @Test fun cardLightnessConvergesWithoutChangingAnyInputOrAllocationEdge() {
        val pool = GroupColorPool.colors(false)
        val band = LightDecoration.single.band
        val midpoint = (band.lowL + band.highL) / 2
        var before = 0.0
        var after = 0.0
        var changed = 0
        val variants = pool.mapIndexed { i,base ->
            val disk = PerceptualTone.sampled(ObjectIconPool.pair(i,false).stops)
            listOf(0.0,.14,.27).flatMap { amount ->
                val fill = GroupColorPool.variant(base,amount)
                val input = Diffusion.ordinary(fill,i,preserveInk=true)
                val face = Diffusion.ordinary(fill,i)
                (0..3).flatMap { mode ->
                    val old = input.state(mode)
                    val now = face.state(mode)
                    assertEquals(LightDecoration.ordinary(fill,mode),old.stops)
                    assertTrue(now.toneMean().within(band))
                    if (now.stops != old.stops) changed++
                    if (amount == 0.0 && mode == 0) {
                        before += abs(old.toneMean().l - midpoint)
                        after += abs(now.toneMean().l - midpoint)
                    }
                    val samples = PerceptualTone.sampled(now.stops)
                    assertTrue(PerceptualTone.separated(samples,disk,5.0))
                    listOf(PerceptualTone.sampled(old.stops),samples)
                }
            }
        }
        var minimum = 200.0
        for (i in pool.indices) for (j in 0 until i) if (GroupColorPool.compatible(i,j,false)) {
            for (a in variants[i]) for (b in variants[j]) for (k in a.indices) {
                val d = sqrt((0..2).sumOf { n ->
                    val x = a[k][n] - b[k][n]
                    x*x
                })
                minimum = minOf(d,minimum)
            }
        }
        println("DiscoveryLayout search material deviation=${before/pool.size}->${after/pool.size} changed=$changed mixedMin=$minimum")
        assertTrue(changed > 0 && after < before)
        assertTrue(minimum >= 22.0)
    }
}
