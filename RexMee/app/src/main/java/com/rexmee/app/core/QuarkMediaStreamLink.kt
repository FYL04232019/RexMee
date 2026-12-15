package com.rexmee.app.core

import java.net.URL

/** Binary compatibility stubs. No request, URL parser or media reader. */
object QuarkMediaStreamLink {
    /** Retired host route; never acquires a media URL. */
    @Suppress("UNUSED_PARAMETER")
    fun resolve(fileId: String, domainCookie: String?, userAgent: String?): URL =
        throw IllegalArgumentException("Media stream inspection permanently retired")

    /** Retired host route; never reads media bytes. */
    @Suppress("UNUSED_PARAMETER")
    fun verifyRange(url: URL, userAgent: String) {
        throw IllegalArgumentException("Media stream inspection permanently retired")
    }
}
