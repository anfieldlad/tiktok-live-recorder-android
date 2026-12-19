package com.stillhere.app.local

import java.net.URI

/**
 * A story or highlight link. [storyId] is set when the link names one story — a
 * story's own share link, or a highlight shared with `story_media_id`. [username]
 * is set for a profile's stories (`/stories/USER/…`), not for a highlight.
 */
data class InstagramStoryLink(val storyId: String?, val username: String? = null) {

    companion object {
        // A highlight's id is not a story's, so /stories/highlights/ID is not "user highlights, story ID".
        private val STORY = Regex("""^/stories/(?!highlights/)([A-Za-z0-9._]+)/?(?:(\d+)/?)?$""")
        private val HIGHLIGHT = Regex("""^/stories/highlights/\d+/?$""")
        // Shared highlights: /s/<base64 "highlight:ID">?story_media_id=<pk>_<owner>
        private val SHARED_HIGHLIGHT = Regex("""^/s/aGlnaGxpZ2h0[^/]*/?$""")
        private val STORY_MEDIA_ID = Regex("""(?:^|&)story_media_id=(\d+)""")

        /** The story link in [url], or null for anything that isn't one. */
        fun fromUrl(url: String): InstagramStoryLink? {
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            val path = uri.path ?: return null
            val fromQuery = uri.rawQuery?.let { STORY_MEDIA_ID.find(it)?.groupValues?.get(1) }
            STORY.find(path)?.let { m ->
                return InstagramStoryLink(m.groupValues[2].ifEmpty { null } ?: fromQuery, m.groupValues[1])
            }
            return if (HIGHLIGHT.matches(path) || SHARED_HIGHLIGHT.matches(path)) InstagramStoryLink(fromQuery) else null
        }
    }
}
