package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import com.programmersbox.kmpuiviews.repository.WorkRunResult

sealed interface RunEvent {
    data class Started(val workId: String, val workerKey: String) : RunEvent
    data class Finished(
        val workId: String,
        val workerKey: String,
        val result: WorkRunResult,
        val message: String?,
    ) : RunEvent
}

/** Stateful: remembers the previous state per work id. Not thread-safe; call from one collector. */
class WorkRunTransitions(private val keyOf: (WorkSnapshot) -> String) {
    private data class Seen(val state: String, val key: String, val nextScheduleTimeMillis: Long)

    private var previous: Map<String, Seen> = emptyMap()

    fun onSnapshot(items: List<WorkSnapshot>): List<RunEvent> {
        val events = mutableListOf<RunEvent>()
        val next = HashMap<String, Seen>()
        for (item in items) {
            val key = keyOf(item)
            val seen = previous[item.id]
            val prev = seen?.state
            next[item.id] = Seen(item.state, key, item.nextScheduleTimeMillis)
            if (item.state == RUNNING) {
                if (prev != RUNNING) events += RunEvent.Started(item.id, key)
            } else if (prev == RUNNING) {
                events += finishedAfterRunning(item, key)
            } else if (prev != null && (item.state == SUCCEEDED || item.state == FAILED)) {
                events += RunEvent.Started(item.id, key)
                events += RunEvent.Finished(
                    item.id,
                    key,
                    if (item.state == SUCCEEDED) WorkRunResult.Succeeded else WorkRunResult.Failed,
                    null
                )
            } else if (
                item.isPeriodic && prev == ENQUEUED && item.state == ENQUEUED &&
                item.nextScheduleTimeMillis > seen.nextScheduleTimeMillis
            ) {
                // A periodic run started and finished between snapshots, so RUNNING was never seen.
                // Recorded as a success; the history keeps an explicit failure reported by the worker.
                events += RunEvent.Started(item.id, key)
                events += RunEvent.Finished(item.id, key, WorkRunResult.Succeeded, null)
            }
        }
        for ((id, seen) in previous) {
            if (id !in next && seen.state == RUNNING) {
                events += RunEvent.Finished(id, seen.key, WorkRunResult.Stopped, null)
            }
        }
        previous = next
        return events
    }

    private fun finishedAfterRunning(item: WorkSnapshot, key: String): RunEvent.Finished {
        val (result, message) = when (item.state) {
            SUCCEEDED -> WorkRunResult.Succeeded to null
            FAILED -> WorkRunResult.Failed to null
            CANCELLED -> WorkRunResult.Stopped to "Cancelled"
            ENQUEUED -> when {
                item.waitingReason != null -> WorkRunResult.Stopped to "Waiting for ${item.waitingReason}"
                item.runAttemptCount > 0 -> WorkRunResult.Stopped to "Will retry"
                else -> WorkRunResult.Succeeded to null
            }

            else -> WorkRunResult.Stopped to "Not running"
        }
        return RunEvent.Finished(item.id, key, result, message)
    }

    private companion object {
        const val RUNNING = "RUNNING"
        const val SUCCEEDED = "SUCCEEDED"
        const val FAILED = "FAILED"
        const val CANCELLED = "CANCELLED"
        const val ENQUEUED = "ENQUEUED"
    }
}
