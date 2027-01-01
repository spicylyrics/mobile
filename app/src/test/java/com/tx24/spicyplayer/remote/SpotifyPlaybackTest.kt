package com.tx24.spicyplayer.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

internal fun playing(id: String? = "abc", type: String = "track", isPlaying: Boolean = true, progress: Long = 61_000) = """
    {"device":{"id":"d","name":"MacBook Pro","type":"Computer"},"progress_ms":$progress,"is_playing":$isPlaying,
     "currently_playing_type":"$type",
     "item":{"id":${id?.let { "\"$it\"" }},"name":"Song","duration_ms":200000,"type":"$type",
       "artists":[{"name":"A"},{"name":"B"}],
       "album":{"name":"Album","images":[{"url":"https://i.scdn.co/640","width":640},{"url":"https://i.scdn.co/300","width":300}]}}}
""".trimIndent()

class SpotifyPlaybackTest {
    @Test fun readsAPlayingTrack() {
        assertEquals(
            RemotePlayback(
                RemoteTrack("abc", "Song", "A, B", "Album", 200_000, "https://i.scdn.co/640"),
                isPlaying = true, positionMs = 61_000, deviceName = "MacBook Pro",
            ),
            parsePlayback(200, playing()),
        )
    }

    @Test fun readsAPausedTrack() = assertEquals(false, parsePlayback(200, playing(isPlaying = false))?.isPlaying)

    @Test fun nothingPlayingIsNull() = assertNull(parsePlayback(204, ""))

    @Test fun nullItemIsNull() =
        assertNull(parsePlayback(200, """{"is_playing":true,"currently_playing_type":"track","item":null}"""))

    @Test fun episodeIsNull() = assertNull(parsePlayback(200, playing(type = "episode")))

    @Test fun adIsNull() = assertNull(parsePlayback(200, playing(type = "ad")))

    @Test fun localFileHasNoId() {
        val track = parsePlayback(200, playing(id = null))?.track
        assertEquals("Song", track?.title)
        assertNull(track?.id)
    }

    @Test fun missingDetailsAreBlank() {
        val playback = parsePlayback(200, """{"device":null,"progress_ms":null,"is_playing":true,"item":{"id":"x","name":"Song","album":{"images":[]}}}""")
        assertEquals(RemotePlayback(RemoteTrack("x", "Song", "", "", 0, null), true, 0, ""), playback)
    }

    @Test fun brokenJsonIsNull() {
        assertNull(parsePlayback(200, "<html>"))
        assertNull(parsePlayback(200, "{\"item\":"))
        assertNull(parsePlayback(200, "{\"item\":[1]}"))
    }
}
