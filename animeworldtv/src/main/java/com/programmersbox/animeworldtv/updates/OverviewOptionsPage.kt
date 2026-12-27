package com.programmersbox.animeworldtv.updates

import android.Manifest
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Today
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.settings.RowInset
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.StepRow
import com.programmersbox.animeworldtv.settings.SwitchRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.kmpuiviews.presentation.dailyoverview.settings.DailyOverviewSettingsViewModel
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

/** The page behind "Options" of the daily overview. */
@Serializable
data object OverviewOptionsKey : NavKey

private const val DAY_MINUTES = 24 * 60
private const val STEP_MINUTES = 15

/** The next quarter of an hour, also from a time between two that the phone has set. */
internal fun stepTime(minuteOfDay: Int, up: Boolean): Int {
    val quarter = if (up) minuteOfDay / STEP_MINUTES + 1 else (minuteOfDay + STEP_MINUTES - 1) / STEP_MINUTES - 1
    return (quarter * STEP_MINUTES).mod(DAY_MINUTES)
}

@Composable
fun OverviewOptionsPage(viewModel: DailyOverviewSettingsViewModel = koinViewModel()) {
    val prefs = viewModel.prefs.collectAsState().value
    val context = LocalContext.current
    val timeFormat = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")
    fun canNotify() = NotificationManagerCompat.from(context).areNotificationsEnabled()
    var canNotify by remember { mutableStateOf(canNotify()) }
    val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { canNotify = canNotify() }
    // It can change in the settings of the TV
    LifecycleResumeEffect(Unit) {
        canNotify = canNotify()
        onPauseOrDispose {}
    }
    Column(Modifier.padding(top = TvSizes.SafeY)) {
        Text(
            "Daily overview",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = TvSizes.ContentStart, bottom = 8.dp),
        )
        SettingsRows(
            rows = if (prefs == null) emptyList() else listOfNotNull(
                SwitchRow(
                    key = "enabled",
                    title = "Use daily overview",
                    detail = "Adds “Yesterday” to Updates",
                    icon = Icons.Default.Today,
                    on = prefs.enabled,
                    onChange = viewModel::setEnabled,
                ),
                SwitchRow(
                    key = "notify",
                    title = "Send a morning summary",
                    detail = if (prefs.notify && !canNotify) {
                        "Android doesn't let AnimeWorld show notifications"
                    } else {
                        "As a notification, on TVs that show those of apps"
                    },
                    icon = Icons.Default.Notifications,
                    on = prefs.notify,
                    onChange = { on ->
                        viewModel.setNotify(on)
                        if (on && !canNotify && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                ).takeIf { prefs.enabled },
                StepRow(
                    key = "time",
                    title = "Time",
                    detail = "When the summary arrives each morning",
                    icon = Icons.Default.Schedule,
                    value = LocalTime.of(prefs.minuteOfDay / 60, prefs.minuteOfDay % 60).format(timeFormat),
                    // The view model has the last step before this row shows it
                    onStep = { up -> viewModel.prefs.value?.let { viewModel.setTime(stepTime(it.minuteOfDay, up)) } },
                ).takeIf { prefs.enabled && prefs.notify },
                SwitchRow(
                    key = "quiet",
                    title = "Skip quiet days",
                    detail = "No summary if nothing was watched and nothing is new",
                    icon = Icons.Default.DoNotDisturbOn,
                    on = prefs.skipQuiet,
                    onChange = viewModel::setSkipQuiet,
                ).takeIf { prefs.enabled && prefs.notify },
            ),
            modifier = Modifier.padding(start = TvSizes.ContentStart - RowInset, end = TvSizes.SafeX - RowInset),
        )
    }
}
