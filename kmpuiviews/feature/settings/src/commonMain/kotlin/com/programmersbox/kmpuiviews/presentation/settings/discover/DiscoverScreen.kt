package com.programmersbox.kmpuiviews.presentation.settings.discover

import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.kmpuiviews.presentation.components.settings.settingsTitleKey
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Web
import androidx.compose.material.icons.outlined.BackHand
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupScope
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DiscoverScreen(
    composeSettingsDsl: ComposeSettingsDsl = koinInject(),
) {
    val navActions = LocalNavActions.current

    SettingsScaffold(
        title = "Discover",
        titleKey = settingsTitleKey(Screen.Settings.Discover, LocalWindowSizeClass.current.widthSizeClass),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CategoryGroupListItem {
            discoverPaths(navActions)

            segmentedListItem(
                content = { Text("URL Opener") },
                leadingContent = { Icon(Icons.Default.Web, null) },
                onClick = { navActions.navigate(Screen.UrlOpener) },
            )
            segmentedListItem(
                content = { Text("Tips & Gestures") },
                supportingContent = { Text("Hidden presses and swipes") },
                leadingContent = { Icon(Icons.Outlined.BackHand, null) },
                onClick = { navActions.navigate(Screen.TipsScreen) },
            )
            apply(composeSettingsDsl.discoverSettings)
        }
    }
}

expect fun CategoryGroupScope.discoverPaths(navActions: NavigationActions)