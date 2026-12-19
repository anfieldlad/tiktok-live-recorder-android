package com.stillhere.app.local

/**
 * What a profile page (`instagram.com/USER/`) carries for the story tray query:
 * the account's id, and the two tokens Instagram's GraphQL endpoint wants back.
 *
 * Reading the id from the page avoids `web_profile_info`, which answers 429
 * almost at once. [dtsg] is only present on a signed-in page.
 */
data class InstagramProfilePage(val userId: String, val lsd: String, val dtsg: String?) {

    companion object {
        private val USER_ID = listOf(
            Regex(""""profile_id":"(\d+)""""),
            Regex(""""props":\{"id":"(\d+)""""),
        )
        private val LSD = listOf(
            Regex(""""LSD",\[],\{"token":"([^"]+)""""),
            Regex(""""lsd":"([^"]+)""""),
        )
        private val DTSG = listOf(
            Regex(""""DTSGInitialData",\[],\{"token":"([^"]+)""""),
            Regex(""""dtsg":\{"token":"([^"]+)""""),
        )

        /** The page's facts, or null when it holds no account id or no LSD token. */
        fun parse(html: String): InstagramProfilePage? {
            val userId = first(USER_ID, html) ?: return null
            val lsd = first(LSD, html) ?: return null
            return InstagramProfilePage(userId, lsd, first(DTSG, html))
        }

        private fun first(patterns: List<Regex>, html: String): String? =
            patterns.firstNotNullOfOrNull { it.find(html)?.groupValues?.get(1) }
    }
}
