import com.rexmee.app.core.DriveLoginGuard
import com.rexmee.app.core.DrivePluginCapability
import com.rexmee.app.core.DrivePluginSpec
import com.rexmee.app.core.DriveSessionStage

private fun expectFailure(action: () -> Unit) {
    try { action() } catch (_: IllegalArgumentException) { return }
    error("expected rejection")
}
fun main() {
    val q = DrivePluginSpec("quark", "夸克网盘", "1.0.0", "https://pan.quark.cn/",
        setOf(DrivePluginCapability.WEB_LOGIN))
    check(q.versionNumbers() == listOf(1,0,0))
    check(q.sameIdentity(q.copy(version="1.1.0")))
    check(!q.sameIdentity(q.copy(baseUrl="https://example.com/")))
    expectFailure { DrivePluginSpec("quark", "X", "1.0.0", "http://pan.quark.cn/", setOf(DrivePluginCapability.WEB_LOGIN)) }
    expectFailure { DrivePluginSpec("quark", "X", "1.0.0", "https://pan.quark.cn@evil.com/", setOf(DrivePluginCapability.WEB_LOGIN)) }
    expectFailure { DrivePluginSpec("quark", "X", "1.0.0", "https://127.0.0.1/", setOf(DrivePluginCapability.WEB_LOGIN)) }
    expectFailure { DrivePluginSpec("quark", "X", "1.0.0", "https://pan.quark.cn/private", setOf(DrivePluginCapability.WEB_LOGIN)) }
    expectFailure { DrivePluginSpec("quark", "X", "1.0.0", "https://pan.quark.cn/?pwd=secret", setOf(DrivePluginCapability.WEB_LOGIN)) }
    expectFailure { DrivePluginSpec("quark", "X", "invalid", "https://pan.quark.cn/", setOf(DrivePluginCapability.WEB_LOGIN)) }
    expectFailure { DrivePluginSpec("quark", "X", "1.0.0", "https://pan.quark.cn/", emptySet()) }
    var current = DriveSessionStage.NOT_STARTED
    current = DriveLoginGuard.webReported(current)
    check(current == DriveSessionStage.WEB_REPORTED)
    check(DriveLoginGuard.webReported(current) == DriveSessionStage.WEB_REPORTED)
    // Data written by M6-01 must not leave an invisible, permanent login lockout.
    check(DriveLoginGuard.legacyStage("DEVICES_CONFIRMED") == DriveSessionStage.WEB_REPORTED)
    check(DriveLoginGuard.legacyStage("PAUSED") == DriveSessionStage.NOT_STARTED)
    check(DriveLoginGuard.legacyStage("WEB_REPORTED") == DriveSessionStage.WEB_REPORTED)
    check(DriveLoginGuard.legacyStage("UNKNOWN") == DriveSessionStage.NOT_STARTED)
    current = DriveLoginGuard.restart(current)
    check(current == DriveSessionStage.NOT_STARTED)
    println("PASS DriveLoginSmoke")
}
