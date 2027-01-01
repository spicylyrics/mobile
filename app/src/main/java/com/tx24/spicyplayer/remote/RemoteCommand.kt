package com.tx24.spicyplayer.remote

import kotlin.math.abs

internal sealed interface RemoteCommand {
    data object Play : RemoteCommand
    data object Pause : RemoteCommand
    data object Next : RemoteCommand
    data object Previous : RemoteCommand
    data class Seek(val positionMs: Long) : RemoteCommand
}

/** This playback, [elapsedMs] later. */
internal fun RemotePlayback.after(elapsedMs: Long): RemotePlayback = if (!isPlaying) this else {
    copy(positionMs = (positionMs + elapsedMs).let { if (track.durationMs > 0L) it.coerceAtMost(track.durationMs) else it })
}

/** A song that should be playing has run to its end. */
internal val RemotePlayback.ended: Boolean get() = isPlaying && track.durationMs > 0L && positionMs >= track.durationMs

/** What [now] turns into once Spotify has taken this command; null when only Spotify can say. */
internal fun RemoteCommand.applied(now: RemotePlayback): RemotePlayback? = when (this) {
    RemoteCommand.Play -> now.copy(isPlaying = true)
    RemoteCommand.Pause -> now.copy(isPlaying = false)
    is RemoteCommand.Seek -> now.copy(positionMs = positionMs)
    RemoteCommand.Next, RemoteCommand.Previous -> null
}

/**
 * Whether [answer] already shows this command, sent while [before] was on. Spotify answers with the
 * old state for a moment after it takes one.
 */
internal fun RemoteCommand.shownBy(before: RemotePlayback, answer: RemotePlayback): Boolean = when (this) {
    RemoteCommand.Play -> answer.isPlaying
    RemoteCommand.Pause -> !answer.isPlaying
    is RemoteCommand.Seek -> answer.track != before.track || abs(answer.positionMs - positionMs) < SEEK_SLACK_MS
    // Previous starts the same song over once it's a few seconds in.
    RemoteCommand.Next, RemoteCommand.Previous -> answer.track != before.track || answer.positionMs < SONG_START_MS
}

private const val SEEK_SLACK_MS = 4_000L
private const val SONG_START_MS = 5_000L
