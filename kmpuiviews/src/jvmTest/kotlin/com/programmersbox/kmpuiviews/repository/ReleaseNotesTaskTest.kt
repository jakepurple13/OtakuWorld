package com.programmersbox.kmpuiviews.repository

import com.programmersbox.kmpuiviews.releasenotes.InMemoryReleaseNotesStore
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.workers.WorkerDisplay
import com.programmersbox.kmpuiviews.workers.WorkerDisplayRegistry
import com.programmersbox.kmpuiviews.workers.WorkerIcon
import dev.nucleusframework.scheduler.TaskId
import dev.nucleusframework.scheduler.TaskInfo
import dev.nucleusframework.scheduler.TaskResult
import dev.nucleusframework.scheduler.TaskState
import dev.nucleusframework.scheduler.testing.TestTaskRunner
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.yield

class ReleaseNotesTaskTest {

    private val fixture = javaClass.getResource("/releasenotes/CHANGELOG.fixture.md")!!.readText()
    private val id = BackgroundWorkHandlerImpl.ReleaseNotesId

    private class RecordingHistory : WorkRunHistory {
        val calls = mutableListOf<String>()
        override fun recentRuns(): Flow<Map<String, List<WorkRun>>> = flowOf(emptyMap())
        override suspend fun snapshot(): Map<String, List<WorkRun>> = emptyMap()
        override suspend fun runStarted(workId: String, workerKey: String, atMillis: Long) {
            calls += "start $workerKey"
        }

        override suspend fun runFinished(workId: String, result: WorkRunResult, message: String?, atMillis: Long) {
            calls += "finish $result"
        }

        override suspend fun reportFailure(workId: String, workerKey: String, message: String, atMillis: Long) = Unit
        override suspend fun closeOpenRunsExcept(runningWorkIds: Set<String>, atMillis: Long) = Unit
        override suspend fun closeOpenRunsForKeys(workerKeys: Set<String>, atMillis: Long) = Unit
        override suspend fun pruneIfDue(nowMillis: Long): Boolean = false
    }

    @AfterTest
    fun tearDown() = stopKoin()

    private fun run(status: HttpStatusCode): Pair<TaskResult, RecordingHistory> {
        val history = RecordingHistory()
        val repository = ReleaseNotesRepository(
            InMemoryReleaseNotesStore(),
            HttpClient(MockEngine { respond(if (status.value == 200) fixture else "", status) }),
        )
        startKoin {
            modules(module {
                single { repository }
                single<WorkRunHistory> { history }
            })
        }
        val result = runBlocking { TestTaskRunner.runTask(ReleaseNotesTask(), id) }
        return result to history
    }

    @Test
    fun taskSucceedsWhenRefreshSaves() {
        val (result, history) = run(HttpStatusCode.OK)
        assertEquals(TaskResult.Success, result)
        assertEquals(listOf("start releaseNotes", "finish Succeeded"), history.calls)
    }

    @Test
    fun taskFailsWhenRefreshFails() {
        val (result, history) = run(HttpStatusCode.InternalServerError)
        assertTrue(result is TaskResult.Failure)
        assertEquals(listOf("start releaseNotes", "finish Failed"), history.calls)
    }

    @Test
    fun secondRunIsRejectedWhileFirstIsRunning() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val runs = AtomicInteger(0)
        val guard = SingleRun(CoroutineScope(Dispatchers.Default))
        assertTrue(guard.tryRun { runs.incrementAndGet(); started.complete(Unit); gate.await() })
        started.await()
        assertFalse(guard.tryRun { runs.incrementAndGet() })
        gate.complete(Unit)
        // Cleared in finally, so a later press runs again
        val again = CompletableDeferred<Unit>()
        while (!guard.tryRun { runs.incrementAndGet(); again.complete(Unit) }) yield()
        again.await()
        assertEquals(2, runs.get())
    }

    @Test
    fun releaseNotesShowsInWorkerModels() {
        val models = desktopWorkerModels(
            tasks = listOf(TaskInfo(taskId = id, state = TaskState.SCHEDULED)),
            manual = emptyList(),
            history = emptyMap(),
            registry = WorkerDisplayRegistry(
                listOf(
                    WorkerDisplay(id.value, "Check release notes", "d", WorkerIcon.ReleaseNotes, allowRunNow = true),
                )
            ),
            syncIntervalHours = 6,
            osScheduler = "launchd",
            nowMillis = 1_000_000,
            timeZone = TimeZone.UTC,
        )
        val model = models.single()
        assertEquals("Check release notes", model.title)
        assertTrue(model.canRunNow)
    }
}
