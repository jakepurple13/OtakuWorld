package com.programmersbox.kmpuiviews.presentation.settings.notifications

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroup
import com.programmersbox.kmpuiviews.presentation.components.settings.PreferenceSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.SwitchSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.are_you_sure_stop_checking
import otakuworld.kmpuiviews.generated.resources.cleared
import otakuworld.kmpuiviews.generated.resources.no
import otakuworld.kmpuiviews.generated.resources.notification_settings
import otakuworld.kmpuiviews.generated.resources.ns_activity
import otakuworld.kmpuiviews.generated.resources.ns_reset_summary
import otakuworld.kmpuiviews.generated.resources.ns_reset_title
import otakuworld.kmpuiviews.generated.resources.ns_restore_summary
import otakuworld.kmpuiviews.generated.resources.ns_restore_title
import otakuworld.kmpuiviews.generated.resources.ns_schedule
import otakuworld.kmpuiviews.generated.resources.yes
import kotlin.time.Clock

@Composable
fun NotificationSettings(
    viewModel: NotificationSettingsViewModel = koinViewModel(),
) {
    val notifier = koinInject<InAppNotifier>()
    val navActions = LocalNavActions.current
    val scope = rememberCoroutineScope()
    val loaded by viewModel.state.collectAsStateWithLifecycle()
    var confirmStop by remember { mutableStateOf(false) }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(stringResource(Res.string.are_you_sure_stop_checking)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateShouldCheck(false)
                        confirmStop = false
                    }
                ) { Text(stringResource(Res.string.yes)) }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text(stringResource(Res.string.no)) } }
        )
    }

    SettingsScaffold(
        title = stringResource(Res.string.notification_settings),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Nothing until settings load, so nothing animates from a placeholder state.
        val state = loaded ?: return@SettingsScaffold
        NotificationHeroCard(
            state = state,
            dateFormat = viewModel.timeFormatter,
            onToggle = { if (it) viewModel.updateShouldCheck(true) else confirmStop = true },
            onCheckNow = viewModel::checkManually,
            onViewErrors = { navActions.navigate(Screen.UpdateCheckErrors) },
            modifier = Modifier.padding(horizontal = 12.dp),
        )

        AnimatedVisibility(
            visible = state.checksOn,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                SectionLabel(stringResource(Res.string.ns_schedule))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(24.dp),
                ) {
                    val nextCheck = state.nextCheck
                        ?: Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                    CheckDial(
                        intervalHours = state.intervalHours,
                        firstHour = nextCheck.hour + nextCheck.minute / 60f,
                        running = state.running,
                        onStep = viewModel::stepInterval,
                    )
                }
                ConditionTiles(
                    networkType = state.networkType,
                    requiresCharging = state.requiresCharging,
                    requiresBatteryNotLow = state.requiresBatteryNotLow,
                    onNetwork = viewModel::cycleNetwork,
                    onCharging = viewModel::updateRequiresCharging,
                    onBattery = viewModel::updateRequiresBatteryNotLow,
                )
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 12.dp),
        ) {
            SectionLabel(stringResource(Res.string.ns_activity))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(24.dp),
            ) {
                ActivityLog(
                    entries = state.activity,
                    dateFormat = viewModel.dateTimeFormatter,
                    onOpenErrors = { navActions.navigate(Screen.UpdateCheckErrors) },
                )
            }
        }

        CategoryGroup {
            item {
                SwitchSetting(
                    settingTitle = { Text(stringResource(Res.string.ns_restore_title)) },
                    settingIcon = { Icon(Icons.Default.PowerSettingsNew, null) },
                    summaryValue = { Text(stringResource(Res.string.ns_restore_summary)) },
                    value = viewModel.notifyOnBoot.rememberPreference().value,
                    updateValue = { scope.launch { viewModel.notifyOnBoot.set(it) } }
                )
            }

            if (viewModel.canPruneWork && state.checksOn) {
                item {
                    PreferenceSetting(
                        settingTitle = { Text(stringResource(Res.string.ns_reset_title)) },
                        summaryValue = { Text(stringResource(Res.string.ns_reset_summary)) },
                        settingIcon = { Icon(Icons.Default.DeleteSweep, null) },
                        modifier = Modifier.clickable(
                            indication = ripple(),
                            interactionSource = null
                        ) {
                            scope.launch {
                                viewModel.pruneWork()
                                viewModel.restartUpdateChecks()
                                notifier.success(getString(Res.string.cleared))
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, top = 4.dp),
    )
}
