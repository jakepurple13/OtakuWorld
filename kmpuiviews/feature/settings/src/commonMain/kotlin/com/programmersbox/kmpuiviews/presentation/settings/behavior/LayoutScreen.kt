package com.programmersbox.kmpuiviews.presentation.settings.behavior

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.MiddleNavigationAction
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.rememberFloatingNavigation
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.presentation.settings.general.DetailPaneSettings
import com.programmersbox.kmpuiviews.presentation.settings.general.GridTypeSettings
import com.programmersbox.kmpuiviews.presentation.settings.general.NavigationBarSettings
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LayoutScreen(
    composeSettingsDsl: ComposeSettingsDsl = koinInject(),
) {
    val handling: NewSettingsHandling = koinInject()

    val grid by handling.rememberGridChoice()
    val listDetail by handling.rememberShowListDetail()
    val floating by rememberFloatingNavigation()
    val middle by handling.rememberMiddleNavigationAction()
    val multipleActions by handling.rememberMiddleMultipleActions()

    // On short screens (landscape phones) a pinned preview would leave no room for the settings.
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val pinPreview = windowHeight >= 600.dp

    val preview: @Composable () -> Unit = {
        LayoutPreview(
            grid = grid,
            listDetail = listDetail,
            floating = floating,
            middle = middle,
            multiple = multipleActions.takeIf { middle == MiddleNavigationAction.Multiple },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }

    SettingsScaffold(
        title = "Layout",
        // On tall screens the preview lives in the top bar so it stays pinned while the settings scroll.
        topBar = { scrollBehavior ->
            Column {
                TopAppBar(
                    title = { Text("Layout") },
                    navigationIcon = { BackButton() },
                    scrollBehavior = scrollBehavior,
                )
                if (pinPreview) preview()
            }
        },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!pinPreview) preview()
        GridTypeSettings(handling = handling)
        DetailPaneSettings(handling = handling)
        NavigationBarSettings(handling = handling)

        composeSettingsDsl.layoutSettings()
    }
}
