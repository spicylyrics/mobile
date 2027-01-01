package com.tx24.spicyplayer.remote

/**
 * How long after [result] to ask Spotify again; null to stop asking.
 *
 * [pausedForMs] is how long the current pause has lasted when [result] was answered. A fresh pause
 * is asked about at the playing rate so a resume is seen quickly; once it has lasted
 * [FRESH_PAUSE_MS], or while nothing is playing, asking slows to [IDLE_MS]. Paused asking is
 * therefore never faster than playing asking.
 */
internal fun nextPollMs(result: ApiResult, commandJustSent: Boolean, pausedForMs: Long? = null): Long? = when (result) {
    is ApiResult.Playback -> {
        val playback = result.value
        when {
            commandJustSent -> SOON_MS
            playback == null -> IDLE_MS
            playback.isPlaying -> {
                val leftMs = playback.track.durationMs - playback.positionMs
                // Well past the end, the length is wrong or unknown: asking at once would never stop.
                if (leftMs < -END_SLACK_MS) PLAYING_MS else (leftMs.coerceAtLeast(0L) + SOON_MS).coerceAtMost(PLAYING_MS)
            }
            pausedForMs != null && pausedForMs < FRESH_PAUSE_MS -> PLAYING_MS
            else -> IDLE_MS
        }
    }
    is ApiResult.Wait -> result.millis
    ApiResult.Offline -> OFFLINE_MS
    ApiResult.SignedOut, ApiResult.Refused, ApiResult.BadClient -> null
}

private const val PLAYING_MS = 3_000L
private const val IDLE_MS = 10_000L
private const val FRESH_PAUSE_MS = 60_000L
private const val OFFLINE_MS = 5_000L
private const val END_SLACK_MS = 2_000L

/** After a command, and after a song's end: long enough for Spotify to have caught up. */
private const val SOON_MS = 500L
