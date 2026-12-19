package com.stillhere.app.local

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * Instagram's web API answers in JSON, but some responses now open with a
 * `for (;;);` guard (an old defence against JSON hijacking) that makes the body
 * invalid JSON. gallery-dl had to start stripping it in 1.32.20 (gh#9872).
 */
object InstagramJson {

    private const val GUARD = "for (;;);"
    private val json = Json { ignoreUnknownKeys = true }

    /** [body] without a leading `for (;;);` guard. */
    fun unguard(body: String): String {
        val trimmed = body.trimStart()
        return if (trimmed.startsWith(GUARD)) trimmed.substring(GUARD.length) else body
    }

    /** The JSON object in [body], guarded or not; null when it isn't one. */
    fun parseObject(body: String): JsonObject? =
        runCatching { json.parseToJsonElement(unguard(body)) as? JsonObject }.getOrNull()
}
