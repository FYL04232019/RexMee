import com.rexmee.app.core.*

fun main() {
    fun fails(action: () -> Unit) {
        try { action() } catch (_: IllegalArgumentException) { return }
        error("Expected safe plugin rejection")
    }
    val sample = SitePluginSpec(
        "sample-site", "演示资源站", "1.0.0", "https://example.org",
        "https://example.org/search?q={query}",
        setOf(SitePluginCapability.OPEN, SitePluginCapability.SEARCH_NAVIGATION)
    )
    check(sample.searchUrl("  超级 马力欧  ") == "https://example.org/search?q=%E8%B6%85%E7%BA%A7+%E9%A9%AC%E5%8A%9B%E6%AC%A7")
    // Bundled first-party specifications are passed to the same registry interface.
    val builtin = sample.copy(id="internal-site", name="内置站点", builtin=true)
    val disabled = SitePluginRegistry(listOf(sample), builtins=listOf(builtin))
    check(disabled.enabled().map { it.id } == listOf("internal-site"))
    fails { disabled.searchUrl("sample-site", "test") }
    check(disabled.searchUrl("internal-site", "Test") == "https://example.org/search?q=Test")
    val enabled = SitePluginRegistry(listOf(sample), setOf("sample-site"), listOf(builtin))
    check(enabled.enabled().size == 2)
    check(enabled.searchUrl("sample-site", "Test") == "https://example.org/search?q=Test")
    check(enabled.find("internal-site")?.builtin == true)
    fails { SitePluginRegistry(listOf(sample, sample), setOf("sample-site"), listOf(builtin)) }
    fails { SitePluginRegistry(listOf(sample.copy(id = "internal-site")), builtins=listOf(builtin)) }
    fails { SitePluginRegistry(builtins=listOf(sample)) }
    fails { SitePluginRegistry(installed=listOf(builtin)) }
    fails { sample.searchUrl(" ") }
    fails { sample.searchUrl("x".repeat(81)) }
    fails { SitePluginSpec("../bad", "X", "1.0.0", "https://example.org", null, setOf(SitePluginCapability.OPEN)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "http://example.org", null, setOf(SitePluginCapability.OPEN)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "https://127.0.0.1", null, setOf(SitePluginCapability.OPEN)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "https://localhost", null, setOf(SitePluginCapability.OPEN)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "https://user:password@example.org", null, setOf(SitePluginCapability.OPEN)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "https://example.org:443", null, setOf(SitePluginCapability.OPEN)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "https://example.org/path", null, setOf(SitePluginCapability.OPEN)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "https://example.org", "https://evil.org/search?q={query}", setOf(SitePluginCapability.OPEN, SitePluginCapability.SEARCH_NAVIGATION)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "https://example.org", "https://example.org/search?q={query}&t={query}", setOf(SitePluginCapability.OPEN, SitePluginCapability.SEARCH_NAVIGATION)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "https://example.org", null, setOf(SitePluginCapability.OPEN, SitePluginCapability.QUICK_REPLY)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "https://example.org", null, setOf(SitePluginCapability.OPEN, SitePluginCapability.SHARE_EXTRACT)) }
    fails { SitePluginSpec("evil-site", "X", "1.0.0", "https://example.org", "https://example.org/search?q={query}", setOf(SitePluginCapability.OPEN)) }
    println("PASS: M5 plugin ABI, constrained external capabilities, data-only built-in registry parity, registry, URL policies")
}
