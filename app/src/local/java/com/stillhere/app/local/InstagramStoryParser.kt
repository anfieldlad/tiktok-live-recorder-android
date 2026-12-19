package com.stillhere.app.local

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Reads stories out of Instagram's answers: one named story, or a profile's whole tray. */
object InstagramStoryParser {

    private const val REELS_FIELD = "xdt_api__v1__feed__reels_media__connection"

    /** The one story in `api/v1/media/{id}/info/`, named after [storyId]. */
    fun media(body: String, storyId: String): List<RemoteMedia> {
        val root = InstagramJson.parseObject(body) ?: return emptyList()
        val item = (root["items"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return emptyList()
        return listOfNotNull(InstagramMediaParser.mediaOf(item, storyId))
    }

    /**
     * Every story in [reelId]'s tray, in the order Instagram gives them, each named
     * after its own id — from the `PolarisStoriesV3ReelPageGalleryQuery` answer.
     * Empty when the account has no story up; null when the answer isn't one at all
     * (an `errors` reply, or a query id Instagram has retired).
     */
    fun tray(body: String, reelId: String): List<RemoteMedia>? {
        val root = InstagramJson.parseObject(body) ?: return null
        val connection = (root["data"] as? JsonObject)?.get(REELS_FIELD) as? JsonObject ?: return null
        val reels = (connection["edges"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.get("node") as? JsonObject }
            .orEmpty()
        // The query can answer with neighbouring trays too; only the asked-for one is wanted.
        val reel = reels.firstOrNull { text(it["id"]) == reelId } ?: return emptyList()
        return (reel["items"] as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val id = text(item["pk"]) ?: text(item["id"])?.substringBefore('_') ?: return@mapNotNull null
            InstagramMediaParser.mediaOf(item, id)
        }
    }

    private fun text(element: JsonElement?): String? =
        (element as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}
