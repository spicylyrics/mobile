package com.tx24.spicyplayer.remote

import com.tx24.spicyplayer.network.data.awaitResponse
import java.io.IOException
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString

internal const val SPOTIFY_REDIRECT = "spicylyrics://callback"

/** The preferences with the Client ID and the sign-in. Never in a settings backup. */
internal const val SPOTIFY_STORE = "spotify_remote"

/** A sign-in, and the Client ID it was made with: Spotify takes its refresh token from no other. */
internal data class SpotifyTokens(
    val clientId: String,
    val access: String,
    val accessUntilMs: Long,
    val refresh: String,
    val signedInAtMs: Long,
) {
    override fun toString() = "SpotifyTokens"
}

/** A sign-in the browser is busy with. Stored, since Android may close the app meanwhile. */
internal data class PendingSignIn(val clientId: String, val state: String, val verifier: String) {
    override fun toString() = "PendingSignIn"
}

internal interface SpotifyStore {
    var tokens: SpotifyTokens?
    var pending: PendingSignIn?
    /** The last sign-in was ended by Spotify, not by the user. */
    var expired: Boolean
}

internal enum class SignIn { Done, Declined, Failed, Offline, /** Not the answer to a sign-in started here. */ Ignored }

internal sealed interface Access {
    data class Token(val value: String) : Access {
        override fun toString() = "Token"
    }
    data object SignedOut : Access
    /** Spotify doesn't know the Client ID (any more). */
    data object BadClient : Access
    data class Unavailable(val retryAfterMs: Long?) : Access
}

/** The PKCE code challenge (S256) for [verifier]. */
internal fun pkceChallenge(verifier: String): String = verifier.encodeUtf8().sha256().base64Url().trimEnd('=')

/** Signing in to Spotify with PKCE, so without a client secret, and keeping the access token fresh. */
internal class SpotifyAuth(
    private val store: SpotifyStore,
    private val http: OkHttpClient,
    private val nowMs: () -> Long,
) {
    private val refreshing = Mutex()

    /** Starts a sign-in and returns the page to open in the browser. */
    fun begin(clientId: String): String =
        authorizeUrl(PendingSignIn(clientId, state = randomText(16), verifier = randomText(64)).also { store.pending = it })

    /**
     * Always asks for the user's OK, even for an account that gave it before: browsers only follow
     * a link back into an app after a tap.
     */
    fun authorizeUrl(signIn: PendingSignIn): String = "https://accounts.spotify.com/authorize".toHttpUrl().newBuilder()
        .addQueryParameter("response_type", "code")
        .addQueryParameter("client_id", signIn.clientId)
        .addQueryParameter("scope", "user-read-playback-state user-modify-playback-state")
        .addQueryParameter("redirect_uri", SPOTIFY_REDIRECT)
        .addQueryParameter("state", signIn.state)
        .addQueryParameter("code_challenge_method", "S256")
        .addQueryParameter("code_challenge", pkceChallenge(signIn.verifier))
        .addQueryParameter("show_dialog", "true")
        .build().toString()

    /** Takes the link Spotify sent the browser back to. */
    suspend fun finish(redirect: String): SignIn {
        val pending = store.pending ?: return SignIn.Ignored
        val answer = "https://localhost/?${redirect.substringAfter('?', "")}".toHttpUrlOrNull()
        if (answer?.queryParameter("state") != pending.state) return SignIn.Ignored
        store.pending = null
        val code = answer.queryParameter("code")
            ?: return if (answer.queryParameter("error") == "access_denied") SignIn.Declined else SignIn.Failed
        val reply = requestToken(
            "grant_type" to "authorization_code", "code" to code, "redirect_uri" to SPOTIFY_REDIRECT,
            "client_id" to pending.clientId, "code_verifier" to pending.verifier,
        ) ?: return SignIn.Offline
        val now = nowMs()
        store.tokens = reply.tokens(pending.clientId, refresh = null, signedInAtMs = now, nowMs = now) ?: return SignIn.Failed
        store.expired = false
        return SignIn.Done
    }

    /**
     * A token to call Spotify with. [rejected] is one it just refused, which is then replaced. Once
     * it's the caller's turn it runs to its end, even when they stop: the answer can hold a new
     * refresh token that ends the old.
     */
    suspend fun accessToken(rejected: String? = null): Access =
        refreshing.withLock { withContext(NonCancellable) { freshToken(rejected) } }

    private suspend fun freshToken(rejected: String?): Access {
        val old = store.tokens ?: return Access.SignedOut
        if (old.access != rejected && nowMs() < old.accessUntilMs - EXPIRY_MARGIN_MS) return Access.Token(old.access)
        val reply = requestToken("grant_type" to "refresh_token", "refresh_token" to old.refresh, "client_id" to old.clientId)
        // Signed out, or in again, while Spotify was asked: this answer is about a sign-in that's gone.
        if (store.tokens != old) return store.tokens?.let { Access.Token(it.access) } ?: Access.SignedOut
        if (reply == null) return Access.Unavailable(null)
        reply.tokens(old.clientId, old.refresh, old.signedInAtMs, nowMs())?.let {
            store.tokens = it
            return Access.Token(it.access)
        }
        return when (jsonObject(reply.body)?.text("error")) {
            "invalid_grant" -> Access.SignedOut.also { expire() }
            "invalid_client" -> Access.BadClient
            else -> Access.Unavailable(reply.retryAfterMs)
        }
    }

    /** Spotify ended the sign-in: forgets it, and remembers that it wasn't the user's doing. */
    fun expire() {
        store.tokens = null
        store.expired = true
    }

    fun signOut() {
        store.tokens = null
        store.pending = null
        store.expired = false
    }

    private suspend fun requestToken(vararg form: Pair<String, String>): Reply? = http.send(
        Request.Builder().url("https://accounts.spotify.com/api/token")
            .post(FormBody.Builder().apply { form.forEach { (name, value) -> add(name, value) } }.build())
            .build(),
    )

    /** The tokens in this answer; [refresh] stays when Spotify sends no new one. */
    private fun Reply.tokens(clientId: String, refresh: String?, signedInAtMs: Long, nowMs: Long): SpotifyTokens? {
        val json = if (status == 200) jsonObject(body) else null
        return SpotifyTokens(
            clientId = clientId,
            access = json?.text("access_token") ?: return null,
            accessUntilMs = nowMs + (json.number("expires_in") ?: 3_600L) * 1_000L,
            refresh = json.text("refresh_token") ?: refresh ?: return null,
            signedInAtMs = signedInAtMs,
        )
    }

    private fun randomText(bytes: Int): String =
        ByteArray(bytes).also(SecureRandom()::nextBytes).toByteString().base64Url().trimEnd('=')

    private companion object {
        /** An access token this close to its end is replaced before it's used. */
        const val EXPIRY_MARGIN_MS = 60_000L
    }
}

/** An answer from Spotify, read to its end. */
internal class Reply(val status: Int, val body: String, val retryAfterMs: Long?)

/** Sends [request]; null when there's no answer. */
internal suspend fun OkHttpClient.send(request: Request): Reply? = withContext(Dispatchers.IO) {
    try {
        newCall(request).awaitResponse().use { response ->
            Reply(response.code, response.body.string(), response.header("Retry-After")?.trim()?.toLongOrNull()?.times(1_000L))
        }
    } catch (_: IOException) {
        null
    }
}
