package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import com.programmersbox.kmpuiviews.repository.WorkRun
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkerSnapshotMapperTest {
    private val registry = WorkerDisplayRegistry(
        listOf(
            WorkerDisplay("update_check", "Update check", "Checks updates", WorkerIcon.Update, allowRunNow = true),
        )
    )

    private fun snapshot(
        id: String = "id1",
        state: String = "ENQUEUED",
        tags: Set<String> = setOf("update_check"),
        waitingReason: String? = null,
        progress: Map<String, Any?> = emptyMap(),
        next: Long = 1000L,
        runAttemptCount: Int = 0,
    ) = WorkSnapshot(id, state, tags, true, 900_000L, next, runAttemptCount, waitingReason, progress)

    private fun map(s: WorkSnapshot, history: Map<String, List<WorkRun>> = emptyMap()) =
        s.toWorkerInfoModel(registry, history, TimeZone.UTC)

    @Test
    fun `known tag resolves display title and icon`() {
        val m = map(snapshot())
        assertEquals("update_check", m.workerKey)
        assertEquals("Update check", m.title)
        assertEquals(WorkerIcon.Update, m.icon)
        assertEquals(WorkerState.Scheduled, m.state)
        assertEquals(1000L, m.nextRunAtMillis)
        assertEquals(900_000L, m.repeatIntervalMillis)
    }

    @Test
    fun `unknown worker falls back to class simple name`() {
        val m = map(snapshot(tags = setOf("a.b.FooWorker")))
        assertEquals("a.b.FooWorker", m.workerKey)
        assertEquals("a.b.FooWorker", m.workerName)
        assertEquals("FooWorker", m.title)
        assertEquals(WorkerIcon.Generic, m.icon)
    }

    @Test
    fun `workerKeyOf prefers registry match over class-name tag`() {
        assertEquals("update_check", workerKeyOf(setOf("a.b.FooWorker", "update_check"), registry))
        assertEquals("a.b.FooWorker", workerKeyOf(setOf("x", "a.b.FooWorker"), registry))
        assertEquals("x", workerKeyOf(setOf("x"), registry))
        assertEquals("Worker", workerKeyOf(emptySet(), registry))
    }

    @Test
    fun `enqueued with waiting reason maps to Waiting`() {
        assertEquals(WorkerState.Waiting, map(snapshot(waitingReason = "Constraints", runAttemptCount = 1)).state)
        assertEquals(WorkerState.Running, map(snapshot(state = "RUNNING")).state)
        assertEquals(WorkerState.Waiting, map(snapshot(state = "BLOCKED")).state)
        assertEquals(WorkerState.Cancelled, map(snapshot(state = "CANCELLED")).state)
    }

    @Test
    fun `waiting reason before any attempt is ignored`() {
        // WorkManager documents stopReason as meaningful only once the work has run
        val m = map(snapshot(waitingReason = "Constraints", runAttemptCount = 0))
        assertEquals(WorkerState.Scheduled, m.state)
        assertNull(m.waitingReason)
    }

    @Test
    fun `progress parsed only when progress and max are ints`() {
        val p = map(snapshot(progress = mapOf("progress" to 3, "max" to 10, "source" to "MangaDex"))).workerProgress
        assertEquals(WorkerProgress(3, 10, "MangaDex"), p)
        assertNull(map(snapshot(progress = mapOf("results" to "[]"))).workerProgress)
    }

    @Test
    fun `runNow tag marks isRunNow and disables canRunNow`() {
        val normal = map(snapshot())
        assertFalse(normal.isRunNow)
        assertTrue(normal.canRunNow)
        val rn = map(snapshot(tags = setOf("update_check", "runNow")))
        assertTrue(rn.isRunNow)
        assertFalse(rn.canRunNow)
    }

    @Test
    fun `startedAt comes from open run with same work id`() {
        val runs = listOf(
            WorkRun("update_check", "id1", 100L, 200L, null, null),
            WorkRun("update_check", "other", 300L, null, null, null),
            WorkRun("update_check", "id1", 400L, null, null, null),
        )
        val m = map(snapshot(state = "RUNNING"), mapOf("update_check" to runs))
        assertEquals(400L, m.startedAtMillis)
        assertEquals(runs, m.history)
    }

    @Test
    fun `max schedule time becomes null next run`() {
        assertNull(map(snapshot(next = Long.MAX_VALUE)).nextRunAtMillis)
    }
}
