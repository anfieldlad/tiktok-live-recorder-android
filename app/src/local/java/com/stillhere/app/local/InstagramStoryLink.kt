package com.stillhere.app.local

import java.net.URI

/**
 * A story or highlight link. [storyId] is set when the link names one story, and
 * then only that story is wanted; without it every story still up is.
 */
data class InstagramStoryLink(val username: String?, val highlightId: String?, val storyId: String?) {

    /** What `feed/reels_media` calls this reel, once the owner's user id is known. */
    fun reelId(userId: String?): String? = highlightId?.let { "highlight:$it" } ?: userId

    companion object {
        private val HIGHLIGHT = Regex("""^/stories/highlights/(\d+)/?(?:(\d+)/?)?$""")
        private val STORY = Regex("""^/stories/([A-Za-z0-9._]+)/?(?:(\d+)/?)?$""")

        /** The story link in [url], or null for anything that isn't one. */
        fun fromUrl(url: String): InstagramStoryLink? {
            val path = runCatching { URI(url).path }.getOrNull() ?: return null
            HIGHLIGHT.find(path)?.let { m ->
                return InstagramStoryLink(null, m.groupValues[1], m.groupValues[2].ifEmpty { null })
            }
            return STORY.find(path)?.let { m ->
                InstagramStoryLink(m.groupValues[1], null, m.groupValues[2].ifEmpty { null })
            }
        }
    }
}
