package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Update
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.settings.ChoiceRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.SkippedSourcesKey
import com.programmersbox.animeworldtv.settings.StepRow
import com.programmersbox.animeworldtv.settings.SwitchRow
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.shell.goToUpdateErrors
import com.programmersbox.animeworldtv.updates.OverviewOptionsKey
import com.programmersbox.datastore.MediaCheckerNetworkType
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.presentation.settings.notifications.NotificationSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.updatesources.UpdateSourcesViewModel
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private fun hours(count: Long) = if (count == 1L) "1 hour" else "$count hours"

private val MediaCheckerNetworkType.label
    get() = when (this) {
        MediaCheckerNetworkType.Connected -> "Any"
        // Android only asks whether the network is metered
        MediaCheckerNetworkType.Unmetered -> "On Wi-Fi or Ethernet"
        MediaCheckerNetworkType.Metered -> "On mobile data"
    }

internal object UpdatesSection : SectionContent {
    @Composable
    override fun state(): String? = koinInject<NewSettingsHandling>().mediaCheckerSettings.stored { asFlow() }?.let {
        when {
            !it.shouldRun -> "Off"
            it.interval == 1L -> "Every hour"
            else -> "Every ${hours(it.interval)}"
        }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val viewModel = koinViewModel<NotificationSettingsViewModel>()
        val navActions = checkNotNull(LocalNav3Actions.current)
        val save = rememberSave()
        val checks = viewModel.mediaCheckerSettings.stored { asFlow() }
        val failed = viewModel.state.collectAsState().value?.failedSources ?: 0
        val sources by koinViewModel<UpdateSourcesViewModel>().rows.collectAsState()
        val skipped = sources?.count { it.skipped }
        SettingsRows(
            if (checks == null) emptyList() else listOfNotNull(
                SwitchRow(
                    key = "checks",
                    title = "Check for new episodes",
                    detail = "Looks for new episodes of your favorites, also while the app is closed",
                    icon = Icons.Default.Update,
                    on = checks.shouldRun,
                    onChange = viewModel::updateShouldCheck,
                ),
                StepRow(
                    key = "interval",
                    title = "Check every",
                    icon = Icons.Default.Schedule,
                    value = hours(checks.interval),
                    onStep = { up -> viewModel.stepInterval(up) },
                ).takeIf { checks.shouldRun },
                ChoiceRow(
                    key = "network",
                    title = "Network",
                    icon = Icons.Default.NetworkCheck,
                    // No TV has mobile data, but the choice can come from a phone
                    options = MediaCheckerNetworkType.entries.filter { it != MediaCheckerNetworkType.Metered || it == checks.networkType },
                    selected = checks.networkType,
                    label = { it.label },
                ) { type -> save { viewModel.mediaCheckerSettings.run { set(get().copy(networkType = type)) } } }.takeIf { checks.shouldRun },
                OpenRow(
                    key = "skipped",
                    title = "Skipped sources",
                    icon = Icons.Default.Rule,
                    value = when (skipped) {
                        null -> null
                        0 -> "None"
                        else -> "$skipped"
                    },
                ) { navActions.navigate(SkippedSourcesKey) },
                OpenRow(
                    key = "errors",
                    title = "Update check errors",
                    icon = Icons.Default.ErrorOutline,
                    value = when (failed) {
                        0 -> "None"
                        1 -> "1 source"
                        else -> "$failed sources"
                    },
                    onClick = navActions::goToUpdateErrors,
                ),
                OpenRow(
                    key = "overview",
                    title = "Daily overview",
                    detail = "What you watched the day before",
                    icon = Icons.Default.Today,
                ) { navActions.navigate(OverviewOptionsKey) },
                OpenRow(
                    key = "reset",
                    title = "Reset update checks",
                    detail = "Cancels a check that is stuck and plans the next one anew",
                    icon = Icons.Default.RestartAlt,
                ) {
                    viewModel.pruneWork()
                    viewModel.restartUpdateChecks()
                }.takeIf { checks.shouldRun },
            ),
            modifier,
        )
    }
}
