package com.tx24.spicyplayer.ui.nowplaying

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.tx24.spicyplayer.remote.ALL_LINKS
import com.tx24.spicyplayer.remote.RemoteLink
import com.tx24.spicyplayer.remote.idleHint
import com.tx24.spicyplayer.ui.components.LocalUiAnimations
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the lyrics screen and the floating window say while no song is on. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h800dp-420dpi")
class IdleNoticeTest {
    @get:Rule val compose = createComposeRule()

    private var link by mutableStateOf<RemoteLink>(RemoteLink.NotSetUp)
    private var compact by mutableStateOf(false)

    private fun shoot(name: String) {
        val folder = File(System.getProperty("screens") ?: return).apply { mkdirs() }
        val picture = compose.onNodeWithTag("screen").captureToImage().asAndroidBitmap()
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun saysWhyThereIsNoSong() {
        compose.setContent {
            CompositionLocalProvider(LocalUiAnimations provides false) {
                Box(Modifier.testTag("screen").size(if (compact) 240.dp else 411.dp, if (compact) 135.dp else 420.dp).background(Color(0xFF1B1B22))) {
                    IdleNotice(link, Modifier, bottomPx = { 0f }, compact = compact)
                }
            }
        }
        ALL_LINKS.forEach { state ->
            link = state
            compact = false
            compose.waitForIdle()
            val hint = state.idleHint { "irrelevant" }
            compose.onNodeWithText("Waiting for a song").assertExists("$state")
            // A wait's hint has its own clock time on screen.
            if (hint != null && state !is RemoteLink.Paused) compose.onNodeWithText(hint).assertExists("$state")
            if (hint != null || state == RemoteLink.NotSetUp) shoot("lyrics-${state.name}")
            compact = true
            compose.waitForIdle()
            if (hint != null) {
                compose.onAllNodesWithText(hint).assertCountEquals(0)
                shoot("floating-${state.name}")
            }
        }
    }
}
