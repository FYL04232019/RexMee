package com.rexmee.app.core

/** Stable feature IDs match MainActivity's existing destinations. Never reassign. */
object RexMeeDestinations {
    const val SOURCES = 0
    const val DRIVES = 1
    const val SEARCH = 2
    const val ORGANIZE = 3
    const val AI = 4
    val all: List<Int> = listOf(SEARCH, SOURCES, DRIVES, ORGANIZE, AI)
    const val MIN_VISIBLE = 3
    fun title(id: Int): String = when (id) {
        SEARCH -> "发现"
        SOURCES -> "来源"
        DRIVES -> "网盘"
        ORGANIZE -> "整理"
        AI -> "AI"
        else -> "未知模块"
    }
}

enum class RexMeeThemeMode { SYSTEM, LIGHT, DARK }

data class NavigationConfig(
    val order: List<Int> = RexMeeDestinations.all,
    val visible: Set<Int> = RexMeeDestinations.all.toSet(),
    val startTab: Int = RexMeeDestinations.SEARCH,
    val theme: RexMeeThemeMode = RexMeeThemeMode.SYSTEM
) {
    val visibleOrder: List<Int> get() = order.filter { it in visible }
}

/** Pure policy: corrupt or stale preferences never hide every destination. */
object NavigationPolicy {
    val default = NavigationConfig()

    fun restore(orderCsv: String?, visibleCsv: String?, start: String?, theme: String?): NavigationConfig {
        fun parse(s: String?): List<Int>? = s?.split(',')?.map { it.trim().toIntOrNull() ?: return null }
        val order = parse(orderCsv)?.takeIf { it.size == RexMeeDestinations.all.size &&
            it.toSet() == RexMeeDestinations.all.toSet() } ?: default.order
        val visible = parse(visibleCsv)?.toSet()?.takeIf {
            it.size >= RexMeeDestinations.MIN_VISIBLE && it.all { id -> id in RexMeeDestinations.all }
        } ?: default.visible
        val launch = start?.toIntOrNull()?.takeIf { it in visible } ?: order.first { it in visible }
        val color = RexMeeThemeMode.entries.firstOrNull { it.name == theme } ?: RexMeeThemeMode.SYSTEM
        return NavigationConfig(order, visible, launch, color)
    }

    fun toggle(current: NavigationConfig, id: Int, show: Boolean): NavigationConfig {
        require(id in RexMeeDestinations.all)
        val visible = if (show) current.visible + id else current.visible - id
        require(visible.size >= RexMeeDestinations.MIN_VISIBLE) { "至少保留 3 个主入口" }
        val start = if (current.startTab in visible) current.startTab else current.order.first { it in visible }
        return current.copy(visible = visible, startTab = start)
    }

    /** Reorder the visible items only; hidden destinations keep their relative position. */
    fun moveVisible(current: NavigationConfig, id: Int, direction: Int): NavigationConfig {
        require(direction == -1 || direction == 1)
        val visible = current.visibleOrder
        val pos = visible.indexOf(id)
        if (pos < 0 || pos + direction !in visible.indices) return current
        val newOrder = current.order.toMutableList()
        val other = visible[pos + direction]
        val i = newOrder.indexOf(id)
        val j = newOrder.indexOf(other)
        newOrder[i] = other
        newOrder[j] = id
        return current.copy(order = newOrder)
    }

    /** Drag uses the same visible-slot swaps as the previous move buttons. */
    fun moveVisibleTo(current: NavigationConfig, id: Int, target: Int): NavigationConfig {
        val position = current.visibleOrder.indexOf(id)
        if (position < 0 || target !in current.visibleOrder.indices) return current
        var result = current
        var cursor = position
        while (cursor != target) {
            val direction = if (cursor < target) 1 else -1
            result = moveVisible(result, id, direction)
            cursor += direction
        }
        return result
    }

    fun selectStart(current: NavigationConfig, id: Int): NavigationConfig {
        require(id in current.visible) { "默认页面必须显示在主导航中" }
        return current.copy(startTab = id)
    }
}
