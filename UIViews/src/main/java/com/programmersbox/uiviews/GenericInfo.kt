package com.programmersbox.uiviews

import androidx.compose.runtime.Composable
import com.programmersbox.kmpuiviews.PlatformGenericInfo
import com.programmersbox.kmpuiviews.presentation.components.settings.ScreensaverTypeSettings
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.plus
import org.koin.compose.koinInject

interface GenericInfo : PlatformGenericInfo {
    @Composable
    override fun AccountSettings() {

    }

    @Composable
    override fun ProfileIcon(): String = ""

    override fun composeCustomPreferences(): ComposeSettingsDsl.() -> Unit = super.composeCustomPreferences() + {
        layoutSettings {
            ScreensaverTypeSettings(handling = koinInject())
        }
    }
}
