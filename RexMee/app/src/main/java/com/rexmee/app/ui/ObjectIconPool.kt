package com.rexmee.app.ui

/** Presentation-only, independently allocated paired chromatic tones.
 * Pair indices and hue families remain stable across themes. Circle faces use the ordinary perceptual policy; glyphs are independently contrast-governed. */
internal object ObjectIconPool {
    data class Pairing(val circle: Int, val symbol: Int)
    private fun colors(vararg rgb: Long) = rgb.map { (0xff000000L or it).toInt() }
    private val lights = colors(0xffb3ae,0xffd088,0xf7e179,0xd9e981,0xb6e7b4,0x8de0d4,
        0x9dd9ff,0xb5c1ff,0xd9b7f7,0xf6b6dc,0xf9c6ac,0xd1d0ba)
    private val deeps = colors(0x80233d,0x874018,0x65500a,0x3f5914,0x146234,0x0a5c58,
        0x14507e,0x343a85,0x61308b,0x82245f,0x79492b,0x424b67)
    val size = lights.size * 2
    fun pair(index: Int, dark: Boolean): Pairing {
        val i = index % lights.size
        val pale = lights[i]
        val deep = deeps[(i + 5) % deeps.size]
        val circle = if (index < lights.size) pale else deep
        val symbol = if (index < lights.size) deep else pale
        return Pairing(PerceptualTone.ordinaryBase(circle,dark),PerceptualTone.symbol(symbol,dark))
    }
    private fun clear(a: Int, b: Int) = GroupColorPool.distance(a,b) >= GroupColorPool.MIN_DISTANCE
    private class Constraints(darkAllocation: Boolean) {
        private val actualPairSamples by lazy { listOf(false,true).associateWith { dark ->
            (0 until size).map { i -> PerceptualTone.sampled(PerceptualTone.allocationStops(pair(i,dark).circle,i,darkAllocation)) }
        } }
        private val actualCardSamples by lazy { listOf(false,true).associateWith { dark ->
            GroupColorPool.colors(dark).mapIndexed { i,c -> PerceptualTone.variants(c,i,darkAllocation) }
        } }
        val valid by lazy {
            Array(GroupColorPool.size) { card -> BooleanArray(size) { icon ->
                listOf(false,true).all { dark ->
                    val fill = GroupColorPool.colors(dark)[card]
                    val p = pair(icon,dark)
                    listOf(fill, GroupColorPool.variant(fill,.14), GroupColorPool.variant(fill,.27)).all { state ->
                        clear(state,p.circle) && clear(p.circle,p.symbol) &&
                            GroupColorPool.contrast(p.circle,p.symbol) >= 3.0
                    } && actualCardSamples.getValue(dark)[card].all {
                        PerceptualTone.separated(it,actualPairSamples.getValue(dark)[icon],GroupColorPool.MIN_DISTANCE)
                    }
                }
            } }
        }
        val adjacent by lazy {
            Array(size) { a -> BooleanArray(size) { b ->
                a != b && listOf(false,true).all { dark ->
                    val x = pair(a,dark); val y = pair(b,dark)
                    clear(x.circle,y.circle) && clear(x.symbol,y.symbol) &&
                        PerceptualTone.separated(actualPairSamples.getValue(dark)[a],
                            actualPairSamples.getValue(dark)[b],GroupColorPool.MIN_DISTANCE)
                }
            } }
        }
        // Use less flexible circles first when assigning a new identity. This
        // leaves more compatible choices for the tail of a paginated block.
        val flexibility by lazy {
            IntArray(size) { icon -> valid.count { it[icon] } + adjacent[icon].count { it } }
        }
    }
    private val lightConstraints by lazy { Constraints(false) }
    private val darkConstraints by lazy { Constraints(true) }
    private fun constraints(dark: Boolean) = if (dark) darkConstraints else lightConstraints
    fun compatibleWithCard(card: Int, icon: Int, dark: Boolean = false) = constraints(dark).valid[card][icon]
    fun compatibleNeighbors(a: Int, b: Int, dark: Boolean = false) = constraints(dark).adjacent[a][b]
    fun initial(card: Int, identity: Long, dark: Boolean) =
        (0 until size).filter { compatibleWithCard(card,it,dark) }.minBy { GroupColorPool.hash("object:$identity:$it") }

    data class Item(val key: GroupColorPool.Key, val card: Int)
    /** Same stable preference/reservation model as grouped rows: do not shuffle
     * surviving icons for pagination; repair only color constraints. The icon
     * assignment never feeds back into the existing card color allocator. */
    fun assign(items: List<Item>, previous: Map<GroupColorPool.Key, Int>, dark: Boolean = false): List<Int> {
        if (items.isEmpty()) return emptyList()
        val graph = constraints(dark)
        val valid = graph.valid
        val adjacent = graph.adjacent
        val result = IntArray(items.size) { -1 }
        val last = IntArray(size) { -size }
        for (start in items.indices step size) {
            val end = minOf(start + size,items.size)
            val used = BooleanArray(size)
            val reserved = items.subList(start,end).mapNotNull { previous[it.key] }.toSet()
            var attempts = 0
            fun solve(i: Int): Boolean {
                if (i == end) return true
                if (++attempts > 4096) return false
                val item = items[i]
                val prior = previous[item.key]
                val before = result.getOrNull(i-1) ?: -1
                val next = items.getOrNull(i+1)?.let { previous[it.key] }
                val options = (0 until size).filter { c ->
                    !used[c] && valid[item.card][c] && (before < 0 || adjacent[before][c])
                }.sortedWith(compareBy<Int>(
                    { if (start > 0 && i-last[it] < size/2) 1 else 0 },
                    { if (it == prior) 0 else 1 },
                    { if (next == null || adjacent[it][next]) 0 else 1 },
                    { if (it in reserved && it != prior) 1 else 0 },
                    { if (start > 0) last[it] else 0 },
                    { if (dark) 0 else graph.flexibility[it] },
                    { GroupColorPool.hash("object:${item.key.identity}:$it") }
                ))
                for (c in options) {
                    result[i] = c; used[c] = true
                    // A complete block must place every remaining circle.
                    // Prune impossible tails before spending the search budget
                    // on permutations of the same unplaceable colors.
                    val stranded = end-start == size && end-i <= 8 && used.indices.any { icon ->
                        !used[icon] && (i+1 until end).none { row -> valid[items[row].card][icon] }
                    }
                    if (!stranded && solve(i+1)) return true
                    used[c] = false
                }
                return false
            }
            if (solve(start)) {
                for (i in start until end) last[result[i]] = i
            } else {
                // A sparse screen can have repeated card identities even
                // within the icon allocation block (non-icon rows consume card
                // colors too). If a full permutation is impossible, exhaust
                // all compatible unused colors before least-recent reuse.
                used.fill(false)
                for (i in start until end) {
                    val item = items[i]
                    val before = result.getOrNull(i-1) ?: -1
                    val candidates = (0 until size).filter {
                        valid[item.card][it] && (before < 0 || adjacent[before][it])
                    }
                    val c = candidates.minWith(compareBy<Int>(
                        { if (used[it]) 1 else 0 },
                        { if (it == previous[item.key] && i-last[it] >= size/2) 0 else 1 },
                        { last[it] },
                        { GroupColorPool.hash("object:${item.key.identity}:$it") }
                    ))
                    result[i] = c; used[c] = true; last[c] = i
                }
            }
        }
        return result.toList()
    }
}
