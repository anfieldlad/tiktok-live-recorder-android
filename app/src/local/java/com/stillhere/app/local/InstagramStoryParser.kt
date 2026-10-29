package com.stillhere.app.local

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** Reads a story out of `api/v1/media/{id}/info/`, which answers for stories as for posts. */
object InstagramStoryParser {

    private val json = Json { ignoreUnknownKeys = true }

    /** The one story in [body], named after [storyId]. */
    fun media(body: String, storyId: String): List<RemoteMedia> {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return emptyList()
        val item = (root["items"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return emptyList()
        return listOfNotNull(InstagramMediaParser.mediaOf(item, storyId))
    }
}
