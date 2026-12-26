package com.rexmee.app.core


/** Opt-in, single-request, read-only compatibility probe for Quark's private PC web API.
 * This does NOT establish first-party OAuth authorization or permission to write files.
 */
enum class QuarkWebReadStatus {
    PLUGIN_UNAVAILABLE, NO_DOMAIN_COOKIE, DESKTOP_UA_UNAVAILABLE, VERIFIED_READ, LOGIN_REQUIRED,
    HTTP_FAILURE, REJECTED, UNEXPECTED_RESPONSE, NETWORK_FAILURE
}
data class QuarkWebReadResult(
    val status: QuarkWebReadStatus,
    val pageCount: Int = 0,
    val totalCount: Int? = null,
    val sampleNames: List<String> = emptyList(),
    val httpStatus: Int? = null
)

object QuarkWebSessionReader {
    // Fixed API credential scope shared by existing drive operations.
    const val COOKIE_ORIGIN = "https://drive-pc.quark.cn/"

    /** The old compatibility probe uses the same admitted plugin reader. */
    fun probe(domainCookie: String?, desktopUserAgent: String?,
              expected: DrivePluginSpec? = QuarkDriveBrowser.currentSpec()): QuarkWebReadResult {
        val result = QuarkDriveBrowser.probe(domainCookie, desktopUserAgent, expected)
        val preview = result.entries.take(5).map {
            it.name.replace('\n', ' ').replace('\r', ' ').take(60)
        }
        return QuarkWebReadResult(result.status, result.entries.size,
            result.total?.takeIf { it >= result.entries.size }, preview, result.httpStatus)
    }
}
