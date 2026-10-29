import com.rexmee.app.core.SharePayloadValidator

fun main() {
    val url = "https://pan.quark.cn/s/9d6ac799cb69"
    check(SharePayloadValidator.withQuarkPasscode(url,"pKYd") == "$url?pwd=pKYd")
    check(SharePayloadValidator.withQuarkPasscode("$url?pwd=old1", "pKYd") == "$url?pwd=old1")
    check(SharePayloadValidator.withQuarkPasscode("$url?foo=bar", "pKYd") == "$url?foo=bar&pwd=pKYd")
    check(SharePayloadValidator.withQuarkPasscode(url, "?pwd=hack") == url)
    check(SharePayloadValidator.withQuarkPasscode(url, "") == url)
    check(SharePayloadValidator.withQuarkPasscode(url, null) == url)
    try {
        SharePayloadValidator.withQuarkPasscode("https://evil.test/s/9d6ac799cb69", "pKYd")
        error("Domain restriction failed")
    } catch (_: IllegalArgumentException) { }
    println("PASS: Quark share code pairing, source URL validation and existing pwd protection")
}
