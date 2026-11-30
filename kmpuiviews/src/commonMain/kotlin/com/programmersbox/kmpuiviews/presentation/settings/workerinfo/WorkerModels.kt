package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import com.programmersbox.kmpuiviews.repository.WorkRun
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

enum class WorkerState { Running, Scheduled, Waiting, Succeeded, Failed, Cancelled }

enum class WorkerIcon {
    Update, Extension, AppUpdate, Cleanup, CloudUp, CloudDown, Sync, Download,
    Install, Overview, Reminder, Backup, Restore, Generic
}

data class WorkerProgress(val current: Int, val max: Int, val label: String?)

/** Platform-neutral view of one work item. */
data class WorkSnapshot(
    val id: String,
    val state: String,
    val tags: Set<String>,
    val isPeriodic: Boolean,
    val repeatIntervalMillis: Long?,
    val nextScheduleTimeMillis: Long,
    val runAttemptCount: Int,
    val waitingReason: String?,
    val progress: Map<String, Any?>,
)

data class WorkerInfoModel(
    val id: String,
    val progress: Map<String, Any?>,
    val status: String,
    val nextScheduleTimeMillis: LocalDateTime,
    val tags: Set<String>,
    val isPeriodic: Boolean,
    val workerName: String,
    val workerKey: String = workerName,
    val title: String = workerName,
    val description: String = "",
    val icon: WorkerIcon = WorkerIcon.Generic,
    val state: WorkerState = WorkerState.Scheduled,
    val repeatIntervalMillis: Long? = null,
    val nextRunAtMillis: Long? = null,
    val startedAtMillis: Long? = null,
    val workerProgress: WorkerProgress? = null,
    val waitingReason: String? = null,
    val isRunNow: Boolean = false,
    val canRunNow: Boolean = false,
    val owner: String? = null,
    val runCount: Int? = null,
    val lastResultMessage: String? = null,
    val history: List<WorkRun> = emptyList(),
)

@OptIn(ExperimentalTime::class)
fun WorkSnapshot.toWorkerInfoModel(
    registry: WorkerDisplayRegistry,
    history: Map<String, List<WorkRun>>,
    timeZone: TimeZone,
): WorkerInfoModel {
    val key = workerKeyOf(tags, registry)
    val display = registry.forKey(key)
    val runs = history[key].orEmpty()
    // WorkManager documents stopReason as meaningful only once the work has been attempted
    val waitingFor = waitingReason?.takeIf { runAttemptCount > 0 }
    val workerState = when (state) {
        "RUNNING" -> WorkerState.Running
        "ENQUEUED" -> if (waitingFor != null) WorkerState.Waiting else WorkerState.Scheduled
        "BLOCKED" -> WorkerState.Waiting
        "SUCCEEDED" -> WorkerState.Succeeded
        "FAILED" -> WorkerState.Failed
        "CANCELLED" -> WorkerState.Cancelled
        else -> WorkerState.Scheduled
    }
    val current = progress["progress"] as? Int
    val max = progress["max"] as? Int
    val isRunNow = "runNow" in tags
    return WorkerInfoModel(
        id = id,
        progress = progress,
        status = state,
        nextScheduleTimeMillis = Instant
            .fromEpochMilliseconds(if (nextScheduleTimeMillis == Long.MAX_VALUE) 0L else nextScheduleTimeMillis)
            .toLocalDateTime(timeZone),
        tags = tags,
        isPeriodic = isPeriodic,
        workerName = key,
        workerKey = key,
        title = display?.title ?: key.substringAfterLast('.'),
        description = display?.description.orEmpty(),
        icon = display?.icon ?: WorkerIcon.Generic,
        state = workerState,
        repeatIntervalMillis = repeatIntervalMillis,
        nextRunAtMillis = nextScheduleTimeMillis.takeIf { it != Long.MAX_VALUE },
        startedAtMillis = runs.firstOrNull { it.endedAtMillis == null && it.workId == id }?.startedAtMillis,
        workerProgress = if (current != null && max != null) {
            WorkerProgress(current, max, progress["source"] as? String)
        } else null,
        waitingReason = waitingFor,
        isRunNow = isRunNow,
        canRunNow = display?.allowRunNow == true && !isRunNow,
        history = runs,
    )
}
