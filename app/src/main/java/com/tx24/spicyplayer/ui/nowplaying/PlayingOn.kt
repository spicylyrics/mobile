package com.tx24.spicyplayer.ui.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.tx24.spicyplayer.R
import com.tx24.spicyplayer.ui.components.LocalUiAnimations
import com.tx24.spicyplayer.ui.theme.SpicyMotion

/**
 * The small line that says which device the music plays on, while it's followed through Spotify
 * Connect; [short] is for where that doesn't fit. It sits under the song in the header, or by the
 * timeline when [headerAlpha] is null.
 */
@Stable
class PlayingOn(val text: String, val short: String, val headerAlpha: (() -> Float)?, val onOpen: () -> Unit)

/** The device line for [device]; "Spotify Connect" when Spotify doesn't name one. */
internal fun playingOn(device: String, headerAlpha: (() -> Float)?, onOpen: () -> Unit) = PlayingOn(
    text = device.ifBlank { "Spotify Connect" },
    short = device.ifBlank { "Spotify Connect" },
    headerAlpha = headerAlpha,
    onOpen = onOpen,
)

/** The line to show now; null when the music isn't on another device, or the line is off. */
@Stable
class PlayingOnState {
    var current by mutableStateOf<PlayingOn?>(null)
}

val LocalPlayingOn = staticCompositionLocalOf { PlayingOnState() }

/**
 * [playingOn] as one quiet line, fading and making room as it comes and goes. It opens its settings
 * when tapped, but only while [active]: unseen, it leaves touches to what's under it.
 */
@Composable
internal fun PlayingOnLine(
    playingOn: PlayingOn?,
    style: TextStyle,
    size: TextUnit,
    modifier: Modifier = Modifier,
    active: () -> Boolean = { true },
) {
    // Kept while it fades out.
    var last by remember { mutableStateOf(playingOn) }
    if (playingOn != null && playingOn !== last) last = playingOn
    val shown = last ?: return
    val alpha = shown.headerAlpha ?: { 1f }
    val activeNow by rememberUpdatedState(active)
    val tappable by remember(shown) { derivedStateOf { activeNow() && alpha() > 0.5f } }
    val animate = LocalUiAnimations.current
    AnimatedVisibility(
        visible = playingOn != null,
        modifier = modifier,
        enter = if (animate) fadeIn(tween(SpicyMotion.SLOW_MS)) + expandVertically(tween(SpicyMotion.BASE_MS, easing = SpicyMotion.Standard)) else EnterTransition.None,
        exit = if (animate) fadeOut(tween(SpicyMotion.BASE_MS)) + shrinkVertically(tween(SpicyMotion.BASE_MS, easing = SpicyMotion.Standard)) else ExitTransition.None,
    ) {
        Row(
            Modifier
                .graphicsLayer { this.alpha = alpha() }
                .then(
                    if (tappable && playingOn != null) {
                        Modifier.clickable(
                            remember { MutableInteractionSource() }, indication = null, role = Role.Button,
                            onClickLabel = "Open its settings", onClick = shown.onOpen,
                        )
                    } else Modifier,
                )
                .padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val color = Color.White.copy(alpha = 0.6f)
            Icon(
                painterResource(R.drawable.spotify_icon_white),
                contentDescription = stringResource(R.string.spotify),
                modifier = Modifier.size(with(LocalDensity.current) { (size * 0.95f).toDp() }),
                tint = color,
            )
            var tight by remember(shown) { mutableStateOf(false) }
            Text(
                if (tight) shown.short else shown.text,
                modifier = Modifier.weight(1f, fill = false),
                style = style.copy(fontSize = size, lineHeight = size * 1.3f, color = color),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (it.hasVisualOverflow) tight = true },
            )
        }
    }
}
