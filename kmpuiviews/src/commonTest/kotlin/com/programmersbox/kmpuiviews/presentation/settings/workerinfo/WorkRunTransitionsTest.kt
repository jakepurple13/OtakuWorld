package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import com.programmersbox.kmpuiviews.repository.WorkRunResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorkRunTransitionsTest {
    private fun snap(
        state: String,
        id: String = "w1",
        waitingReason: String? = null,
        runAttemptCount: Int = 0,
        isPeriodic: Boolean = false,
        next: Long = 0L,
    ) = WorkSnapshot(
        id = id,
        state = state,
        tags = emptySet(),
        isPeriodic = isPeriodic,
        repeatIntervalMillis = null,
        nextScheduleTimeMillis = next,
        runAttemptCount = runAttemptCount,
        waitingReason = waitingReason,
        progress = emptyMap(),
    )

    private fun transitions() = WorkRunTransitions { "key-${it.id}" }

    @Test
    fun `first sight running emits started`() {
        val t = transitions()
        assertEquals(listOf(RunEvent.Started("w1", "key-w1")), t.onSnapshot(listOf(snap("RUNNING"))))
    }

    @Test
    fun `periodic running to enqueued is success`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("RUNNING")))
        assertEquals(
            listOf(RunEvent.Finished("w1", "key-w1", WorkRunResult.Succeeded, null)),
            t.onSnapshot(listOf(snap("ENQUEUED")))
        )
    }

    @Test
    fun `periodic running to enqueued with waiting reason is stopped`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("RUNNING")))
        assertEquals(
            listOf(RunEvent.Finished("w1", "key-w1", WorkRunResult.Stopped, "Waiting for network")),
            t.onSnapshot(listOf(snap("ENQUEUED", waitingReason = "network")))
        )
    }

    @Test
    fun `retry attempt is stopped with will retry`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("RUNNING")))
        assertEquals(
            listOf(RunEvent.Finished("w1", "key-w1", WorkRunResult.Stopped, "Will retry")),
            t.onSnapshot(listOf(snap("ENQUEUED", runAttemptCount = 1)))
        )
    }

    @Test
    fun `running to cancelled is stopped`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("RUNNING")))
        assertEquals(
            listOf(RunEvent.Finished("w1", "key-w1", WorkRunResult.Stopped, "Cancelled")),
            t.onSnapshot(listOf(snap("CANCELLED")))
        )
    }

    @Test
    fun `terminal state without prior RUNNING emits started and finished`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("ENQUEUED")))
        assertEquals(
            listOf(
                RunEvent.Started("w1", "key-w1"),
                RunEvent.Finished("w1", "key-w1", WorkRunResult.Failed, null),
            ),
            t.onSnapshot(listOf(snap("FAILED")))
        )
    }

    @Test
    fun `first sight terminal emits nothing`() {
        val t = transitions()
        assertTrue(t.onSnapshot(listOf(snap("SUCCEEDED"), snap("FAILED", id = "w2"))).isEmpty())
    }

    @Test
    fun `running item disappearing finishes as stopped`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("RUNNING")))
        assertEquals(
            listOf(RunEvent.Finished("w1", "key-w1", WorkRunResult.Stopped, null)),
            t.onSnapshot(emptyList())
        )
    }

    @Test
    fun `running to blocked finishes as stopped`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("RUNNING")))
        assertEquals(
            listOf(RunEvent.Finished("w1", "key-w1", WorkRunResult.Stopped, "Not running")),
            t.onSnapshot(listOf(snap("BLOCKED")))
        )
    }

    @Test
    fun `multiple items emit in input order`() {
        val keys = mutableMapOf("a" to "keyA", "b" to "keyB", "c" to "keyC")
        val t = WorkRunTransitions { keys.getValue(it.id) }
        t.onSnapshot(listOf(snap("RUNNING", id = "a"), snap("RUNNING", id = "b")))
        keys["a"] = "changedA"
        assertEquals(
            listOf(
                RunEvent.Started("c", "keyC"),
                RunEvent.Finished("b", "keyB", WorkRunResult.Succeeded, null),
                RunEvent.Finished("a", "keyA", WorkRunResult.Stopped, null),
            ),
            t.onSnapshot(listOf(snap("RUNNING", id = "c"), snap("SUCCEEDED", id = "b")))
        )
    }

    @Test
    fun `periodic enqueued with a later next run records a missed run`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("ENQUEUED", isPeriodic = true, next = 1_000L)))
        assertEquals(
            listOf(
                RunEvent.Started("w1", "key-w1"),
                RunEvent.Finished("w1", "key-w1", WorkRunResult.Succeeded, null),
            ),
            t.onSnapshot(listOf(snap("ENQUEUED", isPeriodic = true, next = 2_000L)))
        )
    }

    @Test
    fun `periodic enqueued with unchanged next run emits nothing`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("ENQUEUED", isPeriodic = true, next = 1_000L)))
        assertTrue(t.onSnapshot(listOf(snap("ENQUEUED", isPeriodic = true, next = 1_000L))).isEmpty())
    }

    @Test
    fun `periodic run seen running then enqueued is not counted twice`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("ENQUEUED", isPeriodic = true, next = 1_000L)))
        t.onSnapshot(listOf(snap("RUNNING", isPeriodic = true, next = 1_000L)))
        t.onSnapshot(listOf(snap("ENQUEUED", isPeriodic = true, next = 2_000L)))
        assertTrue(t.onSnapshot(listOf(snap("ENQUEUED", isPeriodic = true, next = 2_000L))).isEmpty())
    }

    @Test
    fun `one time enqueued with a later next run emits nothing`() {
        val t = transitions()
        t.onSnapshot(listOf(snap("ENQUEUED", next = 1_000L)))
        assertTrue(t.onSnapshot(listOf(snap("ENQUEUED", next = 2_000L))).isEmpty())
    }
}
