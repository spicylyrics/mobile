package com.tx24.spicyplayer.remote

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The app's own media session, filled with what Spotify plays on another device, so the lyrics
 * follow it like any player's. It's marked as playing remotely: a player on this phone goes first.
 */
internal class BridgeSession(
    private val context: Context,
    private val scope: CoroutineScope,
    private val loadCover: suspend (url: String) -> Bitmap?,
    private val onCommand: (RemoteCommand) -> Unit,
) {
    private var session: MediaSession? = null
    private var coverJob: Job? = null
    private var shown: RemoteTrack? = null

    /** Shows [playback] as it was at [atMs] (`elapsedRealtime`). */
    fun show(playback: RemotePlayback, atMs: Long) {
        val session = this.session ?: open().also { this.session = it }
        if (playback.track != shown) {
            shown = playback.track
            session.setMetadata(playback.track.metadata())
            addCover(playback.track)
        }
        val state = if (playback.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(ACTIONS)
                .setState(state, playback.positionMs, if (playback.isPlaying) 1f else 0f, atMs)
                .build(),
        )
        if (!session.isActive) session.isActive = true
    }

    /** Nothing is playing. */
    fun hide() {
        session?.isActive = false
    }

    fun close() {
        coverJob?.cancel()
        session?.release()
        session = null
        shown = null
    }

    /** The cover follows as a picture: the home screen widget doesn't load addresses. */
    private fun addCover(track: RemoteTrack) {
        coverJob?.cancel()
        val url = track.artUrl ?: return
        coverJob = scope.launch {
            val cover = loadCover(url) ?: return@launch
            if (shown == track) session?.setMetadata(track.metadata(cover))
        }
    }

    private fun open() = MediaSession(context, "SpotifyRemote").apply {
        @Suppress("DEPRECATION") // Needed before Android 8.
        setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
        setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_FIXED, 0, 0) {})
        setCallback(
            object : MediaSession.Callback() {
                override fun onPlay() = onCommand(RemoteCommand.Play)
                override fun onPause() = onCommand(RemoteCommand.Pause)
                override fun onSkipToNext() = onCommand(RemoteCommand.Next)
                override fun onSkipToPrevious() = onCommand(RemoteCommand.Previous)
                override fun onSeekTo(pos: Long) = onCommand(RemoteCommand.Seek(pos))
            },
            Handler(Looper.getMainLooper()),
        )
    }

    private fun RemoteTrack.metadata(cover: Bitmap? = null) = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, title)
        .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
        .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
        .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
        .apply {
            id?.let { putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "spotify:track:$it") }
            artUrl?.let { putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, it) }
            cover?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) }
        }
        .build()

    private companion object {
        const val ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO
    }
}
