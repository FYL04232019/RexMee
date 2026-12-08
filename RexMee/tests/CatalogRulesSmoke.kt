import com.rexmee.app.core.*
import java.io.File

fun main(args: Array<String>) {
    fun rejects(block: () -> Unit) { try { block() } catch (_: IllegalArgumentException) { return }; error("expected rejection") }
    val base="https://filmy-hub.com"
    val rules=SiteReadRules("/search", "main", "a[href^=\"/detail/\"]", "",
        "a[href^=\"/detail/\"]", "[data-genre]", "[data-original-poster]", "/detail/{id}",
        "main", "[data-notice]", "a[href]", "[data-app-command]", "回复后", "登录后")
    val form=SiteSearchFormRules("/search", "input[placeholder*=\"搜索\"]", "main button", "搜索")
    val plugin=SitePluginSpec("filmy-hub-catalog", "Filmy-Hub 目录测试", "0.2.0",base,null,
        setOf(SitePluginCapability.OPEN,SitePluginCapability.SEARCH_NAVIGATION,
            SitePluginCapability.SEARCH_RESULTS,SitePluginCapability.THREAD_INSPECT,
            SitePluginCapability.SHARE_EXTRACT),readRules=rules,searchFormRules=form)
    check(plugin.searchUrl(" 电影 ")=="$base/search")
    check(rules.threadUrl(base,"285625")=="$base/detail/285625")
    check(rules.threadId(base,"$base/detail/285625")=="285625")
    check(rules.threadId(base,"$base/detail/0285625")==null)
    check(rules.threadId(base,"$base/detail/285625?x=1")==null)
    val typed = rules.copy(threadQueryVariants = setOf("type=movie", "type=tv"),
        searchLoginSelector = ".login-overlay__card", searchLoginPath = "/login",
        searchEmptyText = "暂无符合条件的影视")
    val tv = "$base/detail/285625?type=tv"
    check(typed.threadId(base, tv) == "285625~type=tv")
    check(typed.threadId(base, "$base/detail/285625?type=movie") == "285625~type=movie")
    check(typed.validatedThreadUrl(base, "285625~type=tv", tv) == tv)
    check(typed.threadId(base, "$tv&next=external") == null)
    rejects { typed.validatedThreadUrl(base, "285625~type=movie", tv) }
    check(rules.threadId(base,"$base/detail/285625/extra")==null)
    check(rules.threadId(base,"https://filmy-hub.com.evil.test/detail/285625")==null)
    check(rules.isSearchPage(base,"$base/search"))
    rejects { rules.copy(threadPathTemplate="/detail/{id}/admin") }
    rejects { rules.copy(threadPathTemplate="/detail/{id}?next=https://evil.test") }
    rejects { rules.copy(rowSelector="script") }
    rejects { form.copy(inputSelector="input[type=password]") }
    rejects { form.copy(buttonText="") }
    rejects { plugin.copy(searchUrlTemplate="https://filmy-hub.com/search?q={query}") }
    rejects { plugin.copy(searchFormRules=form.copy(pagePath="/other")) }
    rejects { plugin.copy(capabilities=plugin.capabilities+SitePluginCapability.QUICK_REPLY) }
    // Plugin upgrade cannot silently gain capabilities from the old OPEN-only stub.
    val stub=SitePluginSpec("filmy-hub", "Filmy-Hub", "0.1.0",base,null,
        setOf(SitePluginCapability.OPEN))
    rejects { SitePluginLifecycle.requireUpgrade(stub,plugin.copy(id="filmy-hub",version="0.2.0")) }
    val search=rules.searchScript(base)
    val thread=rules.threadScript(base)
    val interaction=form.searchScript(base,"海贼王")
    check("document.cookie" !in interaction && "fetch(" !in interaction)
    check("buttons[0].click()" in interaction && "SEARCH_REQUESTED" in interaction)
    if(args.isNotEmpty()) {
        File(args[0],"catalog-search.js").writeText(search)
        File(args[0],"catalog-thread.js").writeText(thread)
        File(args[0],"catalog-form.js").writeText(interaction)
        File(args[0],"catalog-typed.js").writeText(typed.searchScript(base))
    }
    println("PASS: M5-07 generic routes, derived IDs, form search ABI, hostile origin/path rejection")
}
