package com.tx24.spicyplayer.remote

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyApiTest {
    private val spotify = FakeSpotify()
    private val store = FakeStore(tokens())
    private var clock = 0L
    private val api = SpotifyApi(SpotifyAuth(store, spotify.client) { NOW }, spotify.client) { clock.also { clock += 100 } }

    private val refreshed = """{"access_token":"access-2","expires_in":3600}"""

    private fun bearer(index: Int) = spotify.requests[index].header("Authorization")

    @Test fun playbackCarriesItsTimes() = runBlocking {
        spotify.answer(200, playing())
        val result = api.playback() as ApiResult.Playback
        assertEquals("abc", result.value?.track?.id)
        assertEquals(0L to 100L, result.sentAtMs to result.receivedAtMs)
        assertEquals("https://api.spotify.com/v1/me/player", spotify.requests[0].url.toString())
        assertEquals("Bearer access-1", bearer(0))
    }

    @Test fun nothingPlayingIsAnAnswer() = runBlocking {
        spotify.answer(204)
        assertNull((api.playback() as ApiResult.Playback).value)
    }

    @Test fun tooManyRequestsWaitsRetryAfter() = runBlocking {
        spotify.answer(429, """{"error":{"status":429,"message":"Too many requests"}}""", retryAfter = "12")
        assertEquals(ApiResult.Wait(12_000, quota = false), api.playback())
    }

    @Test fun quotaIsFlagged() = runBlocking {
        spotify.answer(429, """{"error":{"status":429,"message":"Too many requests","reason":"QUOTA_EXCEEDED"}}""", retryAfter = "3600")
        assertEquals(ApiResult.Wait(3_600_000, quota = true), api.playback())
    }

    @Test fun waitsEvenWithoutARetryAfter() = runBlocking {
        spotify.answer(429)
        assertTrue((api.playback() as ApiResult.Wait).millis >= 5_000)
    }

    @Test fun unauthorizedRefreshesOnce() = runBlocking {
        spotify.answer(401).answer(200, refreshed).answer(200, playing())
        assertTrue(api.playback() is ApiResult.Playback)
        assertEquals("Bearer access-2", bearer(2))
    }

    @Test fun secondUnauthorizedSignsOut() = runBlocking {
        spotify.answer(401).answer(200, refreshed).answer(401)
        assertEquals(ApiResult.SignedOut, api.playback())
        assertEquals(3, spotify.requests.size)
        assertNull(store.tokens)
        assertTrue(store.expired)
    }

    @Test fun signedOutAsksNothing() = runBlocking {
        store.tokens = null
        assertEquals(ApiResult.SignedOut, api.playback())
        assertEquals(0, spotify.requests.size)
    }

    @Test fun ioErrorIsOffline() = runBlocking {
        spotify.noNetwork().answer(502)
        assertEquals(ApiResult.Offline, api.playback())
        assertEquals(ApiResult.Offline, api.playback())
        assertEquals(tokens(), store.tokens)
    }

    @Test fun accountNotOnTheListIsRefused() = runBlocking {
        spotify.answer(403, """{"error":{"status":403,"message":"The user is not registered for this application."}}""")
        assertEquals(ApiResult.Refused, api.playback())
        assertEquals(tokens(), store.tokens)
    }

    @Test fun refreshFailuresPassThrough() = runBlocking {
        store.tokens = tokens(untilMs = NOW)
        spotify.answer(400, """{"error":"invalid_client"}""").noNetwork().answer(429, retryAfter = "9")
        assertEquals(ApiResult.BadClient, api.playback())
        assertEquals(ApiResult.Offline, api.playback())
        assertEquals(ApiResult.Wait(9_000, quota = false), api.playback())
    }

    @Test fun commandsGoToTheirEndpoints() = runBlocking {
        repeat(5) { spotify.answer(204) }
        listOf(RemoteCommand.Play, RemoteCommand.Pause, RemoteCommand.Next, RemoteCommand.Previous, RemoteCommand.Seek(25_000))
            .forEach { assertTrue(it.toString(), api.command(it) is ApiResult.Playback) }
        assertEquals(
            listOf("PUT /play", "PUT /pause", "POST /next", "POST /previous", "PUT /seek?position_ms=25000"),
            spotify.requests.map { "${it.method} " + it.url.toString().removePrefix("https://api.spotify.com/v1/me/player") },
        )
    }

    @Test fun commandFailureDoesNotThrow() = runBlocking {
        spotify.answer(403).answer(404).noNetwork()
        assertEquals(ApiResult.Refused, api.command(RemoteCommand.Play))
        assertEquals(ApiResult.Offline, api.command(RemoteCommand.Next))
        assertEquals(ApiResult.Offline, api.command(RemoteCommand.Seek(1)))
        assertEquals(tokens(), store.tokens)
    }

    @Test fun aCommandCarriesItsWait() = runBlocking {
        spotify.answer(429, retryAfter = "20")
        assertEquals(ApiResult.Wait(20_000, quota = false), api.command(RemoteCommand.Pause))
    }
}
