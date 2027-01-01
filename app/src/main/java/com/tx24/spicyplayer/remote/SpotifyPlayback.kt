package com.tx24.spicyplayer.remote

import com.google.gson.JsonObject
import com.google.gson.JsonParser

internal data class RemoteTrack(
    /** Null for a local file, which Spotify has no ID for. */
    val id: String?,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artUrl: String?,
)

/** What one of the account's devices is playing, or has paused. */
internal data class RemotePlayback(
    val track: RemoteTrack,
    val isPlaying: Boolean,
    val positionMs: Long,
    val deviceName: String,
)

/** Reads the answer of `GET /v1/me/player`; null when no song is on (nothing, an episode, an ad). */
internal fun parsePlayback(status: Int, body: String): RemotePlayback? {
    val root = if (status == 200) jsonObject(body) else null
    val item = root?.obj("item") ?: return null
    if ((root.text("currently_playing_type") ?: "track") != "track") return null
    val album = item.obj("album")
    return RemotePlayback(
        track = RemoteTrack(
            id = item.text("id"),
            title = item.text("name") ?: return null,
            artist = item.objects("artists").mapNotNull { it.text("name") }.joinToString(),
            album = album?.text("name").orEmpty(),
            durationMs = item.number("duration_ms") ?: 0L,
            artUrl = album?.objects("images")?.firstNotNullOfOrNull { it.text("url") },
        ),
        isPlaying = root.text("is_playing") == "true",
        positionMs = root.number("progress_ms") ?: 0L,
        deviceName = root.obj("device")?.text("name").orEmpty(),
    )
}

/** [text] as a JSON object; null when it's anything else. */
internal fun jsonObject(text: String): JsonObject? =
    runCatching { JsonParser.parseString(text) }.getOrNull() as? JsonObject

internal fun JsonObject.obj(name: String): JsonObject? = get(name) as? JsonObject

internal fun JsonObject.text(name: String): String? = get(name)?.takeIf { it.isJsonPrimitive }?.asString

internal fun JsonObject.number(name: String): Long? = text(name)?.toDoubleOrNull()?.toLong()

private fun JsonObject.objects(name: String): List<JsonObject> =
    get(name)?.takeIf { it.isJsonArray }?.asJsonArray?.filterIsInstance<JsonObject>().orEmpty()
