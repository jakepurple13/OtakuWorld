package com.programmersbox.kmpuiviews.presentation.settings.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.MediaCheckerNetworkType
import com.programmersbox.datastore.MediaCheckerSettings
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.DateTimeFormatHandler
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportStore
import com.programmersbox.kmpuiviews.repository.WorkRepository
import com.programmersbox.kmpuiviews.utils.DateTimeFormatItem
import com.programmersbox.kmpuiviews.utils.TimeFormatItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

data class NotificationSettingsState(
    val checksOn: Boolean = false,
    val intervalHours: Long = 1,
    val networkType: MediaCheckerNetworkType = MediaCheckerNetworkType.Connected,
    val requiresCharging: Boolean = false,
    val requiresBatteryNotLow: Boolean = false,
    val nextCheck: LocalDateTime? = null,
    val running: CheckProgress? = null,
    /** Null when there is no report yet. */
    val newCount: Int? = null,
    /** Null when there is no report yet. */
    val failedSources: Int? = null,
    val hasReport: Boolean = false,
    val activity: List<ActivityEntry> = emptyList(),
)

class NotificationSettingsViewModel(
    dataStoreHandling: DataStoreHandling,
    settingsHandling: NewSettingsHandling,
    dateTimeFormatHandler: DateTimeFormatHandler,
    workRepository: WorkRepository,
    updateCheckReportStore: UpdateCheckReportStore,
) : ViewModel(), WorkRepository by workRepository {

    val notifyOnBoot = settingsHandling.notifyOnReboot

    val mediaCheckerSettings = settingsHandling.mediaCheckerSettings

    val dateTimeFormatter by lazy {
        DateTimeFormatItem(dateTimeFormatHandler.is24HourTime())
    }

    val timeFormatter by lazy {
        TimeFormatItem(dateTimeFormatHandler.is24HourTime())
    }

    private val minuteTicker = flow {
        while (true) {
            emit(Clock.System.now())
            delay(60_000)
        }
    }

    /** Null until settings load, so the screen never animates from a placeholder "off" state. */
    val state: StateFlow<NotificationSettingsState?> = combine(
        mediaCheckerSettings.asFlow(),
        combine(
            // Desktop's allWorkCheck never emits; start both empty so state isn't held back.
            workRepository.manualCheck.onStart { emit(emptyList()) },
            workRepository.allWorkCheck.onStart { emit(emptyList()) },
            ::Pair,
        ),
        dataStoreHandling.updateCheckingStart.asFlow(),
        updateCheckReportStore.report,
        minuteTicker,
    ) { settings, (manual, periodic), lastStart, report, now ->
        val next = nextCheckAt(periodic, lastStart, settings.interval, now, TimeZone.currentSystemDefault())
        NotificationSettingsState(
            checksOn = settings.shouldRun,
            intervalHours = settings.interval,
            networkType = settings.networkType,
            requiresCharging = settings.requiresCharging,
            requiresBatteryNotLow = settings.requiresBatteryNotLow,
            nextCheck = next,
            running = runningProgress(manual, periodic),
            newCount = report?.updatedCount,
            failedSources = report?.failedSourceCount(),
            hasReport = report != null,
            activity = activityEntries(report, next, settings.shouldRun),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun updateSettings(change: (MediaCheckerSettings) -> MediaCheckerSettings) {
        viewModelScope.launch { mediaCheckerSettings.set(change(mediaCheckerSettings.get())) }
    }

    fun updateShouldCheck(value: Boolean) = updateSettings { it.copy(shouldRun = value) }

    /** Turns periodic checks off then back on so the periodic work gets enqueued again. */
    /** Does nothing while checks are off, so Reset never turns them back on. */
    fun restartUpdateChecks(): Job =
        viewModelScope.launch {
            if (!mediaCheckerSettings.get().shouldRun) return@launch
            mediaCheckerSettings.set(mediaCheckerSettings.get().copy(shouldRun = false))
            mediaCheckerSettings.asFlow().first { !it.shouldRun }
            mediaCheckerSettings.set(mediaCheckerSettings.get().copy(shouldRun = true))
        }

    fun stepInterval(up: Boolean) = updateSettings { it.copy(interval = com.programmersbox.kmpuiviews.presentation.settings.notifications.stepInterval(it.interval, up)) }

    fun cycleNetwork() = updateSettings { it.copy(networkType = it.networkType.nextInCycle()) }

    fun updateRequiresCharging(value: Boolean) = updateSettings { it.copy(requiresCharging = value) }

    fun updateRequiresBatteryNotLow(value: Boolean) = updateSettings { it.copy(requiresBatteryNotLow = value) }
}
