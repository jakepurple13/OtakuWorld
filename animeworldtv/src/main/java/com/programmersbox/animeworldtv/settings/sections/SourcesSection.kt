package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.extensions.ReposKey
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.SourceOrderKey
import com.programmersbox.animeworldtv.shell.goToExtensions
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.kmpmodels.KmpConfigurableApiService
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import org.koin.compose.koinInject

internal object SourcesSection : SectionContent {
    @Composable
    override fun state(): String {
        val sources by koinInject<SourceRepository>().sources.collectAsState()
        // One extension can have several
        val count = sources.distinctBy { it.packageName.ifBlank { it.name } }.size
        return if (count == 0) "No extensions" else "$count installed"
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val navActions = checkNotNull(LocalNav3Actions.current)
        val sources by koinInject<SourceRepository>().sources.collectAsState()
        val configurable = sources.map { it.apiService }.filter { it is KmpConfigurableApiService }.distinctBy { it.serviceName }
        var choosesSource by remember { mutableStateOf(false) }
        SettingsRows(
            listOfNotNull(
                OpenRow(
                    key = "extensions",
                    title = "Extensions",
                    detail = "Install, update, remove",
                    icon = Icons.Default.Extension,
                    onClick = navActions::goToExtensions,
                ),
                OpenRow(
                    key = "repos",
                    title = "Repos",
                    detail = "Aniyomi and CloudStream",
                    icon = Icons.Default.AddLink,
                ) { navActions.navigate(ReposKey) },
                OpenRow(
                    key = "order",
                    title = "Source order",
                    detail = "For Browse and Search",
                    icon = Icons.AutoMirrored.Filled.Sort,
                ) { navActions.navigate(SourceOrderKey) },
                OpenRow(
                    key = "preferences",
                    title = "Source preferences",
                    detail = "What a source itself lets you set",
                    icon = Icons.Default.Tune,
                ) { choosesSource = true }.takeIf { configurable.isNotEmpty() },
            ),
            modifier,
        )
        TvPanel(
            visible = choosesSource,
            title = "Source preferences",
            subtitle = null,
            items = configurable.sortedBy { it.displayName.lowercase() }.map {
                TvPanelItem(it.serviceName, it.displayName, icon = Icons.Default.Extension) {
                    navActions.navigate(Screen.SourcePreferences(it.serviceName))
                }
            },
            onDismiss = { choosesSource = false },
        )
    }
}
