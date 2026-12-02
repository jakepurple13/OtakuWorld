package com.programmersbox.kmpuiviews.presentation.settings.notifications

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Battery1Bar
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.PublishedWithChanges
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import org.koin.compose.koinInject
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.datastore.MediaCheckerNetworkType
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroup
import com.programmersbox.kmpuiviews.presentation.components.settings.ListSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.PreferenceSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.ShowWhen
import com.programmersbox.kmpuiviews.presentation.components.settings.SliderSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.SwitchSetting
import com.programmersbox.kmpuiviews.presentation.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.repository.WorkInfoKmp
import com.programmersbox.kmpuiviews.utils.LocalItemDao
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeFormat
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.are_you_sure_delete_notifications
import otakuworld.kmpuiviews.generated.resources.are_you_sure_stop_checking
import otakuworld.kmpuiviews.generated.resources.check_for_periodic_updates
import otakuworld.kmpuiviews.generated.resources.clear_update_queue
import otakuworld.kmpuiviews.generated.resources.clear_update_queue_summary
import otakuworld.kmpuiviews.generated.resources.cleared
import otakuworld.kmpuiviews.generated.resources.delete_notifications_summary
import otakuworld.kmpuiviews.generated.resources.delete_saved_notifications_title
import otakuworld.kmpuiviews.generated.resources.deleted_notifications
import otakuworld.kmpuiviews.generated.resources.last_update_check_time
import otakuworld.kmpuiviews.generated.resources.no
import otakuworld.kmpuiviews.generated.resources.notification_settings
import otakuworld.kmpuiviews.generated.resources.ok
import otakuworld.kmpuiviews.generated.resources.uc_errors_title
import otakuworld.kmpuiviews.generated.resources.yes

@Composable
fun NotificationSettings(
    viewModel: NotificationSettingsViewModel = koinViewModel(),
) {
    // Temporary while the ViewModel moves to NotificationSettingsState; Task 4 rebuilds this screen.
    SettingsScaffold(title = stringResource(Res.string.notification_settings)) {}
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorkInfoItem(
    workInfo: WorkInfoKmp,
    title: String,
    dateFormat: DateTimeFormat<LocalDateTime>,
) {
    PreferenceSetting(
        settingTitle = { Text(title) },
        summaryValue = {
            Column(Modifier.animateContentSize()) {
                Text(dateFormat.format(workInfo.nextScheduleTimeMillis))
                Text(workInfo.state)
                Text(workInfo.source)
                if (workInfo.progress != null && workInfo.max != null) {
                    if (workInfo.progress == 0) {
                        LinearWavyProgressIndicator()
                    } else {
                        val animatedProgress by animateFloatAsState(workInfo.progress.toFloat() / workInfo.max.toFloat())
                        LinearWavyProgressIndicator(progress = { animatedProgress })
                    }
                }
            }
        },
        endIcon = {
            if (workInfo.progress != null && workInfo.max != null) {
                Text("${workInfo.progress}/${workInfo.max}")
            }
        }
    )
}
