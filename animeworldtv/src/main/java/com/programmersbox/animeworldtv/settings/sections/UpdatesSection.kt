package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Update
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import com.programmersbox.animeworldtv.ui.NotificationAccess
import com.programmersbox.animeworldtv.ui.NotificationPagePanel
import com.programmersbox.animeworldtv.ui.rememberNotificationAccess
import com.programmersbox.animeworldtv.updates.OverviewOptionsKey
import com.programmersbox.datastore.MediaCheckerNetworkType
import com.programmersbox.datastore.MediaCheckerSettings
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.presentation.settings.notifications.NotificationSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.updatesources.UpdateSourcesViewModel
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.NotificationChannels
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** How long a reset waits until the checks are on again. */
private const val RESET_MILLIS = 15_000L

private fun hours(count: Long) = if (count == 1L) "1 hour" else "$count hours"

/** How often they run. */
internal val MediaCheckerSettings.summary
    get() = when {
        !shouldRun -> "Off"
        interval == 1L -> "Every hour"
        else -> "Every ${hours(interval)}"
    }

private val MediaCheckerNetworkType.label
    get() = when (this) {
        MediaCheckerNetworkType.Connected -> "Any"
        // Android only asks whether the network is metered
        MediaCheckerNetworkType.Unmetered -> "On Wi-Fi or Ethernet"
        MediaCheckerNetworkType.Metered -> "On mobile data"
    }

/** Turning it on or off is all: what plans the checks follows the setting. */
internal fun checksRow(isOn: Boolean, onChange: (Boolean) -> Unit) = SwitchRow(
    key = "checks",
    title = "Check for new episodes",
    detail = "Looks for new episodes of your favorites, also while the app is closed",
    icon = Icons.Default.Update,
    on = isOn,
    onChange = onChange,
)

internal fun intervalRow(title: String, checks: MediaCheckerSettings, onStep: (up: Boolean) -> Unit) = StepRow(
    key = "interval",
    title = title,
    icon = Icons.Default.Schedule,
    value = hours(checks.interval),
    onStep = onStep,
)

/** Goes with a `NotificationPagePanel`. */
internal fun notificationsRow(access: NotificationAccess, onClick: () -> Unit = { access.ask() }) = OpenRow(
    key = "notifications",
    title = "Show notifications",
    detail = access.hint ?: "On TVs that show those of apps. New episodes are in Updates either way.",
    icon = Icons.Default.Notifications,
    value = if (access.isAllowed) "Allowed" else "Not allowed",
    announces = true,
    onClick = onClick,
)

internal object UpdatesSection : SectionContent {
    @Composable
    override fun state(): String? = koinInject<NewSettingsHandling>().mediaCheckerSettings.stored { asFlow() }?.summary

    @Composable
    override fun Content(modifier: Modifier) {
        val viewModel = koinViewModel<NotificationSettingsViewModel>()
        val navActions = checkNotNull(LocalNav3Actions.current)
        val save = rememberSave()
        val checks = viewModel.mediaCheckerSettings.stored { asFlow() }
        val failed = viewModel.state.collectAsState().value?.failedSources ?: 0
        val sources by koinViewModel<UpdateSourcesViewModel>().rows.collectAsState()
        // A reset turns the checks off and on again. The rows stay meanwhile, or focus would leave the one that was pressed.
        var isResetting by remember { mutableStateOf(false) }
        // They can still be off then, and its row stays for another try
        var hasFailed by remember { mutableStateOf(false) }
        val isOn = checks?.shouldRun == true || isResetting
        val isOnNow by rememberUpdatedState(checks?.shouldRun == true)
        val scope = rememberCoroutineScope()
        val notifier = koinInject<InAppNotifier>()
        val skipped = sources?.count { it.skipped }
        val access = rememberNotificationAccess(NotificationChannels.Otaku)
        SettingsRows(
            if (checks == null) emptyList() else listOfNotNull(
                checksRow(isOn) {
                    isResetting = false
                    hasFailed = false
                    viewModel.updateShouldCheck(it)
                },
                notificationsRow(access).takeIf { isOn },
                intervalRow("Check every", checks, viewModel::stepInterval).takeIf { isOn },
                ChoiceRow(
                    key = "network",
                    title = "Network",
                    icon = Icons.Default.NetworkCheck,
                    // No TV has mobile data, but the choice can come from a phone
                    options = MediaCheckerNetworkType.entries.filter { it != MediaCheckerNetworkType.Metered || it == checks.networkType },
                    selected = checks.networkType,
                    label = { it.label },
                ) { type -> save { viewModel.mediaCheckerSettings.run { set(get().copy(networkType = type)) } } }.takeIf { isOn },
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
                    if (isResetting) return@OpenRow
                    val wasOn = isOnNow
                    isResetting = true
                    scope.launch {
                        try {
                            val isDone = withTimeoutOrNull(RESET_MILLIS) {
                                viewModel.pruneWork()
                                // After a reset that failed the checks are off, and the shared one does nothing then
                                if (wasOn) viewModel.restartUpdateChecks().join() else viewModel.updateShouldCheck(true)
                                snapshotFlow { isOnNow }.first { it }
                            }
                            hasFailed = isDone == null
                            if (hasFailed) notifier.error("Couldn't reset the update checks") else notifier.success("Update checks were reset")
                        } finally {
                            isResetting = false
                        }
                    }
                }.takeIf { isOn || hasFailed },
            ),
            modifier,
        )
        NotificationPagePanel(access)
    }
}
