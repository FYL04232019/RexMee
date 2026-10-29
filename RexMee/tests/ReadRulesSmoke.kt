import com.rexmee.app.core.*
import java.io.File

fun main(args: Array<String>) {
    fun rejects(f: () -> Unit) {
        try { f() } catch (_: IllegalArgumentException) { return }
        error("Expected invalid read-only plugin rule rejection")
    }
    val rules = SiteReadRules(
        "/search.htm", "ul.threadlist", "li.thread[data-tid]", "data-tid",
        ".subject a[href*=\"thread-\"]", ".subject a.badge",
        ".thread-author a[href*=\"user-\"]", "/thread-{id}.htm",
        ".message[isfirst=\"1\"]", ".alert-warning", "a[href]",
        ".alert-success, .alert-info, blockquote, pre, p", "回复后", "登录后")
    val base="https://www.hmxz.org"
    check(rules.threadId(base, "$base/thread-26737.htm") == "26737")
    check(rules.threadUrl(base,"26737") == "$base/thread-26737.htm")
    check(rules.threadId(base,"https://www.hmxz.org.attacker.tld/thread-26737.htm") == null)
    check(rules.threadId(base,"http://www.hmxz.org/thread-26737.htm") == null)
    check(rules.threadId(base,"$base/thread-26737.htm?foo=1") == null)
    check(rules.threadId(base,"$base/thread-00026737.htm") == null)
    rejects { rules.validatedThreadUrl(base,"26737","https://evil.test/thread-26737.htm") }
    rejects { rules.threadUrl(base,"26737%2fadmin") }
    check(rules.isSearchPage(base, "$base/search.htm?keyword=test"))
    check(!rules.isSearchPage(base,"https://www.hmxz.org.attacker.tld/search.htm"))
    val spec = SitePluginSpec("test-read", "受限解析示例", "1.0.0", "https://www.hmxz.org",
        "$base/search.htm?keyword={query}",
        setOf(SitePluginCapability.OPEN,SitePluginCapability.SEARCH_NAVIGATION,
            SitePluginCapability.SEARCH_RESULTS,SitePluginCapability.THREAD_INSPECT,
            SitePluginCapability.SHARE_EXTRACT), readRules=rules)
    check(spec.readRules === rules)
    rejects { spec.copy(capabilities = spec.capabilities + SitePluginCapability.QUICK_REPLY) }
    rejects { spec.copy(readRules = null) }
    rejects { rules.copy(firstPostSelector="input[type=password]") }
    rejects { rules.copy(firstPostSelector="textarea") }
    rejects { rules.copy(rowSelector="script") }
    rejects { rules.copy(threadPathTemplate="/foo/{id}/bar") }
    // Android ICU must never compile a regex with unescaped placeholder braces.
    rejects { rules.copy(threadPathTemplate="/thread-{id}.htm{extra}") }
    rejects { rules.copy(threadPathTemplate="/thread-{id}{id}.htm") }
    rejects { rules.copy(threadPathTemplate="/thread-{id}.htm?q=1") }
    rejects { rules.copy(threadPathTemplate="/thread-{id}.htm/sub") }
    rejects { rules.copy(threadPathTemplate="/thread-{id}.htm\\x") }
    check(rules.copy(threadPathTemplate="/thread_{id}.html").threadUrl(base, "26737") == "$base/thread_26737.html")

    rejects { rules.copy(replyWarning="") }
    val search = rules.searchScript(base)
    val thread = rules.threadScript(base)
    check(search.contains("querySelector"))
    check(thread.contains("shareTexts") && thread.contains("NO_LINK_VISIBLE"))
    check(!search.contains("document.cookie") && !thread.contains("document.cookie"))
    check(!thread.contains("fetch(") && !thread.contains("requestSubmit"))
    if(args.isNotEmpty()) {
        File(args[0],"search.js").writeText(search)
        File(args[0],"thread.js").writeText(thread)
    }
    println("PASS: v2 selector grammar, origin isolation, strict thread identity, no arbitrary script, read-only extraction")
}
