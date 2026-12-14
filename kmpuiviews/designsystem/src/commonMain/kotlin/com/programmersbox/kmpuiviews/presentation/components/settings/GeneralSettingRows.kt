package com.programmersbox.kmpuiviews.presentation.components.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionSupported
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.cancel
import otakuworld.kmpuiviews.generated.resources.theme_cb_deuteranopia
import otakuworld.kmpuiviews.generated.resources.theme_cb_needs_android_12
import otakuworld.kmpuiviews.generated.resources.theme_cb_none
import otakuworld.kmpuiviews.generated.resources.theme_cb_protanopia
import otakuworld.kmpuiviews.generated.resources.theme_cb_tritanopia

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun ColorBlindTypeSettings(handling: NewSettingsHandling) {
    var colorBlindType by handling.rememberColorBlindType()

    ListSetting(
        settingTitle = { Text("Color Blindness") },
        settingIcon = { Icon(Icons.Default.ColorLens, null, modifier = Modifier.fillMaxSize()) },
        value = colorBlindType,
        updateValue = { it, d ->
            d.value = false
            colorBlindType = it
        },
        options = ColorBlindnessType.entries,
        summaryValue = {
            Text(
                // Correction needs Android 12 or newer; below that a picked type does nothing.
                if (!colorVisionSupported()) {
                    stringResource(Res.string.theme_cb_needs_android_12)
                } else {
                    when (colorBlindType) {
                        ColorBlindnessType.None -> stringResource(Res.string.theme_cb_none)
                        ColorBlindnessType.Protanopia -> stringResource(Res.string.theme_cb_protanopia)
                        ColorBlindnessType.Deuteranopia -> stringResource(Res.string.theme_cb_deuteranopia)
                        ColorBlindnessType.Tritanopia -> stringResource(Res.string.theme_cb_tritanopia)
                    }
                }
            )
        },
        confirmText = { TextButton(onClick = { it.value = false }) { Text(stringResource(Res.string.cancel)) } },
        dialogTitle = { Text("Color Blindness") },
        dialogIcon = { Icon(Icons.Default.ColorLens, null) },
    )
}

@Composable
fun ExpressivenessSetting(handling: NewSettingsHandling) {
    var showExpressiveness by handling.rememberShowExpressiveness()
    SwitchSetting(
        settingTitle = { Text("Show Expressiveness") },
        settingIcon = { Icon(Icons.Default.Animation, null, modifier = Modifier.fillMaxSize()) },
        summaryValue = { Text("Have the animations be expressive!") },
        value = showExpressiveness,
        updateValue = { showExpressiveness = it }
    )
}
