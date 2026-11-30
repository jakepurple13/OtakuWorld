package com.programmersbox.kmpuiviews.repository

import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerDisplayRegistry
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerIcon
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerInfoModel
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerProgress
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerState
import dev.nucleusframework.scheduler.LastTaskResult
import dev.nucleusframework.scheduler.TaskId
import dev.nucleusframework.scheduler.TaskInfo
import dev.nucleusframework.scheduler.TaskResult
import dev.nucleusframework.scheduler.TaskState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val IN_APP_OWNER = "In-app runner"

/** Name of the OS service nucleus schedules tasks with, from `os.name`. */
fun desktopOsScheduler(osName: String = System.getProperty("os.name").orEmpty()): String = when {
    osName.startsWith("Mac", ignoreCase = true) -> "launchd"
    osName.startsWith("Windows", ignoreCase = true) -> "Task Scheduler"
    else -> "systemd"
}

/**
 * Runs [block] and records it in the run history under [taskId]'s key, with workId
 * `"<taskId>-<startedAt>"`. History write failures never fail the task.
 */
suspend fun WorkRunHistory.recordDesktopRun(
    taskId: TaskId,
    now: () -> Long,
    block: suspend () -> TaskResult,
): TaskResult {
    val startedAt = now()
    val workId = "${taskId.value}-$startedAt"
    safely { runStarted(workId, taskId.value, startedAt) }
    val result = try {
        block()
    } catch (e: CancellationException) {
        withContext(NonCancellable) { safely { runFinished(workId, WorkRunResult.Stopped, "Cancelled", now()) } }
        throw e
    } catch (e: Throwable) {
        withContext(NonCancellable) { safely { runFinished(workId, WorkRunResult.Failed, e.message, now()) } }
        throw e
    }
    val (runResult, message) = when (result) {
        TaskResult.Success -> WorkRunResult.Succeeded to null
        is TaskResult.Failure -> WorkRunResult.Failed to result.message
        is TaskResult.Retry -> WorkRunResult.Stopped to result.message
    }
    safely { runFinished(workId, runResult, message, now()) }
    return result
}

/**
 * On app start, closes runs left open by the in-app runners (backup, restore, manual check), which
 * died with the previous process. The periodic sync is left alone: the OS scheduler's process may
 * still be running it.
 */
suspend fun WorkRunHistory.closeInAppRunsOnLaunch(nowMillis: Long) {
    closeOpenRunsForKeys(
        setOf(
            BackgroundWorkHandlerImpl.BackupId.value,
            BackgroundWorkHandlerImpl.RestoreId.value,
            BackgroundWorkHandlerImpl.ManualSyncId.value,
        ),
        nowMillis,
    )
}

private suspend fun safely(block: suspend () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        println("Work run history write failed: ${e.message}")
    }
}

/**
 * Builds the background work screen models on desktop: OS-scheduled tasks, the in-app
 * manual check while it runs, and keys only known from run history (backup/restore).
 */
@OptIn(ExperimentalTime::class)
fun desktopWorkerModels(
    tasks: List<TaskInfo>,
    manual: List<WorkInfoKmp>,
    history: Map<String, List<WorkRun>>,
    registry: WorkerDisplayRegistry,
    syncIntervalHours: Long?,
    osScheduler: String,
    nowMillis: Long,
    timeZone: TimeZone,
): List<WorkerInfoModel> {
    fun model(
        key: String,
        state: WorkerState,
        status: String,
        owner: String,
        nextRunAtMillis: Long? = null,
        repeatIntervalMillis: Long? = null,
        progress: Map<String, Any?> = emptyMap(),
        workerProgress: WorkerProgress? = null,
        waitingReason: String? = null,
        isRunNow: Boolean = false,
        runCount: Int? = null,
        lastResultMessage: String? = null,
        startedAtMillis: Long? = null,
    ): WorkerInfoModel {
        val display = registry.forKey(key)
        val runs = history[key].orEmpty()
        return WorkerInfoModel(
            id = key,
            progress = progress,
            status = status,
            nextScheduleTimeMillis = Instant.fromEpochMilliseconds(nextRunAtMillis ?: 0L).toLocalDateTime(timeZone),
            tags = setOf(key),
            isPeriodic = repeatIntervalMillis != null,
            workerName = key,
            workerKey = key,
            title = display?.title ?: key,
            description = display?.description.orEmpty(),
            icon = display?.icon ?: WorkerIcon.Generic,
            state = state,
            repeatIntervalMillis = repeatIntervalMillis,
            nextRunAtMillis = nextRunAtMillis,
            startedAtMillis = startedAtMillis
                ?: runs.lastOrNull { it.endedAtMillis == null }?.startedAtMillis.takeIf { state == WorkerState.Running },
            workerProgress = workerProgress,
            waitingReason = waitingReason,
            isRunNow = isRunNow,
            canRunNow = display?.allowRunNow == true && state != WorkerState.Running,
            owner = owner,
            runCount = runCount,
            lastResultMessage = lastResultMessage,
            history = runs,
        )
    }

    val scheduled = tasks.map { task ->
        val key = task.taskId.value
        val lastResult = task.lastResult
        val state = when (task.state) {
            TaskState.RUNNING -> WorkerState.Running
            TaskState.SCHEDULED ->
                if (lastResult is LastTaskResult.ConstraintsNotMet) WorkerState.Waiting else WorkerState.Scheduled
            TaskState.INACTIVE ->
                if (lastResult is LastTaskResult.Failure) WorkerState.Failed else WorkerState.Succeeded
        }
        model(
            key = key,
            state = state,
            status = task.state.name,
            owner = "$osScheduler (OS scheduler)",
            // An inactive task has nothing coming up unless the scheduler still reports a future run
            nextRunAtMillis = task.nextRunMs?.takeIf { task.state != TaskState.INACTIVE || it > nowMillis },
            repeatIntervalMillis = syncIntervalHours
                ?.takeIf { key == BackgroundWorkHandlerImpl.SyncId.value }
                ?.hours
                ?.inWholeMilliseconds,
            waitingReason = (lastResult as? LastTaskResult.ConstraintsNotMet)?.unsatisfied?.joinToString(", "),
            runCount = task.runCount,
            lastResultMessage = when (lastResult) {
                is LastTaskResult.Failure -> lastResult.message
                is LastTaskResult.Retry -> lastResult.message
                else -> null
            },
        )
    }

    val running = manual.firstOrNull { it.state == "RUNNING" }
    val manualKey = BackgroundWorkHandlerImpl.ManualSyncId.value
    val manualModel = running?.let {
        val progress = it.progress
        val max = it.max
        model(
            key = manualKey,
            state = WorkerState.Running,
            status = it.state,
            owner = IN_APP_OWNER,
            progress = mapOf("progress" to progress, "max" to max, "source" to it.source),
            workerProgress = if (progress != null && max != null) {
                WorkerProgress(progress, max, it.source.ifEmpty { null })
            } else null,
            isRunNow = true,
        )
    }

    val taken = scheduled.map { it.workerKey }.toSet() + listOfNotNull(manualModel?.workerKey)
    val historyOnly = history
        .filterKeys { it !in taken }
        .mapNotNull { (key, runs) ->
            val newest = runs.lastOrNull() ?: return@mapNotNull null
            // An open newest run is still going (in-app or in the scheduler's process); no progress is known
            val state = if (newest.endedAtMillis == null) WorkerState.Running else when (newest.result) {
                WorkRunResult.Failed -> WorkerState.Failed
                WorkRunResult.Stopped -> WorkerState.Cancelled
                WorkRunResult.Succeeded, null -> WorkerState.Succeeded
            }
            model(
                key = key,
                state = state,
                status = state.name,
                owner = IN_APP_OWNER,
                runCount = runs.size,
                lastResultMessage = newest.message,
            )
        }

    return listOfNotNull(manualModel) + scheduled + historyOnly
}
