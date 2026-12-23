package com.rexmee.app.ui

/** Semantic destinations, not navigation order, title strings, account IDs or
 * folder data. A directory hierarchy within one browser is the same page
 * context; its search results are a separate context. Dialogs have no page ID. */
internal enum class PageRoute {
    DISCOVER, SOURCES, DRIVES, ORGANIZE, AI, PLUGINS, CATALOG,
    DRIVE_ROOT, DRIVE_FOLDER, DRIVE_SEARCH, RESOURCE_SEARCH, RESOURCE_DETAIL,
    LIBRARY, MEDIA, PUBLICATION, PROVIDERS, PROVIDER_DETAIL
}

/** Low saturation, opaque theme-level background tones. No relation to the
 * existing group-card palette indexes, which remain unchanged. */
internal object PageColorPool {
    private val light = intArrayOf(
        0xfff3d5c9.toInt(),0xffc6ddf5.toInt(),0xffddcff0.toInt(),0xffcfe7d0.toInt(),
        0xfff1e2ac.toInt(),0xffebcde2.toInt(),0xffc3e5e2.toInt(),0xffe5d9c3.toInt(),
        0xffdce8b6.toInt(),0xfff2c8cb.toInt(),0xffcdd7e3.toInt(),0xffc9d0f3.toInt())
    private val dark = intArrayOf(
        0xff402820.toInt(),0xff16324e.toInt(),0xff35274b.toInt(),0xff213b2a.toInt(),
        0xff40371c.toInt(),0xff43263b.toInt(),0xff143c3b.toInt(),0xff3d3329.toInt(),
        0xff303d1a.toInt(),0xff48262b.toInt(),0xff273341.toInt(),0xff282d50.toInt())
    const val MIN_ROUTE_DISTANCE = 12.0
    fun colors(darkTheme: Boolean) = (if (darkTheme) dark else light).copyOf()
    // A shared route graph models real navigation relationships, rather than
    // hard-coding an RGB or palette slot at each call site.
    internal val relatedRoutes: Set<Set<PageRoute>> = buildSet {
        fun connect(a: PageRoute, vararg others: PageRoute) {
            others.forEach { add(setOf(a, it)) }
        }
        val main = listOf(PageRoute.DISCOVER, PageRoute.SOURCES, PageRoute.DRIVES, PageRoute.ORGANIZE, PageRoute.AI)
        main.forEachIndexed { i, a -> connect(a,*main.drop(i+1).toTypedArray()) }
        connect(PageRoute.PLUGINS,*main.toTypedArray(),PageRoute.CATALOG)
        connect(PageRoute.CATALOG,PageRoute.SOURCES,PageRoute.DRIVES,PageRoute.ORGANIZE)
        connect(PageRoute.DRIVE_ROOT,PageRoute.DRIVES,PageRoute.DRIVE_FOLDER,PageRoute.DRIVE_SEARCH)
        connect(PageRoute.DRIVE_FOLDER,PageRoute.DRIVE_SEARCH,PageRoute.DRIVES)
        connect(PageRoute.RESOURCE_SEARCH,PageRoute.DISCOVER,PageRoute.SOURCES,PageRoute.RESOURCE_DETAIL)
        connect(PageRoute.RESOURCE_DETAIL,PageRoute.DISCOVER)
        connect(PageRoute.ORGANIZE,PageRoute.LIBRARY,PageRoute.MEDIA,PageRoute.PUBLICATION)
        connect(PageRoute.LIBRARY,PageRoute.MEDIA,PageRoute.PUBLICATION)
        connect(PageRoute.MEDIA,PageRoute.PUBLICATION)
        connect(PageRoute.AI,PageRoute.PROVIDERS,PageRoute.PROVIDER_DETAIL)
        connect(PageRoute.PROVIDERS,PageRoute.PROVIDER_DETAIL)
    }
    private val allocation by lazy {
        val routes = PageRoute.entries
        val result = IntArray(routes.size) { -1 }
        val usage = IntArray(light.size)
        val last = IntArray(light.size) { -routes.size }
        fun solve(i: Int): Boolean {
            if (i == routes.size) return true
            val route = routes[i]
            val candidates = light.indices.filter { slot ->
                (i >= light.size || usage[slot] == 0) &&
                    (0 until i).all { j ->
                        setOf(route,routes[j]) !in relatedRoutes ||
                            (GroupColorPool.distance(light[slot],light[result[j]]) >= MIN_ROUTE_DISTANCE &&
                             GroupColorPool.distance(dark[slot],dark[result[j]]) >= MIN_ROUTE_DISTANCE)
                    }
            }.sortedWith(compareBy<Int>(
                { usage[it] }, { last[it] }, { GroupColorPool.hash("page:${route.name}:$it") }
            ))
            for (slot in candidates) {
                val oldLast = last[slot]
                result[i] = slot; usage[slot]++; last[slot] = i
                if (solve(i+1)) return true
                usage[slot]--; last[slot] = oldLast; result[i] = -1
            }
            return false
        }
        check(solve(0)) { "Page color pool cannot distinguish related routes" }
        result
    }
    fun index(route: PageRoute) = allocation[route.ordinal]
    fun fill(route: PageRoute, darkTheme: Boolean) = (if (darkTheme) dark else light)[index(route)]
}
