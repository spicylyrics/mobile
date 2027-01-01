package com.tx24.spicyplayer.ui.settings

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tx24.spicyplayer.remote.ALL_LINKS
import com.tx24.spicyplayer.remote.CLIENT_ID
import com.tx24.spicyplayer.remote.RemoteLink
import com.tx24.spicyplayer.remote.RemoteState
import com.tx24.spicyplayer.remote.SignInFailure
import com.tx24.spicyplayer.remote.status
import com.tx24.spicyplayer.ui.components.LocalUiAnimations
import com.tx24.spicyplayer.ui.theme.LocalSpicyPalette
import com.tx24.spicyplayer.ui.theme.SpicyBrand
import com.tx24.spicyplayer.ui.theme.SpicyPalette
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Spotify page in every state it can be in; each is also drawn to `build/outputs/screens`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h1500dp-420dpi")
class SpotifyRemotePageTest {
    @get:Rule val compose = createComposeRule()

    private val pressed = mutableListOf<String>()
    private val actions = SpotifyRemoteActions(
        connect = { pressed += "connect" },
        openAgain = { pressed += "openAgain" },
        cancel = { pressed += "cancel" },
        retry = { pressed += "retry" },
        disconnect = { pressed += "disconnect" },
        useClientId = { pressed += "id:$it" },
        openDashboard = { pressed += "dashboard" },
    )

    private var link by mutableStateOf<RemoteLink>(RemoteLink.NotSetUp)
    private var builtIn by mutableStateOf(true)
    private var textScale by mutableStateOf(1f)
    private var palette by mutableStateOf(SpicyPalette.Purple)

    @Composable
    private fun Screen() {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalSpicyPalette provides palette,
            LocalUiAnimations provides false,
            LocalDensity provides Density(density.density, textScale),
        ) {
            Column(Modifier.testTag("page").fillMaxWidth().background(SpicyBrand.Purple.fieldDeep).padding(16.dp)) {
                key(link, builtIn) {
                    SpotifyRemotePage(RemoteState(link, ownClientId = "", signInEndsMs = 1_813_968_000_000), builtIn, PlayingOnPosition.OnTouch, actions)
                }
            }
        }
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        val folder = File(System.getProperty("screens") ?: return).apply { mkdirs() }
        val picture = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap()
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun button(text: String) = compose.onNode(hasClickAction() and SemanticsMatcher("says $text") { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    })

    @Test fun everyStateIsExplainedAndHasTheLogoOnce() {
        compose.setContent { Screen() }
        ALL_LINKS.forEachIndexed { i, state ->
            link = state
            compose.waitForIdle()
            val status = state.status { "irrelevant" }
            if (status != null && state !is RemoteLink.Paused) {
                compose.onNodeWithText(status.title).assertExists("$state")
                compose.onNodeWithText(status.description).assertExists("$state")
            }
            compose.onAllNodesWithContentDescription("Spotify").assertCountEquals(1)
            shoot("%02d-%s".format(i, state.toString().replace(Regex("[^A-Za-z]+"), "-").trim('-').take(48)))
        }
    }

    @Test fun everyStateOffersWhatHelps() {
        compose.setContent { Screen() }
        val expected = mapOf(
            RemoteLink.NotSetUp to listOf("Connect" to "connect"),
            RemoteLink.Waiting to listOf("Open again" to "openAgain", "Cancel" to "cancel"),
            RemoteLink.Declined to listOf("Try again" to "connect"),
            RemoteLink.Failed(SignInFailure.NoBrowser) to listOf("Try again" to "connect"),
            RemoteLink.Connected("Song", "A", "Mac", playing = true) to listOf("Sign in" to "connect", "Disconnect" to "disconnect"),
            RemoteLink.Expired to listOf("Sign in" to "connect"),
            RemoteLink.Offline to listOf("Disconnect" to "disconnect"),
            RemoteLink.Paused(0) to listOf("Disconnect" to "disconnect"),
            RemoteLink.Refused to listOf("Open dashboard" to "dashboard", "Try again" to "retry", "Disconnect" to "disconnect"),
            RemoteLink.BadClient to listOf("Open dashboard" to "dashboard", "Disconnect" to "disconnect"),
        )
        expected.forEach { (state, buttons) ->
            link = state
            compose.waitForIdle()
            pressed.clear()
            buttons.forEach { (label, _) -> button(label).performClick() }
            assertEquals("$state", buttons.map { it.second }, pressed)
        }
    }

    @Test fun aWrongClientIdSaysSoAtItsField() {
        builtIn = false
        compose.setContent { Screen() }
        shoot("20-setup")
        button("Connect").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("https://developer.spotify.com/da")
        compose.onNodeWithText("That isn't a Client ID").assertExists()
        compose.onNode(hasSetTextAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, "That isn't a Client ID"))
        button("Connect").assertIsNotEnabled()
        assertEquals("never stored", "id:", pressed.last())
        shoot("21-setup-wrong-client-id")
    }

    @Test fun aRightClientIdLetsYouConnect() {
        builtIn = false
        compose.setContent { Screen() }
        compose.onNode(hasSetTextAction()).performTextInput(CLIENT_ID.uppercase())
        compose.onAllNodesWithText("That isn't a Client ID").assertCountEquals(0)
        assertEquals("id:$CLIENT_ID", pressed.last())
        button("Connect").assertIsEnabled().performClick()
        assertEquals("connect", pressed.last())
        shoot("22-setup-right-client-id")
    }

    @Test fun theExplanationFoldsAndSaysWhetherItsOpen() {
        link = RemoteLink.Connected("High and Dry", "Radiohead", "MacBook Pro", playing = true)
        compose.setContent { Screen() }
        compose.onAllNodesWithText("Why it's needed").assertCountEquals(0)
        button("How this works").assert(hasStateDescription("Collapsed")).performClick()
        button("How this works").assert(hasStateDescription("Expanded"))
        compose.onNodeWithText("Why it's needed").assertExists()
        shoot("30-connected-explained")
    }

    @Test fun largeTextStillFits() {
        textScale = 2f
        link = RemoteLink.Refused
        compose.setContent { Screen() }
        listOf("Open dashboard", "Try again", "Disconnect").forEach { label ->
            val page = compose.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot
            val bounds = button(label).fetchSemanticsNode().boundsInRoot
            assertTrue("$label runs off the page: $bounds in $page", bounds.right <= page.right && bounds.width > 0f)
        }
        shoot("40-refused-large-text")
        builtIn = false
        link = RemoteLink.NotSetUp
        shoot("41-setup-large-text")
    }

    @Test fun theClassicThemeIsReadableToo() {
        palette = SpicyPalette.Neutral
        link = RemoteLink.Offline
        compose.setContent { Screen() }
        shoot("50-offline-classic")
    }
}
