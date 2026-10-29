package com.stillhere.app.auth

import com.stillhere.app.domain.Platform
import java.net.URI

/**
 * When a login in the WebView is finished enough to keep.
 *
 * Instagram sets `sessionid` as soon as the password is accepted — before the
 * captcha, the "was this you?" check or the two-factor code. A session captured
 * then is refused by every API call afterwards, and closing the WebView at that
 * moment also hides the check that would have completed it. So for Instagram the
 * cookie is only taken once the account cookie is set too and the page has left
 * the login and challenge flows.
 */
object LoginCapture {

    private val INSTAGRAM_UNSETTLED = listOf(
        "/accounts/login", "/challenge", "/two_factor", "/auth_platform", "/accounts/suspended",
    )

    /** The `sessionid` in [cookieHeader] if the login at [pageUrl] is complete, else null. */
    fun sessionId(platform: Platform, pageUrl: String?, cookieHeader: String?): String? {
        val sessionId = cookie(cookieHeader, "sessionid") ?: return null
        if (platform != Platform.INSTAGRAM) return sessionId
        if (cookie(cookieHeader, "ds_user_id") == null) return null
        val path = pageUrl?.let { runCatching { URI(it).path }.getOrNull() } ?: return null
        return sessionId.takeIf { INSTAGRAM_UNSETTLED.none { path.startsWith(it) } }
    }

    /** Pull a single cookie value out of a "a=1; b=2" cookie header. */
    private fun cookie(header: String?, name: String): String? =
        header?.split(";")
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("=")
            ?.takeIf { it.length > if (name == "sessionid") 8 else 0 }
}
