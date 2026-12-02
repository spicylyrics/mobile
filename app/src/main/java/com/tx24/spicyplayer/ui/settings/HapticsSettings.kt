package com.tx24.spicyplayer.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.runtime.Composable
import com.tx24.spicyplayer.ui.components.SettingsSection
import com.tx24.spicyplayer.ui.components.ToggleRow

/** Device → Haptics: touch feedback. */
@Composable
internal fun HapticsSection(settings: AppSettings) {
    SettingsSection("Haptics") {
        ToggleRow(
            label = "Touch haptics",
            checked = settings.touchHaptics,
            onCheckedChange = { settings.touchHaptics = it },
            description = "Tick on buttons, switches, sliders and gestures. Your phone's touch feedback setting applies too.",
            icon = Icons.Rounded.Vibration,
        )
    }
}
