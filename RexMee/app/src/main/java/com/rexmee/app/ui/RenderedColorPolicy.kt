package com.rexmee.app.ui

import android.graphics.Color
import android.util.LruCache
import kotlin.math.*

/** Caps are measured on the actual 72x72 composited sRGB field, not its anchors.
 * A point-tree bounding box gives an exact diameter with pruning, including all
 * quantized pixels. Neither page roles nor fixed semantics change mesh weights. */
internal object RenderedColorPolicy {
    const val PAGE_ALPHA = 80
    const val PAGE_MAX_DISTANCE = 50.0
    const val SEMANTIC_MAX_DISTANCE = 15.0
    const val SEMANTIC_HUE_SPAN = 15.0
    val semanticBand = PerceptualTone.Band(75.0,80.0,35.0,50.0)
    private data class Node(val points: List<DoubleArray>,val lo: DoubleArray,val hi: DoubleArray,
                            val left: Node?=null,val right: Node?=null)
    private fun node(p: List<DoubleArray>): Node {
        val lo=DoubleArray(3){i->p.minOf{it[i]}}
        val hi=DoubleArray(3){i->p.maxOf{it[i]}}
        if(p.size<=24) return Node(p,lo,hi)
        val axis=(0..2).maxBy{hi[it]-lo[it]}
        val sorted=p.sortedBy{it[axis]}
        val m=sorted.size/2
        return Node(emptyList(),lo,hi,node(sorted.subList(0,m)),node(sorted.subList(m,sorted.size)))
    }
    private fun upper(a:Node,b:Node): Double = (0..2).sumOf{ i ->
        max(abs(a.lo[i]-b.hi[i]),abs(a.hi[i]-b.lo[i])).pow(2)
    }
    fun diameter(pixels:IntArray):Double{
        val p=pixels.distinct().map(GroupColorPool::lab)
        if(p.size<=1)return 0.0
        val top=node(p)
        var best=0.0
        fun visit(a:Node,b:Node){
            if(upper(a,b)<=best)return
            if(a.left==null && b.left==null){
                for(x in a.points)for(y in b.points){
                    val l=x[0]-y[0];val m=x[1]-y[1];val n=x[2]-y[2]
                    best=max(best,l*l+m*m+n*n)
                }
            }else{
                val splitA=a.left!=null && (b.left==null || upper(a,a)>=upper(b,b))
                val u=if(splitA) a.left!! to b else a to b.left!!
                val v=if(splitA) a.right!! to b else a to b.right!!
                if(upper(u.first,u.second)>=upper(v.first,v.second)){visit(u.first,u.second);visit(v.first,v.second)}
                else {visit(v.first,v.second);visit(u.first,u.second)}
            }
        }
        visit(top,top);return sqrt(best)
    }
    private val pages=LruCache<List<Int>,IntArray>(64)
    private val BACKING by lazy { RexMeeColors.forDark(false).background }
    private fun channel(c:Int,s:Int)=c shr s and 255
    private fun composite(c:Int):Int {
        fun ch(s:Int)=(channel(c,s)*PAGE_ALPHA+channel(BACKING,s)*(100-PAGE_ALPHA)+50)/100
        return Color.rgb(ch(16),ch(8),ch(0))
    }
    /** A flattened opaque result is intentional: the backing is the existing
     * light theme background, not another page or a window-dependent layer. */
    fun page(stops:List<Int>):IntArray{
        pages.get(stops)?.let{return it.clone()}
        val original=ColorMesh.pixels(stops).map(::composite).toIntArray()
        val d=diameter(original)
        if(d<=PAGE_MAX_DISTANCE)return original.also{pages.put(stops,it.clone())}
        val labs=original.map(GroupColorPool::lab)
        val center=DoubleArray(3){i->labs.map{it[i]}.average()}
        var ratio=(PAGE_MAX_DISTANCE-.5)/d
        var result=original
        repeat(30){
            result=labs.map{p->
                val l=center[0]+ratio*(p[0]-center[0]);val a=center[1]+ratio*(p[1]-center[1]);val b=center[2]+ratio*(p[2]-center[2])
                val c=PerceptualTone.color(l,hypot(a,b),(Math.toDegrees(atan2(b,a))+360)%360)
                // Retain channels attainable by 80% alpha against the backing.
                fun ch(s:Int)=channel(c,s).coerceIn(composite(0) shr s and 255,composite(-1) shr s and 255)
                Color.rgb(ch(16),ch(8),ch(0))
            }.toIntArray()
            if(diameter(result)<=PAGE_MAX_DISTANCE)return result.also{pages.put(stops,it.clone())}
            ratio*=.985
        }
        error("Page color diameter could not be constrained")
    }

    private val offsets = doubleArrayOf(-.5, .25, .5, -.25, 0.0)

    // Solve saturation on the same HSV ray, including the V=1 gamut boundary.
    private fun anchor(h: Double, level: Double, goal: Double): Int {
        var lo = 0.0
        var hi = 1.0
        repeat(14) {
            val s = (lo + hi) / 2
            if (PerceptualTone.tone(LightDecoration.atLightness(h, s, level)).c < goal) lo = s else hi = s
        }
        return LightDecoration.atLightness(h, (lo + hi) / 2, level)
    }

    private data class ButtonPolicy(val hue: Double, val band: PerceptualTone.Band, val maxDistance: Double) {
        init {
            require(listOf(hue, band.lowL, band.highL, band.lowC, band.highC, maxDistance, BUTTON_SPAN)
                .all { it % STEP == 0.0 })
        }
    }
    private const val STEP = 5.0
    private const val BUTTON_SPAN = 10.0
    private val secondary = ButtonPolicy(210.0, PerceptualTone.Band(80.0, 85.0, 5.0, 10.0), 10.0)
    private val stop = ButtonPolicy(25.0, PerceptualTone.Band(75.0, 80.0, 40.0, 50.0), 15.0)
    private val lightOffsets = doubleArrayOf(.6, 1.0, -1.4, -.8, 0.0)
    private val chromaOffsets = doubleArrayOf(0.0, -1.5, 1.5, .8, 0.0)
    private val buttons = java.util.concurrent.ConcurrentHashMap<Pair<ActionRole, Int>, List<Int>>()

    fun button(role: ActionRole, mode: Int = 0): List<Int> = buttons.computeIfAbsent(role to mode) {
        val policy = when (role) {
            ActionRole.SECONDARY -> secondary
            ActionRole.STOP -> stop
            else -> error("No separate button band for $role")
        }
        val b = policy.band
        val light = (b.lowL + b.highL) / 2 + when (mode) { 1 -> .4; 2 -> .8; 3 -> -.3; else -> 0.0 }
        val chroma = b.highC - STEP / 2 + when (mode) { 1 -> .4; 2 -> -.6; 3 -> .5; else -> 0.0 }
        // Keep hue and state fixed. Contract only the modulation if sRGB rounding
        // pushes a texel out of band. Never substitute a different identity.
        for (step in 0..10) {
            val scale = 1.0 - step * .1
            val stops = offsets.indices.map { i ->
                val h = policy.hue + offsets[i] * BUTTON_SPAN
                var l = light + lightOffsets[i] * scale
                val target = chroma + chromaOffsets[i] * scale
                // At V=1, reducing saturation alone pulls the warm edge towards
                // danger red. Recover the band's midpoint first, on the same ray.
                val floor = min(target, (b.lowC + b.highC) / 2)
                fun capacity() = PerceptualTone.tone(LightDecoration.atLightness(h, 1.0, l)).c
                while (capacity() < floor && l > b.lowL + .5) l = max(b.lowL + .5, l - .2)
                anchor(h, l, min(target, capacity()))
            }
            val pixels = ColorMesh.pixels(stops)
            if (pixels.distinct().all { c ->
                    val t = PerceptualTone.tone(c)
                    t.l in b.lowL..b.highL && t.c in b.lowC..b.highC
                } && diameter(pixels) <= policy.maxDistance) return@computeIfAbsent stops
        }
        error("Button out of range: $role state $mode")
    }

    private val semanticFields=java.util.concurrent.ConcurrentHashMap<Long,List<Int>>()
    fun semantic(base:Int,mode:Int=0):List<Int> = semanticFields.computeIfAbsent((base.toLong() shl 2) or mode.toLong()){
        val hue=FloatArray(3).also{Color.colorToHSV(base,it)}[0].toDouble()
        val levels=doubleArrayOf(77.4,77.8,75.4,76.0,76.8)
        val chroma=doubleArrayOf(42.0,39.0,44.0,43.0,42.0)
        val dl=when(mode){1->.4;2->.8;3->-.3;else->0.0}
        val dc=when(mode){1->.6;2->-2.0;3->1.0;else->0.0}
        var angleScale=1.0
        repeat(12){
            val stops=offsets.indices.map{i->
                val h=hue+offsets[i]*SEMANTIC_HUE_SPAN*angleScale
                var level=(levels[i]+dl).coerceIn(75.5,79.5)
                val target=(chroma[i]+dc).coerceIn(36.5,49.0)
                fun maxC(l:Double)=PerceptualTone.tone(LightDecoration.atLightness(h,1.0,l)).c
                while(maxC(level)<36.5 && level>75.5)level=max(75.5,level-.2)
                anchor(h, level, min(target, maxC(level)))
            }
            val px=ColorMesh.pixels(stops);val tones=px.map(PerceptualTone::tone)
            if(diameter(px)<=SEMANTIC_MAX_DISTANCE && tones.all{it.l in semanticBand.lowL..semanticBand.highL && it.c in semanticBand.lowC..semanticBand.highC})return@computeIfAbsent stops
            angleScale*=.85
        }
        error("Semantic fill out of range: ${base.toUInt().toString(16)} state $mode")
    }
}
