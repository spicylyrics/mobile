package com.tx24.spicyplayer.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal sealed interface ApiResult {
    /** [value] is null when nothing is playing; the times are when the request left and was answered. */
    data class Playback(val value: RemotePlayback?, val sentAtMs: Long, val receivedAtMs: Long) : ApiResult
    /** Too many requests: none may be sent for [millis]. */
    data class Wait(val millis: Long, val quota: Boolean) : ApiResult
    data object SignedOut : ApiResult
    /** The account isn't on the Spotify app's list, or the app's owner has no Premium. */
    data object Refused : ApiResult
    data object BadClient : ApiResult
    data object Offline : ApiResult
}

/** Spotify's Web API, as far as following and controlling the playing device goes. */
internal class SpotifyApi(
    private val auth: SpotifyAuth,
    private val http: OkHttpClient,
    private val nowMs: () -> Long,
) {
    suspend fun playback(): ApiResult = send("GET", "")

    /**
     * Sends [command]. [ApiResult.Playback] means Spotify took it. It only takes them for Premium
     * accounts, so here [ApiResult.Refused] is about the command, not the account.
     */
    suspend fun command(command: RemoteCommand): ApiResult = when (command) {
        RemoteCommand.Play -> send("PUT", "play")
        RemoteCommand.Pause -> send("PUT", "pause")
        RemoteCommand.Next -> send("POST", "next")
        RemoteCommand.Previous -> send("POST", "previous")
        is RemoteCommand.Seek -> send("PUT", "seek", "position_ms" to command.positionMs.toString())
    }

    /** Any answer in the 200s is a [ApiResult.Playback]; a command's says nothing about the song. */
    private suspend fun send(method: String, path: String, vararg query: Pair<String, String>): ApiResult {
        val url = "https://api.spotify.com/v1/me/player".toHttpUrl().newBuilder()
            .apply { if (path.isNotEmpty()) addPathSegment(path) }
            .apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }
            .build()
        var rejected: String? = null
        repeat(2) {
            val token = when (val access = auth.accessToken(rejected)) {
                is Access.Token -> access.value
                is Access.Unavailable -> return access.retryAfterMs?.let { ApiResult.Wait(it, quota = false) } ?: ApiResult.Offline
                Access.SignedOut -> return ApiResult.SignedOut
                Access.BadClient -> return ApiResult.BadClient
            }
            val request = Request.Builder().url(url).header("Authorization", "Bearer $token")
                .method(method, if (method == "GET") null else ByteArray(0).toRequestBody())
                .build()
            val sentAt = nowMs()
            val reply = http.send(request) ?: return ApiResult.Offline
            val receivedAt = nowMs()
            when (reply.status) {
                in 200..299 -> return ApiResult.Playback(parsePlayback(reply.status, reply.body), sentAt, receivedAt)
                401 -> rejected = token
                403 -> return ApiResult.Refused
                429 -> {
                    val quota = jsonObject(reply.body)?.obj("error")?.text("reason") == "QUOTA_EXCEEDED"
                    return ApiResult.Wait(reply.retryAfterMs ?: if (quota) QUOTA_WAIT_MS else RATE_WAIT_MS, quota)
                }
                else -> return ApiResult.Offline
            }
        }
        // A brand-new token was refused too: only signing in again helps.
        auth.expire()
        return ApiResult.SignedOut
    }

    private companion object {
        /** How long to hold off when Spotify doesn't say. */
        const val RATE_WAIT_MS = 30_000L
        const val QUOTA_WAIT_MS = 3_600_000L
    }
}
