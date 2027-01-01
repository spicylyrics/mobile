package com.tx24.spicyplayer.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tx24.spicyplayer.BuildConfig
import com.tx24.spicyplayer.R
import com.tx24.spicyplayer.remote.LinkStatus
import com.tx24.spicyplayer.remote.LinkTone
import com.tx24.spicyplayer.remote.RemoteLink
import com.tx24.spicyplayer.remote.RemoteState
import com.tx24.spicyplayer.remote.SPOTIFY_REDIRECT
import com.tx24.spicyplayer.remote.SignInFailure
import com.tx24.spicyplayer.remote.SpotifyRemote
import com.tx24.spicyplayer.remote.clientIdIn
import com.tx24.spicyplayer.remote.clockTime
import com.tx24.spicyplayer.remote.status
import com.tx24.spicyplayer.ui.components.DescriptionStyle
import com.tx24.spicyplayer.ui.components.LocalSettingsQuery
import com.tx24.spicyplayer.ui.components.LocalUiAnimations
import com.tx24.spicyplayer.ui.components.Searchable
import com.tx24.spicyplayer.ui.components.SettingRow
import com.tx24.spicyplayer.ui.components.SettingsSection
import com.tx24.spicyplayer.ui.components.SpicyButton
import com.tx24.spicyplayer.ui.components.SpicySelect
import com.tx24.spicyplayer.ui.components.SpicyTextField
import com.tx24.spicyplayer.ui.components.outlinedCard
import com.tx24.spicyplayer.ui.theme.SpicyColors
import com.tx24.spicyplayer.ui.theme.SpicyMotion
import com.tx24.spicyplayer.ui.theme.SpicySpacing
import com.tx24.spicyplayer.ui.theme.SpicyType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/*
 * Settings → Advanced → Spotify on other devices: signing in to Spotify, so the lyrics can follow
 * what it plays elsewhere (remote/), and how that stands.
 */

private const val DASHBOARD_URL = "https://developer.spotify.com/dashboard"
private const val BAD_CLIENT_ID = "That isn't a Client ID"

/** The page's card on Advanced, with how the connection stands under its name. */
@Composable
internal fun SpotifyRemoteCard() {
    val context = LocalContext.current
    val state by remember { SpotifyRemote.get(context) }.state.collectAsState()
    SubPageCard {
        SubPageRow(SettingsPage.SpotifyRemote, Icons.Rounded.Devices, state.link.status { clockTime(context, it) }?.title ?: "Not set up")
    }
}

/** What the page can do. */
internal class SpotifyRemoteActions(
    val connect: () -> Unit = {},
    val openAgain: () -> Unit = {},
    val cancel: () -> Unit = {},
    val retry: () -> Unit = {},
    val disconnect: () -> Unit = {},
    val useClientId: (String) -> Unit = {},
    val openDashboard: () -> Unit = {},
    val showDevice: (PlayingOnPosition) -> Unit = {},
)

@Composable
internal fun SpotifyRemoteContent(settings: AppSettings) {
    val context = LocalContext.current
    val remote = remember { SpotifyRemote.get(context) }
    val state by remote.state.collectAsState()
    val actions = remember(remote, settings) {
        fun open(page: String) {
            if (!openInBrowser(context, page)) remote.noBrowser()
        }
        SpotifyRemoteActions(
            connect = { open(remote.connect()) },
            openAgain = { open(remote.waitingPage()) },
            cancel = remote::cancelSignIn,
            retry = remote::retry,
            disconnect = remote::disconnect,
            useClientId = remote::useClientId,
            openDashboard = { openUrl(context, DASHBOARD_URL) },
            showDevice = { settings.playingOn = it },
        )
    }
    SpotifyRemotePage(state, builtInClientId = BuildConfig.SPOTIFY_CLIENT_ID.isNotBlank(), settings.playingOn, actions)
}

/** The page for one [state]; [builtInClientId] is whether this build brings a Client ID of its own. */
@Composable
internal fun SpotifyRemotePage(state: RemoteState, builtInClientId: Boolean, playingOn: PlayingOnPosition, actions: SpotifyRemoteActions) {
    val context = LocalContext.current
    Searchable("Spotify on other devices", "Computer", "Mac", "Connect", "Status", "Web API") {
        state.link.status { clockTime(context, it) }?.let { StatusCard(it, state.link, actions) }
    }
    Searchable("How this works", "Spotify Connect", "Privacy", "Computer", "TV", "Speaker") {
        HowItWorks(folded = state.link != RemoteLink.NotSetUp)
    }
    when (state.link) {
        RemoteLink.NotSetUp -> if (builtInClientId) {
            ConnectRow("Connect Spotify", enabled = true, actions)
            OtherApp(state, actions)
        } else {
            SetupSteps(state, actions)
        }
        RemoteLink.Waiting, RemoteLink.Declined, is RemoteLink.Failed, RemoteLink.Expired -> OtherApp(state, actions)
        is RemoteLink.Connected, RemoteLink.Offline, is RemoteLink.Paused, RemoteLink.Refused, RemoteLink.BadClient -> {
            SettingRow(
                label = "Show the device",
                description = "On touch puts it by the timeline, Always under the artist.",
                icon = Icons.Rounded.Devices,
            ) {
                SpicySelect(
                    value = playingOn.name,
                    options = PlayingOnPosition.entries.map { it.name },
                    labels = PlayingOnPosition.entries.map { it.label },
                    onChange = { actions.showDevice(PlayingOnPosition.valueOf(it)) },
                )
            }
            Account(state, actions)
        }
    }
    // Spotify's own logo, unaltered: white on a dark page and 70 wide, its smallest allowed size.
    if (LocalSettingsQuery.current.isBlank()) {
        Box(Modifier.fillMaxWidth().padding(top = SpicySpacing.S5, bottom = SpicySpacing.S1), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.spotify_full_logo_white), contentDescription = "Spotify", modifier = Modifier.width(70.dp))
        }
    }
}

/** What the page is about, in four short answers; [folded] behind a row once that's known. */
@Composable
private fun HowItWorks(folded: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    val animate = LocalUiAnimations.current
    Column(Modifier.fillMaxWidth().padding(vertical = SpicySpacing.S2).outlinedCard(tinted = !folded)) {
        if (folded) {
            GroupRow(
                Icons.AutoMirrored.Rounded.HelpOutline, "How this works", "What it does, and what it can see",
                trailing = if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                expanded = open,
            ) { open = !open }
        }
        AnimatedVisibility(
            visible = !folded || open,
            enter = if (animate) expandVertically(tween(SpicyMotion.MODAL_MS, easing = SpicyMotion.Modal)) + fadeIn(tween(SpicyMotion.FAST_MS)) else EnterTransition.None,
            exit = if (animate) shrinkVertically(tween(SpicyMotion.FAST_MS, easing = SpicyMotion.Standard)) + fadeOut(tween(SpicyMotion.FAST_MS)) else ExitTransition.None,
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(SpicySpacing.S3)) {
                Answer(Icons.Rounded.Devices, "What it does", "Lyrics follow Spotify Connect: music playing on your computer, TV or speaker.")
                Answer(
                    Icons.Rounded.Smartphone, "Why it's needed",
                    "Spicy normally reads the Spotify app on this phone, but that can stop updating when the music plays elsewhere.",
                )
                Answer(Icons.Rounded.Sync, "How it works", "While lyrics are on screen, Spicy asks Spotify every few seconds what your account is playing.")
                Answer(
                    Icons.Rounded.Lock, "What it can do",
                    "See the song, its position and the device, and play, pause, skip or seek. It never sees your password.",
                )
            }
        }
    }
}

@Composable
private fun Answer(icon: ImageVector, title: String, text: String) = StatusText(icon, SpicyColors.TextSecondary, title, text)

@Composable
private fun OtherApp(state: RemoteState, actions: SpotifyRemoteActions) {
    MoreOptions("Use a different Spotify app") { SetupSteps(state, actions) }
}

@Composable
private fun SetupSteps(state: RemoteState, actions: SpotifyRemoteActions) {
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf(state.ownClientId) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2000)
            copied = false
        }
    }
    val clientId = clientIdIn(typed)
    SettingRow(
        label = "1. Open the Spotify dashboard",
        description = "Sign in and tap Create app. Any name works. You need Spotify Premium.",
        icon = Icons.AutoMirrored.Rounded.OpenInNew,
    ) { SpicyButton("Open", onClick = actions.openDashboard, external = true) }
    SettingRow(
        label = "2. Copy the redirect link",
        description = "Paste it into Redirect URIs on that page, then save: $SPOTIFY_REDIRECT",
        icon = Icons.Rounded.Link,
    ) {
        SpicyButton(if (copied) "Copied" else "Copy", onClick = {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Redirect link", SPOTIFY_REDIRECT))
            copied = clipboard != null
        })
    }
    SettingRow(
        label = "3. Paste your Client ID",
        description = "It's on your app's page. Don't paste the client secret.",
        icon = Icons.Rounded.Key,
        stacked = true,
    ) {
        val wrong = typed.isNotBlank() && clientId == null
        SpicyTextField(
            typed,
            {
                typed = it
                actions.useClientId(clientIdIn(it).orEmpty())
            },
            placeholder = "32 numbers and letters",
            modifier = Modifier.fillMaxWidth().semantics { if (wrong) error(BAD_CLIENT_ID) },
            keyboard = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Ascii, ImeAction.Done),
            notice = if (!wrong) null else {
                {
                    // The keyboard is up while it's typed in, and would hide this.
                    val intoView = remember { BringIntoViewRequester() }
                    LaunchedEffect(Unit) { intoView.bringIntoView() }
                    StatusText(
                        Icons.Rounded.ErrorOutline, SpicyColors.StatusDanger, BAD_CLIENT_ID,
                        "It has 32 characters: numbers and the letters a to f. Copy it from your app's page.",
                        Modifier.bringIntoViewRequester(intoView).padding(SpicySpacing.S3).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            },
        )
    }
    ConnectRow("4. Connect Spotify", enabled = clientId != null, actions)
}

@Composable
private fun ConnectRow(label: String, enabled: Boolean, actions: SpotifyRemoteActions) {
    SettingRow(
        label = label,
        description = "Opens your browser. Sign in there and tap Agree.",
        icon = Icons.AutoMirrored.Rounded.Login,
    ) { SpicyButton("Connect", onClick = actions.connect, enabled = enabled) }
}

@Composable
private fun Account(state: RemoteState, actions: SpotifyRemoteActions) {
    SettingsSection("Account") {
        state.signInEndsMs?.let { ends ->
            SettingRow(
                label = "Sign in again by ${longDate(ends)}",
                description = "Spotify ends every sign-in after 6 months.",
                icon = Icons.Rounded.EventBusy,
            ) { SpicyButton("Sign in", onClick = actions.connect) }
        }
        SettingRow(
            label = "Disconnect",
            description = "Forgets the sign-in on this phone. Your Client ID stays.",
            icon = Icons.Rounded.PersonOff,
        ) { SpicyButton("Disconnect", onClick = actions.disconnect) }
    }
}

private fun RemoteLink.icon(): ImageVector = when (this) {
    RemoteLink.Waiting -> Icons.Rounded.HourglassTop
    is RemoteLink.Connected -> Icons.Rounded.CheckCircle
    RemoteLink.Expired -> Icons.Rounded.EventBusy
    RemoteLink.Offline -> Icons.Rounded.WifiOff
    is RemoteLink.Paused -> Icons.Rounded.Schedule
    RemoteLink.Refused -> Icons.Rounded.PersonOff
    RemoteLink.BadClient -> Icons.Rounded.Key
    is RemoteLink.Failed -> if (why == SignInFailure.Offline) Icons.Rounded.WifiOff else Icons.Rounded.Block
    RemoteLink.Declined, RemoteLink.NotSetUp -> Icons.Rounded.Block
}

@Composable
private fun LinkTone.color(): Color = when (this) {
    LinkTone.Info -> SpicyColors.StatusInfo
    LinkTone.Success -> SpicyColors.StatusSuccess
    LinkTone.Warning -> SpicyColors.StatusWarning
    LinkTone.Danger -> SpicyColors.StatusDanger
}

/** How the connection stands, with what can be done about it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusCard(status: LinkStatus, link: RemoteLink, actions: SpotifyRemoteActions) {
    val buttons: (@Composable () -> Unit)? = when (link) {
        RemoteLink.Waiting -> {
            {
                SpicyButton("Open again", onClick = actions.openAgain, external = true)
                SpicyButton("Cancel", onClick = actions.cancel)
            }
        }
        RemoteLink.Declined, is RemoteLink.Failed -> {
            { SpicyButton("Try again", onClick = actions.connect) }
        }
        RemoteLink.Expired -> {
            { SpicyButton("Sign in", onClick = actions.connect) }
        }
        RemoteLink.Refused -> {
            {
                SpicyButton("Open dashboard", onClick = actions.openDashboard, external = true)
                SpicyButton("Try again", onClick = actions.retry)
            }
        }
        RemoteLink.BadClient -> {
            { SpicyButton("Open dashboard", onClick = actions.openDashboard, external = true) }
        }
        RemoteLink.NotSetUp, is RemoteLink.Connected, RemoteLink.Offline, is RemoteLink.Paused -> null
    }
    Column(Modifier.fillMaxWidth().padding(vertical = SpicySpacing.S2).outlinedCard(tinted = true).padding(14.dp)) {
        StatusText(
            link.icon(), status.tone.color(), status.title, status.description,
            // Read out when it changes, but not for every next song.
            Modifier.semantics { if (link !is RemoteLink.Connected) liveRegion = LiveRegionMode.Polite },
        )
        if (buttons != null) {
            // Lined up under the text, past the icon; one under the other where they don't fit.
            FlowRow(
                Modifier.padding(start = 32.dp, top = SpicySpacing.S3),
                horizontalArrangement = Arrangement.spacedBy(SpicySpacing.S2),
                verticalArrangement = Arrangement.spacedBy(SpicySpacing.S2),
            ) { buttons() }
        }
    }
}

/** An icon, a short title and an explanation, read out as one. */
@Composable
private fun StatusText(icon: ImageVector, tint: Color, title: String, text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(SpicySpacing.S3)) {
        Icon(icon, null, tint = tint, modifier = Modifier.padding(top = 1.dp).size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = SpicyType.Body.copy(fontWeight = FontWeight.Medium))
            Text(text, style = DescriptionStyle)
        }
    }
}

/** Opens [url] in the browser even where the Spotify app takes links to Spotify's sign-in page; false when nothing could. */
private fun openInBrowser(context: Context, url: String): Boolean {
    val page = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    val inBrowser = Intent(page).apply {
        selector = Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE)
    }
    return listOf(inBrowser, page).any { runCatching { context.startActivity(it) }.isSuccess }
}

/** "24 June 2027", in the phone's own order. */
private fun longDate(atMs: Long): String =
    SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "d MMMM yyyy"), Locale.getDefault()).format(Date(atMs))
