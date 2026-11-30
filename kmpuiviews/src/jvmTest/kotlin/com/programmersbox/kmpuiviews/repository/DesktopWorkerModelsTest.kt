package com.programmersbox.kmpuiviews.repository

import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerDisplay
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerDisplayRegistry
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerIcon
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerProgress
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerState
import dev.nucleusframework.scheduler.LastTaskResult
import dev.nucleusframework.scheduler.TaskId
import dev.nucleusframework.scheduler.TaskInfo
import dev.nucleusframework.scheduler.TaskResult
import dev.nucleusframework.scheduler.TaskState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopWorkerModelsTest {

    private val sync = BackgroundWorkHandlerImpl.SyncId.value
    private val manualSync = BackgroundWorkHandlerImpl.ManualSyncId.value
    private val backup = BackgroundWorkHandlerImpl.BackupId.value

    private val registry = WorkerDisplayRegistry(
        listOf(
            WorkerDisplay(sync, "Check favorites for updates", "d", WorkerIcon.Update, allowRunNow = true),
            WorkerDisplay(manualSync, "Check favorites for updates", "d", WorkerIcon.Update),
            WorkerDisplay(backup, "Backup to file", "d", WorkerIcon.Backup),
        )
    )

    private fun models(
        tasks: List<TaskInfo> = emptyList(),
        manual: List<WorkInfoKmp> = emptyList(),
        history: Map<String, List<WorkRun>> = emptyMap(),
        osScheduler: String = "launchd",
    ) = desktopWorkerModels(
        tasks = tasks,
        manual = manual,
        history = history,
        registry = registry,
        syncIntervalHours = 6,
        osScheduler = osScheduler,
        nowMillis = 1_000_000,
        timeZone = TimeZone.UTC,
    )

    @Test
    fun `scheduled with constraints-not-met is waiting`() {
        val model = models(
            tasks = listOf(
                TaskInfo(
                    taskId = TaskId(sync),
                    state = TaskState.SCHEDULED,
                    nextRunMs = 2_000_000,
                    runCount = 4,
                    lastResult = LastTaskResult.ConstraintsNotMet(setOf("charging")),
                )
            )
        ).single()
        assertEquals(WorkerState.Waiting, model.state)
        assertEquals("charging", model.waitingReason)
        assertEquals(2_000_000L, model.nextRunAtMillis)
        assertEquals(6 * 3_600_000L, model.repeatIntervalMillis)
        assertEquals(4, model.runCount)
        assertEquals("Check favorites for updates", model.title)
        assertTrue(model.canRunNow)
    }

    @Test
    fun `inactive failure maps to failed with message`() {
        val model = models(
            tasks = listOf(
                TaskInfo(
                    taskId = TaskId(sync),
                    state = TaskState.INACTIVE,
                    lastRunMs = 900_000,
                    runCount = 2,
                    lastResult = LastTaskResult.Failure("network down"),
                )
            )
        ).single()
        assertEquals(WorkerState.Failed, model.state)
        assertEquals("network down", model.lastResultMessage)
    }

    @Test
    fun `history-only backup appears with newest result`() {
        val runs = listOf(
            WorkRun(backup, "backup-1", 1, 2, WorkRunResult.Failed, "disk full"),
            WorkRun(backup, "backup-5", 5, 6, WorkRunResult.Succeeded, null),
        )
        val model = models(history = mapOf(backup to runs)).single()
        assertEquals(backup, model.workerKey)
        assertEquals(WorkerState.Succeeded, model.state)
        assertEquals("Backup to file", model.title)
        assertEquals(WorkerIcon.Backup, model.icon)
        assertEquals("In-app runner", model.owner)
        assertEquals(runs, model.history)
        assertNull(model.nextRunAtMillis)
    }

    @Test
    fun `running manual check is a run-now hero with progress`() {
        val manual = WorkInfoKmp(
            state = "RUNNING",
            source = "MangaDex",
            progress = 3,
            max = 10,
            nextScheduleTimeMillis = LocalDateTime(2026, 11, 30, 12, 0),
        )
        val open = WorkRun(manualSync, "manualSync-900", 900, null, null, null)
        val model = models(manual = listOf(manual), history = mapOf(manualSync to listOf(open))).single()
        assertEquals(WorkerState.Running, model.state)
        assertTrue(model.isRunNow)
        assertEquals(WorkerProgress(3, 10, "MangaDex"), model.workerProgress)
        assertEquals(900L, model.startedAtMillis)
        assertEquals("In-app runner", model.owner)
    }

    @Test
    fun `recordDesktopRun stores failure message`() = runBlocking {
        val history = FakeHistory()
        val result = history.recordDesktopRun(TaskId(sync), now = { 42 }) { TaskResult.Failure("boom") }
        assertEquals(TaskResult.Failure("boom"), result)
        assertEquals(listOf("start sync-42 sync 42", "finish sync-42 Failed boom 42"), history.calls)

        val thrown = FakeHistory()
        assertFailsWith<IllegalStateException> {
            thrown.recordDesktopRun(TaskId(sync), now = { 7 }) { error("crash") }
        }
        assertEquals("finish sync-7 Failed crash 7", thrown.calls.last())
    }

    @Test
    fun `recordDesktopRun stores cancellation as stopped`() = runBlocking {
        val history = FakeHistory()
        assertFailsWith<CancellationException> {
            history.recordDesktopRun(TaskId(manualSync), now = { 9 }) { throw CancellationException("job cancelled") }
        }
        assertEquals("finish manualSync-9 Stopped Cancelled 9", history.calls.last())
    }

    @Test
    fun `history-only stopped run is cancelled`() {
        val runs = listOf(WorkRun(backup, "backup-5", 5, 6, WorkRunResult.Stopped, "Cancelled"))
        val model = models(history = mapOf(backup to runs)).single()
        assertEquals(WorkerState.Cancelled, model.state)
        assertEquals("Cancelled", model.lastResultMessage)
    }

    @Test
    fun `history-only open run is running`() {
        val runs = listOf(
            WorkRun(backup, "backup-1", 1, 2, WorkRunResult.Succeeded, null),
            WorkRun(backup, "backup-5", 5, null, null, null),
        )
        val model = models(history = mapOf(backup to runs)).single()
        assertEquals(WorkerState.Running, model.state)
        assertEquals(5L, model.startedAtMillis)
        assertNull(model.workerProgress)
        assertEquals("In-app runner", model.owner)
    }

    @Test
    fun `owner names the OS scheduler`() {
        val model = models(
            tasks = listOf(TaskInfo(taskId = TaskId(sync), state = TaskState.SCHEDULED)),
            osScheduler = desktopOsScheduler("Mac OS X"),
        ).single()
        assertEquals("launchd (OS scheduler)", model.owner)
        assertEquals("systemd", desktopOsScheduler("Linux"))
        assertEquals("Task Scheduler", desktopOsScheduler("Windows 11"))
    }

    private class FakeHistory : WorkRunHistory {
        val calls = mutableListOf<String>()
        override fun recentRuns(): Flow<Map<String, List<WorkRun>>> = flowOf(emptyMap())
        override suspend fun snapshot(): Map<String, List<WorkRun>> = emptyMap()
        override suspend fun runStarted(workId: String, workerKey: String, atMillis: Long) {
            calls += "start $workId $workerKey $atMillis"
        }

        override suspend fun runFinished(workId: String, result: WorkRunResult, message: String?, atMillis: Long) {
            calls += "finish $workId $result $message $atMillis"
        }

        override suspend fun reportFailure(workId: String, workerKey: String, message: String, atMillis: Long) = Unit
        override suspend fun closeOpenRunsExcept(runningWorkIds: Set<String>, atMillis: Long) = Unit
        override suspend fun closeOpenRunsForKeys(workerKeys: Set<String>, atMillis: Long) = Unit
        override suspend fun pruneIfDue(nowMillis: Long): Boolean = false
    }
}
