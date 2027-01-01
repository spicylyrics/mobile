package com.tx24.spicyplayer.remote

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.Log
import com.tx24.spicyplayer.BuildConfig
import com.tx24.spicyplayer.network.data.counted
import com.tx24.spicyplayer.ui.nowplaying.loadSessionArtwork
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/** How the connection to Spotify stands, as Settings shows it. */
internal sealed interface RemoteLink {
    data object NotSetUp : RemoteLink
    /** The browser has the sign-in page open. */
    data object Waiting : RemoteLink
    data object Declined : RemoteLink
    /** A sign-in didn't finish. */
    data class Failed(val why: SignInFailure) : RemoteLink
    /** [song] is null when nothing is playing, or while [checking] what is. */
    data class Connected(val song: String?, val artist: String, val device: String, val playing: Boolean, val checking: Boolean = false) : RemoteLink
    data object Expired : RemoteLink
    data object Offline : RemoteLink
    /** Over Spotify's request limit until [untilMs] (wall clock). */
    data class Paused(val untilMs: Long) : RemoteLink
    data object Refused : RemoteLink
    data object BadClient : RemoteLink

    /** Which one it is, without what it holds: for logs and reports. */
    val name: String get() = toString().substringBefore('(')
}

internal enum class SignInFailure { Unfinished, Offline, NoBrowser }

internal data class RemoteState(
    val link: RemoteLink,
    /** The Client ID the user typed in; blank for the built-in one. */
    val ownClientId: String,
    /** When Spotify ends the sign-in; null when signed out. */
    val signInEndsMs: Long?,
) {
    /** The Client ID in use; blank when there is none yet. */
    val clientId: String get() = ownClientId.ifBlank { BuildConfig.SPOTIFY_CLIENT_ID }
}

/** What Spotify's servers say is on: the song's ID, or null for no song (or one without an ID). */
internal data class Following(val trackId: String?)

/**
 * Follows what Spotify plays on the account's other devices while the lyrics screen shows, by asking
 * Spotify's servers, and passes it on as a media session ([BridgeSession]). Main thread only.
 */
internal class SpotifyRemote internal constructor(
    private val context: Context,
    private val http: OkHttpClient = OkHttpClient.Builder().counted().callTimeout(10, TimeUnit.SECONDS).build(),
    loadCover: suspend (String) -> Bitmap? = { loadSessionArtwork(context, null, it, COVER_PX)?.bitmap },
) {
    private class Seen(val playback: RemotePlayback, val atMs: Long)
    private class Sent(val command: RemoteCommand, val before: RemotePlayback, val atMs: Long)

    private val prefs = SpotifyPrefs(context)
    private val auth = SpotifyAuth(prefs, http, System::currentTimeMillis)
    private val api = SpotifyApi(auth, http, SystemClock::elapsedRealtime)
    private val scope = MainScope()
    private val bridge = BridgeSession(context, scope, loadCover, ::send)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val mutableMessages = Channel<String>(Channel.BUFFERED)
    private val mutableState = MutableStateFlow(RemoteState(storedLink(), prefs.ownClientId, signInEnds()))

    private var visible = false
    private var loop: Job? = null
    private var last: Seen? = null
    private var sent: Sent? = null
    /** When the current pause was first seen (`elapsedRealtime`); null while playing or idle. */
    private var pausedSinceMs: Long? = null
    /** Polls that still follow quickly after a command. */
    private var quickChecks = 0
    /** Spotify said once that nothing is on, right after a song. */
    private var gap = false
    private var failures = 0
    private var waitUntil = 0L

    val state: StateFlow<RemoteState> = mutableState.asStateFlow()

    /** Short notes for the lyrics screen, once per problem. */
    val messages: Flow<String> = mutableMessages.receiveAsFlow()

    val signedIn: Boolean get() = prefs.tokens != null

    fun start() {
        visible = true
        follow()
    }

    fun stop() {
        visible = false
        stopAsking()
        forget()
        bridge.close()
    }

    fun useClientId(clientId: String) {
        prefs.ownClientId = clientId
        mutableState.value = mutableState.value.copy(ownClientId = clientId)
    }

    /** Starts a sign-in; returns the page to open. */
    fun connect(): String = auth.begin(mutableState.value.clientId).also { if (!signedIn) show(RemoteLink.Waiting) }

    /** The page of the sign-in that's waiting, to open again. */
    fun waitingPage(): String = prefs.pending?.let(auth::authorizeUrl) ?: connect()

    fun cancelSignIn() {
        prefs.pending = null
        show(storedLink())
    }

    /** The sign-in page couldn't be opened. */
    fun noBrowser() {
        prefs.pending = null
        failSignIn(RemoteLink.Failed(SignInFailure.NoBrowser))
    }

    /** Takes the link the browser came back with. */
    fun finish(redirect: String) {
        scope.launch {
            val result = auth.finish(redirect)
            Log.i(TAG, "sign-in: $result")
            when (result) {
                SignIn.Ignored -> return@launch
                SignIn.Done -> {
                    show(storedLink())
                    follow()
                    mutableMessages.trySend("Spotify connected")
                }
                SignIn.Declined -> failSignIn(RemoteLink.Declined)
                SignIn.Failed -> failSignIn(RemoteLink.Failed(SignInFailure.Unfinished))
                SignIn.Offline -> failSignIn(RemoteLink.Failed(SignInFailure.Offline))
            }
        }
    }

    /** Signing in again early may not work out: the old sign-in still does then. */
    private fun failSignIn(link: RemoteLink) {
        if (signedIn) mutableMessages.trySend("That sign-in didn't finish. You're still connected.") else show(link)
    }

    fun disconnect() {
        stopAsking()
        auth.signOut()
        forget()
        show(storedLink())
    }

    /** Asks Spotify again after an error that stopped it. */
    fun retry() = follow()

    private fun stopAsking() {
        loop?.cancel()
        loop = null
    }

    private fun follow() {
        stopAsking()
        if (!visible || !signedIn) return
        // Signing in again doesn't lift a long wait.
        val waitMs = waitUntil - SystemClock.elapsedRealtime()
        if (waitMs >= LONG_WAIT_MS) show(RemoteLink.Paused(System.currentTimeMillis() + waitMs))
        loop = scope.launch {
            while (true) {
                delay((waitUntil - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                val result = api.playback()
                take(result)
                val pausedForMs = pausedFor(result)
                val next = nextPollMs(result, commandJustSent = quickChecks > 0 || gap, pausedForMs = pausedForMs) ?: break
                if (quickChecks > 0) quickChecks--
                if (withTimeoutOrNull(next) { wake.receive() } != null) {
                    delay(nextPollMs(result, commandJustSent = true, pausedForMs = pausedForMs) ?: break)
                }
            }
        }
    }

    private fun take(result: ApiResult) {
        if (result != ApiResult.Offline) failures = 0
        when (result) {
            is ApiResult.Playback -> take(result.value, (result.sentAtMs + result.receivedAtMs) / 2)
            is ApiResult.Wait -> {
                hold(result)
                val waitMs = waitUntil - SystemClock.elapsedRealtime()
                if (waitMs >= LONG_WAIT_MS) {
                    val until = System.currentTimeMillis() + waitMs
                    lose(RemoteLink.Paused(until), "Spotify's request limit was reached. Lyrics follow again at ${clockTime(context, until)}.")
                }
            }
            ApiResult.SignedOut -> lose(storedLink(), "Your Spotify sign-in ended. Sign in again in Settings › Advanced.".takeIf { prefs.expired })
            ApiResult.Refused -> lose(RemoteLink.Refused, "Spotify refused this account. See Settings › Advanced.")
            ApiResult.BadClient -> lose(RemoteLink.BadClient, "Spotify doesn't know your Client ID. See Settings › Advanced.")
            // One missed answer is nothing to report: the song plays on meanwhile.
            ApiResult.Offline -> if (++failures >= 2) {
                // Past its end there's no telling what's on, so it doesn't stay up as if it played.
                if (lastNow()?.ended == true) forget()
                show(RemoteLink.Offline)
            }
        }
    }

    /** Asks nothing until this wait is over, or a longer one from before. */
    private fun hold(wait: ApiResult.Wait) {
        Log.w(TAG, "told to wait ${wait.millis} ms, quota=${wait.quota}")
        waitUntil = maxOf(waitUntil, SystemClock.elapsedRealtime() + wait.millis)
    }

    private fun take(playback: RemotePlayback?, atMs: Long) {
        sent?.let { command ->
            val shows = playback != null && command.command.shownBy(command.before, playback)
            if (!shows && SystemClock.elapsedRealtime() - command.atMs < SETTLE_MS) {
                quickChecks = quickChecks.coerceAtLeast(1)
                return
            }
            sent = null
        }
        // Between two songs Spotify can say for a moment that nothing is on.
        if (playback == null && last != null && !gap) {
            gap = true
            return
        }
        gap = false
        notePaused(playback, atMs)
        last = playback?.let { Seen(it, atMs) }
        mutableFollowing.value = Following(playback?.track?.id)
        if (playback == null) bridge.hide() else bridge.show(playback, atMs)
        show(RemoteLink.Connected(playback?.track?.title, playback?.track?.artist.orEmpty(), playback?.deviceName.orEmpty(), playback?.isPlaying == true))
    }

    /** Starts the fresh-pause window when [playback] is paused, and clears it once playing or idle. */
    private fun notePaused(playback: RemotePlayback?, atMs: Long) {
        pausedSinceMs = if (playback != null && !playback.isPlaying) pausedSinceMs ?: atMs else null
    }

    /** How long the pause in [result] has lasted, or null when it isn't a paused answer. */
    private fun pausedFor(result: ApiResult): Long? {
        val playback = (result as? ApiResult.Playback)?.value ?: return null
        if (playback.isPlaying) return null
        val since = pausedSinceMs ?: return null
        return ((result.sentAtMs + result.receivedAtMs) / 2 - since).coerceAtLeast(0L)
    }

    internal fun send(command: RemoteCommand) {
        if (last == null) return
        if (SystemClock.elapsedRealtime() < waitUntil) {
            mutableMessages.trySend(SHORT_BREAK)
            return
        }
        scope.launch {
            val before = lastNow() ?: return@launch
            val asking = loop
            val result = api.command(command)
            val taken = result is ApiResult.Playback
            Log.i(TAG, "$command taken=$taken")
            // Left, signed out or started over meanwhile: this is about what's gone. A wait still counts,
            // and one for a sign-in that's still followed is shown too.
            if (loop !== asking && (loop == null || result !is ApiResult.Wait)) {
                if (result is ApiResult.Wait) hold(result)
                return@launch
            }
            when (result) {
                is ApiResult.Playback -> {}
                ApiResult.Refused -> mutableMessages.trySend("Spotify didn't allow that. Its controls need Spotify Premium.")
                // It may have worked all the same, so this doesn't say to try again: that could skip twice.
                ApiResult.Offline -> mutableMessages.trySend("Spotify didn't confirm that. It may not have worked.")
                is ApiResult.Wait -> {
                    take(result)
                    if (mutableState.value.link !is RemoteLink.Paused) mutableMessages.trySend(SHORT_BREAK)
                    // Drops the question that's still out, whose answer would undo this.
                    follow()
                    return@launch
                }
                ApiResult.SignedOut, ApiResult.BadClient -> {
                    stopAsking()
                    take(result)
                    return@launch
                }
            }
            val now = lastNow()
            if (taken && now != null) {
                val at = SystemClock.elapsedRealtime()
                sent = Sent(command, before, at)
                quickChecks = 2
                command.applied(now)?.let {
                    notePaused(it, at)
                    last = Seen(it, at)
                    bridge.show(it, at)
                }
            }
            wake.trySend(Unit)
        }
    }

    private fun lastNow(): RemotePlayback? = last?.let { it.playback.after(SystemClock.elapsedRealtime() - it.atMs) }

    /** Stops following because of [link], with [message] when that's news. */
    private fun lose(link: RemoteLink, message: String? = null) {
        forget()
        if (message != null && link::class != mutableState.value.link::class) mutableMessages.trySend(message)
        show(link)
    }

    private fun forget() {
        last = null
        sent = null
        pausedSinceMs = null
        quickChecks = 0
        gap = false
        mutableFollowing.value = null
        bridge.hide()
    }

    private fun show(link: RemoteLink) {
        if (link::class != mutableState.value.link::class) Log.i(TAG, "link: ${link.name}")
        mutableState.value = mutableState.value.copy(link = link, signInEndsMs = signInEnds())
    }

    private fun storedLink(): RemoteLink = when {
        signedIn -> RemoteLink.Connected(null, "", "", playing = false, checking = true)
        prefs.pending != null -> RemoteLink.Waiting
        prefs.expired -> RemoteLink.Expired
        else -> RemoteLink.NotSetUp
    }

    private fun signInEnds(): Long? = prefs.tokens?.let { it.signedInAtMs + SIGN_IN_LASTS_MS }

    companion object {
        private const val TAG = "SpotifyRemote"

        /** How long an answer that doesn't show a command yet is put down to Spotify catching up. */
        private const val SETTLE_MS = 2_500L

        private const val SHORT_BREAK = "Spotify needs a short break. Try again in a moment."

        /** Waits shorter than this pass without a word, unless they stop a command. */
        private const val LONG_WAIT_MS = 60_000L

        /** As large as Spotify's covers come. */
        private const val COVER_PX = 640

        /** Refreshing doesn't extend it: after this long, Spotify wants the user's OK again. */
        private val SIGN_IN_LASTS_MS = TimeUnit.DAYS.toMillis(180)

        private val mutableFollowing = MutableStateFlow<Following?>(null)

        /** What Spotify's servers say is on; null while they aren't being asked, or don't answer. */
        val following: StateFlow<Following?> = mutableFollowing.asStateFlow()

        @Volatile private var instance: SpotifyRemote? = null

        fun get(context: Context): SpotifyRemote =
            instance ?: synchronized(this) { instance ?: SpotifyRemote(context.applicationContext).also { instance = it } }
    }
}

/** [atMs] as the phone writes a time of day. */
internal fun clockTime(context: Context, atMs: Long): String = DateFormat.getTimeFormat(context).format(Date(atMs))
