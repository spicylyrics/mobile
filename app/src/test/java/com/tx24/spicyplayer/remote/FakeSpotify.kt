package com.tx24.spicyplayer.remote

import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/** Answers requests from a list instead of the network, and keeps what was asked. */
internal class FakeSpotify {
    private class Answer(val status: Int, val body: String, val retryAfter: String?)

    private val answers = ArrayDeque<Answer?>()
    private var player: Answer? = null
    private var commands: Answer? = null
    /** Runs as each request arrives, on its own thread; blocking there holds the answer back. */
    @Volatile var onRequest: (Request) -> Unit = {}
    /** Added to from the network's threads while a test reads it. */
    val requests: MutableList<Request> = CopyOnWriteArrayList()

    val client: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request()
        onRequest(chain.request())
        val command = chain.request().url.host == "api.spotify.com" && chain.request().method != "GET"
        val answer = when {
            command && commands != null -> commands
            answers.isNotEmpty() -> answers.removeFirst()
            else -> player
        } ?: throw IOException("no network")
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(answer.status).message("fake").body(answer.body.toResponseBody())
            .apply { answer.retryAfter?.let { header("Retry-After", it) } }
            .build()
    }.build()

    fun answer(status: Int, body: String = "", retryAfter: String? = null) = apply { answers += Answer(status, body, retryAfter) }

    fun noNetwork() = apply { answers += null }

    /** What's answered once the list has run out; no network until this is called. */
    fun always(status: Int, body: String = "", retryAfter: String? = null) = apply { player = Answer(status, body, retryAfter) }

    /** What every command is answered, whatever the list says. */
    fun commands(status: Int, retryAfter: String? = null) = apply { commands = Answer(status, "", retryAfter) }

    fun form(index: Int): Map<String, String> =
        (requests[index].body as FormBody).let { form -> (0 until form.size).associate { form.name(it) to form.value(it) } }
}

internal class FakeStore(override var tokens: SpotifyTokens? = null) : SpotifyStore {
    override var pending: PendingSignIn? = null
    override var expired = false
}

internal const val CLIENT_ID = "0123456789abcdef0123456789abcdef"
internal const val NOW = 1_000_000_000L

internal fun tokens(access: String = "access-1", untilMs: Long = NOW + 3_600_000) =
    SpotifyTokens(CLIENT_ID, access, untilMs, "refresh-1", NOW - 1_000)
