import com.rexmee.app.core.*

fun main() {
    fun reject(action: () -> Unit) {
        try { action() } catch (_: IllegalArgumentException) { return }
        error("Unsafe update accepted")
    }
    val previous = SitePluginSpec("sample-site", "站点", "1.9.9", "https://example.org",
        "https://example.org/search?q={query}",
        setOf(SitePluginCapability.OPEN, SitePluginCapability.SEARCH_NAVIGATION))
    val updated = previous.copy(version = "1.10.0")
    check(SitePluginLifecycle.compareVersion(updated.version, previous.version) > 0)
    check(SitePluginLifecycle.compareVersion("1.2.0", "1.2.0") == 0)
    check(SitePluginLifecycle.compareVersion("2.0.0", "1.999.999") > 0)
    check(SitePluginLifecycle.compareVersion("1.1.0", "1.10.0") < 0)
    SitePluginLifecycle.requireUpgrade(previous, updated)
    reject { SitePluginLifecycle.requireUpgrade(previous, previous) }
    reject { SitePluginLifecycle.requireUpgrade(previous, previous.copy(version = "1.0.0")) }
    reject { SitePluginLifecycle.requireUpgrade(previous, updated.copy(id = "other-site")) }
    reject { SitePluginLifecycle.requireUpgrade(previous, updated.copy(baseUrl = "https://other.org")) }
    reject { SitePluginLifecycle.requireUpgrade(previous,
        updated.copy(searchUrlTemplate = "https://example.org/search?t={query}")) }
    reject { SitePluginLifecycle.requireUpgrade(previous,
        updated.copy(capabilities = setOf(SitePluginCapability.OPEN))) }
    reject { SitePluginLifecycle.requireUpgrade(previous,
        updated.copy(capabilities = setOf(SitePluginCapability.OPEN, SitePluginCapability.SEARCH_NAVIGATION,
            SitePluginCapability.QUICK_REPLY))) }
    // M5-07 identity repair: an OPEN-only plugin can gain read-only ability only
    // after exact, explicit approval; identity and origin remain immutable.
    val openOnly = SitePluginSpec("filmy-hub", "Filmy-Hub", "0.1.0",
        "https://filmy-hub.com", null, setOf(SitePluginCapability.OPEN))
    val searchUpgrade = openOnly.copy(version = "0.2.1",
        searchUrlTemplate = "https://filmy-hub.com/search?q={query}",
        capabilities = setOf(SitePluginCapability.OPEN, SitePluginCapability.SEARCH_NAVIGATION))
    check(SitePluginLifecycle.addedCapabilities(openOnly, searchUpgrade) ==
        setOf(SitePluginCapability.SEARCH_NAVIGATION))
    reject { SitePluginLifecycle.requireUpgrade(openOnly, searchUpgrade) }
    SitePluginLifecycle.requireUpgrade(openOnly, searchUpgrade,
        setOf(SitePluginCapability.SEARCH_NAVIGATION))
    reject { SitePluginLifecycle.requireUpgrade(openOnly, searchUpgrade, setOf(SitePluginCapability.OPEN)) }
    reject { SitePluginLifecycle.requireUpgrade(openOnly, searchUpgrade.copy(
        baseUrl = "https://phishing.example"), setOf(SitePluginCapability.SEARCH_NAVIGATION)) }
    // Existing search endpoints cannot be replaced, and privileges cannot be dropped.
    reject { SitePluginLifecycle.requireUpgrade(searchUpgrade, searchUpgrade.copy(
        version = "0.3.0", searchUrlTemplate = "https://filmy-hub.com/search?evil={query}")) }
    reject { SitePluginLifecycle.requireUpgrade(searchUpgrade, openOnly.copy(version = "0.3.0")) }
    check(SitePluginLifecycle.compareVersion("0.2.1", "0.2.0") > 0)
    check(searchUpgrade.copy(replacesPluginIds = setOf("filmy-hub-catalog")).replacesPluginIds.size == 1)
    reject { searchUpgrade.copy(replacesPluginIds = setOf("filmy-hub")) }

    // Explicit rollback is a separate operation: same identity can represent an older version.
    SitePluginLifecycle.requireSameIdentity(updated, previous)
    println("PASS: M5-05 semver updates, identity/permission immutability, explicit rollback policy")
}
