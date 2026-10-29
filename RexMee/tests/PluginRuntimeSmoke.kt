import com.rexmee.app.core.*

fun main() {
    fun rejects(f: () -> Unit) {
        try { f() } catch (_: IllegalArgumentException) { return }
        error("Missing capability gate")
    }
    val rules = SiteReadRules(
        "/search.htm", "ul.threadlist", "li.thread[data-tid]", "data-tid",
        ".subject a[href*=thread-]", ".subject a.badge", ".thread-author a",
        "/thread-{id}.htm", ".message[isfirst=1]", ".alert-warning",
        "a[href]", ".alert-info, blockquote", "回复后", "登录后")
    val caps = setOf(SitePluginCapability.OPEN, SitePluginCapability.SEARCH_NAVIGATION,
        SitePluginCapability.SEARCH_RESULTS, SitePluginCapability.THREAD_INSPECT,
        SitePluginCapability.SHARE_EXTRACT)
    val a = SitePluginSpec("site-a", "站点甲", "1.0.0", "https://example.org",
        "https://example.org/search.htm?q={query}", caps, readRules=rules)
    val b = a.copy(id="site-b",name="站点乙",baseUrl="https://example.com",
        searchUrlTemplate="https://example.com/search.htm?q={query}")
    val navOnly = SitePluginSpec("site-nav", "导航站", "1.0.0", "https://example.net",
        "https://example.net/search.htm?q={query}",
        setOf(SitePluginCapability.OPEN,SitePluginCapability.SEARCH_NAVIGATION))
    var installed = listOf(a,b,navOnly)
    var enabled = setOf("site-a","site-b")
    val runtime = SitePluginRuntime { SitePluginRegistry(installed, enabled) }
    check(SitePluginAction.THREAD in runtime.supported("site-a"))
    check(SitePluginAction.REPLY !in runtime.supported("site-a"))
    check(runtime.supported("site-nav") == setOf(SitePluginAction.OPEN, SitePluginAction.SEARCH))
    val tA = runtime.begin("site-a", SitePluginAction.RESULTS)
    val tB = runtime.begin("site-b", SitePluginAction.THREAD)
    check(runtime.isCurrent(tA) && runtime.isCurrent(tB))
    rejects { runtime.begin("site-nav", SitePluginAction.THREAD) }
    rejects { runtime.begin("site-a", SitePluginAction.REPLY) }
    rejects { runtime.begin("site-nav", SitePluginAction.SEARCH) }
    rejects { runtime.begin("unknown", SitePluginAction.OPEN) }
    check(runtime.failed(tA,SitePluginFailure.NETWORK).contains("网站连接失败"))
    check(runtime.health("site-a").failures == 1)
    check(runtime.health("site-b").failures == 0)
    runtime.failed(tA, SitePluginFailure.PARSE)
    check(runtime.health("site-a").degraded)
    runtime.succeeded(tB)
    check(runtime.health("site-a").degraded && runtime.health("site-b").failures == 0)
    runtime.succeeded(tA)
    check(runtime.health("site-a").failures == 0)
    val old = runtime.begin("site-a", SitePluginAction.THREAD)
    installed = listOf(a.copy(version="1.0.1"),b,navOnly)
    check(!runtime.isCurrent(old)) // matching IDs but different code revision
    runtime.invalidate("site-a")
    check(!runtime.isCurrent(old))
    check(runtime.failed(old,SitePluginFailure.TIMEOUT).contains("已丢弃"))
    val fresh = runtime.begin("site-a", SitePluginAction.THREAD)
    check(runtime.isCurrent(fresh) && runtime.isCurrent(tB)) // per-site invalidation
    enabled = setOf("site-b")
    check(!runtime.isCurrent(fresh))
    rejects { runtime.begin("site-a", SitePluginAction.OPEN) }
    check(runtime.begin("site-b", SitePluginAction.SEARCH).siteId == "site-b")
    runtime.invalidate("site-b")
    check(!runtime.isCurrent(tB))
    println("PASS: M5-06 per-site capability gates, failures, runtime health, version and callback isolation")
}
