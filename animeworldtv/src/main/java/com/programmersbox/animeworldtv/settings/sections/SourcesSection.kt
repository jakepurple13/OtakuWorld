package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.shell.goToExtensions
import com.programmersbox.kmpmodels.SourceRepository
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
        SettingsRows(
            listOf(
                OpenRow(
                    key = "extensions",
                    title = "Extensions",
                    detail = "Install, update, remove",
                    icon = Icons.Default.Extension,
                    onClick = navActions::goToExtensions,
                )
            ),
            modifier,
        )
    }
}
