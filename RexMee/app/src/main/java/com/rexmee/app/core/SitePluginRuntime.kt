package com.rexmee.app.core

/** M5-06: host-owned capability gate and per-site runtime health tracking.
 * External plugins provide data-only rules; they never own threads, execute arbitrary code,
 * access other sites' state, or get permission to post without a user gesture.
 */
enum class SitePluginAction(val capability: SitePluginCapability) {
    OPEN(SitePluginCapability.OPEN),
    SEARCH(SitePluginCapability.SEARCH_NAVIGATION),
    RESULTS(SitePluginCapability.SEARCH_RESULTS),
    THREAD(SitePluginCapability.THREAD_INSPECT),
    REPLY(SitePluginCapability.QUICK_REPLY)
}

enum class SitePluginFailure(val userMessage: String) {
    NETWORK("网站连接失败"),
    TLS("网站证书校验失败"),
    TIMEOUT("网站响应超时"),
    WRONG_PAGE("页面地址与当前插件不匹配"),
    PARSE("页面结构或解析结果无法识别")
}

data class SitePluginTicket(
    val siteId: String, val version: String, val action: SitePluginAction, val epoch: Int
)

data class SitePluginHealth(val failures: Int, val lastError: SitePluginFailure?) {
    val degraded: Boolean get() = failures >= 2
    val summary: String get() = when {
        lastError == null -> "运行正常"
        degraded -> "连续异常 $failures 次：${lastError.userMessage}（其他站点不受影响）"
        else -> "上次异常：${lastError.userMessage}（可重试）"
    }
}

class SitePluginRuntime(private val currentRegistry: () -> SitePluginRegistry) {
    private val epochs = mutableMapOf<String, Int>()
    private val health = mutableMapOf<Pair<String, SitePluginAction>, SitePluginHealth>()

    /** Reports actual host-backed capabilities without claiming unsupported site actions. */
    @Synchronized fun supported(id: String): Set<SitePluginAction> {
        val spec = currentRegistry().find(id) ?: return emptySet()
        return SitePluginAction.values().filter { action ->
            action.capability in spec.capabilities && when (action) {
                SitePluginAction.RESULTS, SitePluginAction.THREAD -> spec.readRules != null
                SitePluginAction.REPLY -> spec.readRules != null && spec.replyRules != null
                else -> true
            }
        }.toSet()
    }

    /** Resolve the active manifest anew on every operation: do not trust cached capabilities. */
    @Synchronized fun begin(id: String, action: SitePluginAction): SitePluginTicket {
        val registry = currentRegistry()
        val spec = registry.find(id) ?: throw IllegalArgumentException("站点插件不存在")
        require(registry.isEnabled(id)) { "站点插件未启用" }
        require(action in supported(id)) { "插件不支持${action.label()}" }
        return SitePluginTicket(id, spec.version, action, epochs[id] ?: 0)
    }

    /** A stale WebView callback must not mutate data after a plugin update/switch. */
    @Synchronized fun isCurrent(ticket: SitePluginTicket): Boolean {
        val registry = currentRegistry()
        val spec = registry.find(ticket.siteId) ?: return false
        return registry.isEnabled(ticket.siteId) && spec.version == ticket.version &&
            ticket.epoch == (epochs[ticket.siteId] ?: 0) &&
            ticket.action.capability in spec.capabilities
    }

    @Synchronized fun succeeded(ticket: SitePluginTicket) {
        if (isCurrent(ticket)) health.remove(ticket.siteId to ticket.action)
    }

    /** Only the failing site + operation changes health. Never disable other plugins. */
    @Synchronized fun failed(ticket: SitePluginTicket, reason: SitePluginFailure): String {
        if (!isCurrent(ticket)) return "插件状态已变化，本次结果已丢弃"
        val key = ticket.siteId to ticket.action
        val previous = health[key]?.failures ?: 0
        health[key] = SitePluginHealth((previous + 1).coerceAtMost(99), reason)
        return reason.userMessage + "，可重试"
    }

    @Synchronized fun health(id: String): SitePluginHealth {
        val failures = health.filterKeys { it.first == id }.values
        if (failures.isEmpty()) return SitePluginHealth(0, null)
        return failures.maxByOrNull { it.failures } ?: SitePluginHealth(0, null)
    }

    /** Called for install/upgrade/disable/remove/rollback/reset; invalidates pending callbacks. */
    @Synchronized fun invalidate(id: String) {
        epochs[id] = (epochs[id] ?: 0) + 1
        health.keys.filter { it.first == id }.forEach { health.remove(it) }
    }

    private fun SitePluginAction.label(): String = when (this) {
        SitePluginAction.OPEN -> "打开网站"
        SitePluginAction.SEARCH -> "搜索"
        SitePluginAction.RESULTS -> "搜索结果解析"
        SitePluginAction.THREAD -> "原帖读取"
        SitePluginAction.REPLY -> "人工回复"
    }
}
