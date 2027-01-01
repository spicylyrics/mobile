package com.tx24.spicyplayer.remote

import com.tx24.spicyplayer.backup.SettingsBackup
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyAuthTest {
    private val spotify = FakeSpotify()
    private val store = FakeStore()
    private val auth = SpotifyAuth(store, spotify.client) { NOW }

    private fun begin(): PendingSignIn = auth.begin(CLIENT_ID).let { store.pending!! }

    @Test fun challengeMatchesRfc7636() =
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", pkceChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))

    @Test fun authorizeUrlAsksForTheRightThings() {
        val url = auth.begin(CLIENT_ID).toHttpUrl()
        val pending = store.pending!!
        assertEquals("accounts.spotify.com", url.host)
        assertEquals("/authorize", url.encodedPath)
        assertEquals("code", url.queryParameter("response_type"))
        assertEquals(CLIENT_ID, url.queryParameter("client_id"))
        assertEquals("spicylyrics://callback", url.queryParameter("redirect_uri"))
        assertEquals("user-read-playback-state user-modify-playback-state", url.queryParameter("scope"))
        assertEquals("S256", url.queryParameter("code_challenge_method"))
        assertEquals(pkceChallenge(pending.verifier), url.queryParameter("code_challenge"))
        assertEquals(pending.state, url.queryParameter("state"))
        assertTrue(Regex("[A-Za-z0-9_-]{43,128}").matches(pending.verifier))
    }

    @Test fun everySignInHasItsOwnSecrets() {
        val first = begin()
        val second = begin()
        assertNotEquals(first.state, second.state)
        assertNotEquals(first.verifier, second.verifier)
    }

    @Test fun aNewRefreshTokenIsKeptEvenWhenNobodyWaitsForIt() = runBlocking {
        store.tokens = tokens(untilMs = 0)
        val asked = CompletableDeferred<Unit>()
        val answer = CountDownLatch(1)
        spotify.answer(200, """{"access_token":"a","expires_in":3600,"refresh_token":"refresh-2"}""")
        spotify.onRequest = {
            asked.complete(Unit)
            answer.await(10, TimeUnit.SECONDS)
        }
        val caller = launch(Dispatchers.Default) { auth.accessToken() }
        asked.await()
        caller.cancel()
        answer.countDown()
        caller.join()
        assertEquals("refresh-2", store.tokens?.refresh)
    }

    @Test fun aCallerThatStopsInTheQueueAsksNothing() = runBlocking {
        store.tokens = tokens(untilMs = 0)
        val asked = CompletableDeferred<Unit>()
        val answer = CountDownLatch(1)
        spotify.always(429, retryAfter = "20")
        spotify.onRequest = {
            asked.complete(Unit)
            answer.await(10, TimeUnit.SECONDS)
        }
        val first = launch(Dispatchers.Default) { auth.accessToken() }
        asked.await()
        val queued = launch(Dispatchers.Unconfined) { auth.accessToken() }
        queued.cancel()
        answer.countDown()
        first.join()
        queued.join()
        assertEquals(1, spotify.requests.size)
    }

    @Test fun codeBecomesTokens() = runBlocking {
        val pending = begin()
        store.expired = true
        spotify.answer(200, """{"access_token":"a","expires_in":3600,"refresh_token":"r"}""")
        assertEquals(SignIn.Done, auth.finish("spicylyrics://callback?code=c%2B1&state=${pending.state}"))
        assertEquals(SpotifyTokens(CLIENT_ID, "a", NOW + 3_600_000, "r", NOW), store.tokens)
        assertNull(store.pending)
        assertFalse(store.expired)
        assertEquals(
            mapOf(
                "grant_type" to "authorization_code", "code" to "c+1", "redirect_uri" to "spicylyrics://callback",
                "client_id" to CLIENT_ID, "code_verifier" to pending.verifier,
            ),
            spotify.form(0),
        )
    }

    @Test fun wrongStateIsRejected() = runBlocking {
        begin()
        assertEquals(SignIn.Ignored, auth.finish("spicylyrics://callback?code=c&state=other"))
        assertEquals(0, spotify.requests.size)
        assertNull(store.tokens)
    }

    @Test fun answerWithoutASignInIsIgnored() = runBlocking {
        assertEquals(SignIn.Ignored, auth.finish("spicylyrics://callback?code=c&state=s"))
        assertEquals(SignIn.Ignored, auth.finish("spicylyrics://callback"))
    }

    @Test fun deniedIsNotSignedIn() = runBlocking {
        val pending = begin()
        assertEquals(SignIn.Declined, auth.finish("spicylyrics://callback?error=access_denied&state=${pending.state}"))
        assertNull(store.tokens)
        assertNull(store.pending)
    }

    @Test fun failedExchangeIsNotSignedIn() = runBlocking {
        spotify.answer(400, """{"error":"invalid_grant"}""").noNetwork()
        assertEquals(SignIn.Failed, auth.finish("spicylyrics://callback?code=c&state=${begin().state}"))
        assertEquals(SignIn.Offline, auth.finish("spicylyrics://callback?code=c&state=${begin().state}"))
        assertNull(store.tokens)
    }

    @Test fun freshTokenIsUsedAsIs() = runBlocking {
        store.tokens = tokens()
        assertEquals(Access.Token("access-1"), auth.accessToken())
        assertEquals(0, spotify.requests.size)
    }

    @Test fun refreshKeepsOldTokenWhenNoneReturned() = runBlocking {
        store.tokens = tokens(untilMs = NOW + 10_000)
        spotify.answer(200, """{"access_token":"access-2","expires_in":3600}""")
        assertEquals(Access.Token("access-2"), auth.accessToken())
        assertEquals("refresh-1", store.tokens?.refresh)
        assertEquals(NOW - 1_000, store.tokens?.signedInAtMs)
        assertEquals(mapOf("grant_type" to "refresh_token", "refresh_token" to "refresh-1", "client_id" to CLIENT_ID), spotify.form(0))
    }

    @Test fun refreshStoresANewRefreshToken() = runBlocking {
        store.tokens = tokens(untilMs = NOW)
        spotify.answer(200, """{"access_token":"access-2","expires_in":3600,"refresh_token":"refresh-2"}""")
        auth.accessToken()
        assertEquals("refresh-2", store.tokens?.refresh)
    }

    @Test fun aRejectedTokenIsReplacedOnlyOnce() = runBlocking {
        store.tokens = tokens()
        spotify.answer(200, """{"access_token":"access-2","expires_in":3600}""")
        assertEquals(Access.Token("access-2"), auth.accessToken(rejected = "access-1"))
        assertEquals(Access.Token("access-2"), auth.accessToken(rejected = "access-1"))
        assertEquals(1, spotify.requests.size)
    }

    @Test fun invalidGrantSignsOut() = runBlocking {
        store.tokens = tokens(untilMs = NOW)
        spotify.answer(400, """{"error":"invalid_grant","error_description":"Refresh token revoked"}""")
        assertEquals(Access.SignedOut, auth.accessToken())
        assertNull(store.tokens)
        assertTrue(store.expired)
    }

    @Test fun invalidClientKeepsTokens() = runBlocking {
        store.tokens = tokens(untilMs = NOW)
        spotify.answer(400, """{"error":"invalid_client"}""")
        assertEquals(Access.BadClient, auth.accessToken())
        assertEquals("refresh-1", store.tokens?.refresh)
    }

    @Test fun serverErrorKeepsTokens() = runBlocking {
        store.tokens = tokens(untilMs = NOW)
        spotify.answer(503).noNetwork().answer(429, retryAfter = "7")
        assertEquals(Access.Unavailable(null), auth.accessToken())
        assertEquals(Access.Unavailable(null), auth.accessToken())
        assertEquals(Access.Unavailable(7_000), auth.accessToken())
        assertEquals(tokens(untilMs = NOW), store.tokens)
    }

    @Test fun signOutForgetsTheSignIn() = runBlocking {
        store.tokens = tokens()
        begin()
        auth.signOut()
        assertNull(store.tokens)
        assertNull(store.pending)
        assertEquals(Access.SignedOut, auth.accessToken())
    }

    @Test fun secretsStayOutOfTextAndBackups() {
        val shown = listOf(tokens(), PendingSignIn(CLIENT_ID, "state-1", "verifier-1"), Access.Token("access-1")).joinToString()
        listOf("access-1", "refresh-1", "state-1", "verifier-1").forEach { assertFalse(it, it in shown) }
        assertFalse(SPOTIFY_STORE in SettingsBackup.STORES)
    }
}
