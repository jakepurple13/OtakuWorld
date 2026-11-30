package com.programmersbox.kmpuiviews.workers

import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkSnapshot
import kotlinx.coroutines.flow.Flow

/** Every WorkManager work item, in any state. */
fun WorkManager.allWorkInfosFlow(): Flow<List<WorkInfo>> =
    getWorkInfosFlow(WorkQuery.fromStates(*WorkInfo.State.entries.toTypedArray()))

fun WorkInfo.toSnapshot(): WorkSnapshot = WorkSnapshot(
    id = id.toString(),
    state = state.name,
    tags = tags,
    isPeriodic = periodicityInfo != null,
    repeatIntervalMillis = periodicityInfo?.repeatIntervalMillis,
    nextScheduleTimeMillis = nextScheduleTimeMillis,
    runAttemptCount = runAttemptCount,
    waitingReason = when (stopReason) {
        WorkInfo.STOP_REASON_CONSTRAINT_CONNECTIVITY -> "network"
        WorkInfo.STOP_REASON_CONSTRAINT_CHARGING -> "charging"
        WorkInfo.STOP_REASON_CONSTRAINT_BATTERY_NOT_LOW -> "battery"
        WorkInfo.STOP_REASON_CONSTRAINT_STORAGE_NOT_LOW -> "storage"
        WorkInfo.STOP_REASON_CONSTRAINT_DEVICE_IDLE -> "idle"
        else -> null
    },
    progress = progress.keyValueMap,
)
