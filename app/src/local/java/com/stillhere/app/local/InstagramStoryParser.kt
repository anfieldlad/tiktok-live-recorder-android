package com.stillhere.app.local

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Reads the two web API answers a story download needs. */
object InstagramStoryParser {

    private val json = Json { ignoreUnknownKeys = true }

    /** The user id in `api/v1/users/web_profile_info/`, or null. */
    fun userId(body: String): String? {
        val root = parse(body) ?: return null
        val user = ((root["data"] as? JsonObject)?.get("user") as? JsonObject) ?: return null
        return user["id"]?.jsonPrimitive?.contentOrNull
    }

    /** The user id of [username] in `web/search/topsearch/`, or null when it isn't listed. */
    fun userIdFromSearch(body: String, username: String): String? {
        val users = (parse(body)?.get("users") as? JsonArray).orEmpty()
        val user = users.mapNotNull { (it as? JsonObject)?.get("user") as? JsonObject }
            .firstOrNull { idOf(it["username"]).equals(username, ignoreCase = true) }
            ?: return null
        return idOf(user["pk"]) ?: idOf(user["pk_id"]) ?: idOf(user["id"])
    }

    /** The one story in `api/v1/media/{id}/info/`, named after [storyId]. */
    fun media(body: String, storyId: String): List<RemoteMedia> {
        val item = (parse(body)?.get("items") as? JsonArray)?.firstOrNull() as? JsonObject ?: return emptyList()
        return listOfNotNull(InstagramMediaParser.mediaOf(item, storyId))
    }

    /**
     * The files of reel [reelId] in `api/v1/feed/reels_media/`, oldest first, or
     * only story [storyId] when it is given. Each file is named after its story.
     */
    fun parse(body: String, reelId: String, storyId: String?): List<RemoteMedia> {
        val root = parse(body) ?: return emptyList()
        // Newer answers key reels by id; older ones list them.
        val reel = (root["reels"] as? JsonObject)?.get(reelId) as? JsonObject
            ?: (root["reels_media"] as? JsonArray)?.mapNotNull { it as? JsonObject }
                ?.firstOrNull { idOf(it["id"]) == reelId }
            ?: return emptyList()
        val items = (reel["items"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        return items
            .filter { storyId == null || pkOf(it) == storyId }
            .mapNotNull { item -> pkOf(item)?.let { InstagramMediaParser.mediaOf(item, it) } }
    }

    // `pk` is the story's own id; `id` is "<pk>_<owner id>".
    private fun pkOf(item: JsonObject): String? =
        idOf(item["pk"]) ?: idOf(item["id"])?.substringBefore('_')

    private fun idOf(element: JsonElement?): String? =
        runCatching { element?.jsonPrimitive?.contentOrNull }.getOrNull()

    private fun parse(body: String): JsonObject? =
        runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
}
