package com.programmersbox.anime.shared.videoplayer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.awt.LocalAwtWindow
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRoute
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSetting
import com.programmersbox.anime.shared.videoplayer.upscaling.desktopUpscalingSupport
import com.programmersbox.datastore.asState
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroup
import com.programmersbox.kmpuiviews.presentation.components.settings.PreferenceSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.SwitchSetting
import com.programmersbox.kmpuiviews.utils.LocalNavActions

/** Desktop's Player group on the Content & Reading screen: style picker with live preview, subtitles, blur. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DesktopPlayerSettings() {
    val navigationActions = LocalNavActions.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        CategoryGroup {
            item { PlayerStyleInlinePicker(PlayerPreviewDefaults.Desktop) }
        }
        CategoryGroup {
            item {
                val window = LocalAwtWindow.current as? ComposeWindow
                val support = remember(window) { desktopUpscalingSupport(window?.renderApi) }
                UpscalingSetting(support, isPhone = false)
            }
        }
        CategoryGroup {
            item {
                PreferenceSetting(
                    settingTitle = { Text("Subtitles") },
                    summaryValue = { Text("Size, color and outline") },
                    settingIcon = { Icon(Icons.Default.Subtitles, null, modifier = Modifier.fillMaxSize()) },
                    onClick = { navigationActions.navigate(SubtitleSettingsRoute) },
                )
            }
            item {
                var blur by videoPlayerBlur.asState()
                SwitchSetting(
                    settingTitle = { Text("Video player blur") },
                    summaryValue = { Text("Blur the player's bars with your blur kind") },
                    settingIcon = { Icon(Icons.Default.BlurOn, null, modifier = Modifier.fillMaxSize()) },
                    value = blur,
                    updateValue = { blur = it },
                )
            }
        }
    }
}
