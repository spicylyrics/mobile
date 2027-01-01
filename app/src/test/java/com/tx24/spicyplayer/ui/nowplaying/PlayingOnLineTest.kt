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
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tx24.spicyplayer.R
import com.tx24.spicyplayer.ui.components.LocalUiAnimations
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The quiet device line under the artists or by the timeline. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h400dp-420dpi")
class PlayingOnLineTest {
    @get:Rule val compose = createComposeRule()

    private var width by mutableStateOf(320.dp)
    private var opened = 0
    private val style = TextStyle(fontSize = 11.sp, lineHeight = 14.3.sp, color = Color.White)

    private fun shoot(name: String) {
        compose.waitForIdle()
        val folder = File(System.getProperty("screens") ?: return).apply { mkdirs() }
        val picture = compose.onNodeWithTag("screen").captureToImage().asAndroidBitmap()
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(playingOn: PlayingOn?) {
        compose.setContent {
            CompositionLocalProvider(LocalUiAnimations provides false) {
                Box(Modifier.testTag("screen").size(411.dp, 60.dp).background(Color(0xFF1B1B22))) {
                    PlayingOnLine(playingOn, style, 11.sp, Modifier.size(width, 40.dp))
                }
            }
        }
    }

    @Test fun leadsWithSpotifyThenNamesTheDevice() {
        val line = playingOn("Living Room MacBook Air", headerAlpha = null) { opened++ }
        val spotify = RuntimeEnvironment.getApplication().getString(R.string.spotify)
        assertEquals("Living Room MacBook Air", line.text)
        assertEquals("Living Room MacBook Air", line.short)
        show(line)
        compose.onNodeWithText("Living Room MacBook Air").assertIsDisplayed().assert(hasClickAction()).performClick()
        compose.onNodeWithContentDescription(spotify).assertIsDisplayed()
        assertEquals(1, opened)
        shoot("playing-on-full")
    }

    @Test fun aNarrowLineKeepsTheLogoAndEllipsizesTheNameIfNeeded() {
        val spotify = RuntimeEnvironment.getApplication().getString(R.string.spotify)
        width = 180.dp
        show(playingOn("Living Room MacBook Air", headerAlpha = null) {})
        compose.onNodeWithText("Living Room MacBook Air").assertIsDisplayed()
        compose.onNodeWithContentDescription(spotify).assertIsDisplayed()
        shoot("playing-on-short")
    }

    @Test fun noDeviceNameSaysSpotifyConnect() {
        val line = playingOn(" ", headerAlpha = null) {}
        assertEquals("Spotify Connect", line.text)
        assertEquals("Spotify Connect", line.short)
        assertNull(line.headerAlpha)
    }
}
