package com.rexmee.app.ui

import kotlin.math.*

/** v2.2 decoration only. Paired indices preserve hue identity across themes.
 * No Android, business, storage or network dependency. CIE76 in D65 Lab is
 * evaluated for both themes, including normal/selected/disabled variants. */
internal object GroupColorPool {
    private val light = intArrayOf(
        0xffb5283e.toInt(), 0xffe85845.toInt(), 0xff91314b.toInt(),
        0xffbd520c.toInt(), 0xffef9137.toInt(), 0xff8e542c.toInt(),
        0xffe5bd32.toInt(), 0xffa58c17.toInt(), 0xffa8bc42.toInt(),
        0xff577d25.toInt(), 0xff298743.toInt(), 0xff55b86d.toInt(),
        0xff008273.toInt(), 0xff52c5b8.toInt(), 0xff126e90.toInt(),
        0xff449fd2.toInt(), 0xff245aa6.toInt(), 0xff33428f.toInt(),
        0xff7041cc.toInt(), 0xff9866bb.toInt(), 0xff9e357e.toInt(),
        0xffeb87b5.toInt(), 0xffb63c6b.toInt(), 0xff6b3c73.toInt()
    )
    private val dark = intArrayOf(
        0xffc43c4e.toInt(), 0xffe46d58.toInt(), 0xffa23955.toInt(),
        0xffc56824.toInt(), 0xffeca34f.toInt(), 0xffa76b40.toInt(),
        0xffe1be45.toInt(), 0xffab901e.toInt(), 0xffa9b94b.toInt(),
        0xff628932.toInt(), 0xff33954f.toInt(), 0xff69bb77.toInt(),
        0xff159386.toInt(), 0xff65c6ba.toInt(), 0xff237a9e.toInt(),
        0xff5ea8d3.toInt(), 0xff336bb5.toInt(), 0xff49549f.toInt(),
        0xff8555d2.toInt(), 0xffa578c4.toInt(), 0xffac448b.toInt(),
        0xffe88fba.toInt(), 0xffc24b78.toInt(), 0xff805189.toInt()
    )
    const val MIN_DISTANCE = 22.0
    val size: Int get() = light.size
    private val lightTone by lazy { light.map { PerceptualTone.ordinaryBase(it,false) }.toIntArray() }
    private val darkTone by lazy { dark.map { PerceptualTone.ordinaryBase(it,true) }.toIntArray() }
    fun colors(darkTheme: Boolean) = (if (darkTheme) darkTone else lightTone).copyOf()
    private fun channel(c: Int, shift: Int) = (c ushr shift) and 255
    private fun linear(c: Int, shift: Int): Double {
        val x = channel(c, shift) / 255.0
        return if (x <= .04045) x / 12.92 else ((x + .055) / 1.055).pow(2.4)
    }
    fun luminance(c: Int) = .2126 * linear(c,16) + .7152 * linear(c,8) + .0722 * linear(c,0)
    fun contrast(a: Int, b: Int): Double {
        val x = luminance(a); val y = luminance(b)
        return (max(x,y) + .05) / (min(x,y) + .05)
    }
    fun ink(fill: Int): Int = if (contrast(fill, -1) >= contrast(fill, 0xff000000.toInt())) -1 else 0xff000000.toInt()
    /** Stable same-hue perceptual state variation, without endpoint mixing. */
    fun variant(fill: Int, amount: Double): Int = PerceptualTone.variant(fill,amount)
    internal fun lab(c: Int): DoubleArray {
        val r = linear(c,16); val g = linear(c,8); val b = linear(c,0)
        fun f(v: Double) = if (v > .008856) v.pow(1.0/3) else 7.787 * v + 16.0/116
        val x = f((.4124564*r + .3575761*g + .1804375*b)/.95047)
        val y = f(.2126729*r + .7151522*g + .0721750*b)
        val z = f((.0193339*r + .1191920*g + .9503041*b)/1.08883)
        return doubleArrayOf(116*y-16, 500*(x-y), 200*(y-z))
    }
    fun distance(a: Int, b: Int): Double {
        val x = lab(a); val y = lab(b)
        return sqrt(x.indices.sumOf { (x[it]-y[it]).pow(2) })
    }
    private val lightPairs by lazy { pairs(false) }
    private val darkPairs by lazy { pairs(true) }
    private fun pairs(darkAllocation: Boolean): Array<BooleanArray> {
        val themes = listOf(lightTone,darkTone)
        val samples = themes.map { pool -> pool.mapIndexed { i, c -> PerceptualTone.variants(c,i,darkAllocation) } }
        return Array(size) { a -> BooleanArray(size) { b ->
            a != b && themes.indices.all { theme ->
                val pool = themes[theme]
                // Retain base and state identity constraints, and also check
                // corresponding visible regions of the actual interpolated field.
                val av = listOf(pool[a], variant(pool[a], .14), variant(pool[a], .27))
                val bv = listOf(pool[b], variant(pool[b], .14), variant(pool[b], .27))
                av.all { x -> bv.all { y -> distance(x,y) >= MIN_DISTANCE } } &&
                    samples[theme][a].all { x -> samples[theme][b].all { y ->
                        PerceptualTone.separated(x,y,MIN_DISTANCE)
                    } }
            }
        } }
    }
    fun compatible(a: Int, b: Int, darkTheme: Boolean = false) =
        (if (darkTheme) darkPairs else lightPairs)[a][b]

    // FNV-1a, stable across render/lifecycle and independent of position.
    fun hash(value: String): Long {
        var h = -3750763034362895579L
        value.forEach { h = (h xor it.code.toLong()) * 1099511628211L }
        return h
    }
    data class Key(val scope: Long, val identity: Long)
    fun preferred(id: Long) = Math.floorMod(id, size.toLong()).toInt()

    /** Reserve compatible identities for upcoming actions. A run longer than
     * the eligible subset cycles least recently used colors, never adjacent ones. */
    fun assignConstrained(keys: List<Key>, prior: Map<Key,Int>, blue: List<Boolean>, darkTheme: Boolean = false,
                          fits: (Int,Int) -> Boolean): List<Int> {
        val last = IntArray(size) { -size }
        var before = -1
        return keys.mapIndexed { i,key ->
            val eligible = (0 until size).filter { slot ->
                (!blue[i] || fits(i,slot)) && (before < 0 || compatible(before,slot,darkTheme))
            }
            val next = (i+1 until min(keys.size,i+size)).firstOrNull { blue[it] }
            val preferred = prior[key] ?: preferred(key.identity)
            val slot = eligible.minWith(compareBy<Int>(
                { if (i-last[it] >= size) 0 else 1 },
                { if (i-last[it] < size) last[it] else 0 },
                { if (!blue[i] && next != null && fits(next,it)) 1 else 0 },
                { if (it == preferred) 0 else 1 },
                { hash("${key.scope}:${key.identity}:$it") }
            ))
            last[slot] = i
            before = slot
            slot
        }
    }

    /** A bounded palette permutation per block. Prefer previously assigned
     * identities, reserve the other surviving items' colors, and backtrack
     * only when the final unused colors cannot satisfy adjacent constraints.
     * Across blocks use least-recently used colors first (unless a safe prior
     * identity is available); never reset the adjacency constraint. */
    fun assign(keys: List<Key>, previous: Map<Key, Int> = emptyMap(), darkTheme: Boolean = false): List<Int> {
        val result = IntArray(keys.size) { -1 }
        val last = IntArray(size) { -size }
        for (start in keys.indices step size) {
            val end = min(start + size, keys.size)
            val reserved = keys.subList(start, end).mapNotNull { previous[it] }.toSet()
            val used = BooleanArray(size)
            fun solve(i: Int): Boolean {
                if (i == end) return true
                val key = keys[i]
                val preferred = preferred(key.identity)
                val prior = previous[key]
                val nextPrior = keys.getOrNull(i+1)?.let { previous[it] }
                val before = if (i == 0) -1 else result[i-1]
                val candidates = (0 until size).filter { c ->
                    !used[c] && (before < 0 || compatible(before, c,darkTheme))
                }.sortedWith(compareBy<Int>(
                    { if (start > 0 && i-last[it] < size/2) 1 else 0 },
                    { if (it == prior) 0 else 1 },
                    { if (nextPrior == null || compatible(it, nextPrior,darkTheme)) 0 else 1 },
                    { if (it in reserved && it != prior) 1 else 0 },
                    { if (start > 0) last[it] else 0 },
                    { if (it == preferred) 0 else 1 },
                    { hash("${key.scope}:${key.identity}:$it") }
                ))
                for (c in candidates) {
                    result[i] = c; used[c] = true
                    if (solve(i+1)) return true
                    used[c] = false
                }
                return false
            }
            check(solve(start)) { "Group color pool has no compatible permutation" }
            for (i in start until end) last[result[i]] = i
        }
        return result.toList()
    }
}
