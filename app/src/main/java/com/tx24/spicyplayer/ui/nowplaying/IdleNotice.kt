package com.tx24.spicyplayer.ui.nowplaying

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.tx24.spicyplayer.remote.RemoteLink
import com.tx24.spicyplayer.remote.SpotifyRemote
import com.tx24.spicyplayer.remote.clockTime
import com.tx24.spicyplayer.remote.idleHint

/** The notice while no song is on: that it waits, and under it anything that stops Spotify Connect. */
@Composable
internal fun IdleNotice(modifier: Modifier, bottomPx: () -> Float, compact: Boolean) {
    val context = LocalContext.current
    val remote by remember { SpotifyRemote.get(context) }.state.collectAsState()
    IdleNotice(remote.link, modifier, bottomPx, compact)
}

@Composable
internal fun IdleNotice(link: RemoteLink, modifier: Modifier, bottomPx: () -> Float, compact: Boolean) {
    val context = LocalContext.current
    val hint = link.idleHint { clockTime(context, it) }
    LyricsNotice("Waiting for a song", modifier, body = hint, bottomPx = bottomPx, compact = compact)
}
