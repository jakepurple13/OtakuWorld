package com.programmersbox.kmpuiviews.repository

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * Tracks the desktop manual update check so it reports progress like Android's WorkManager
 * and cannot be started twice. State strings match Android's `WorkInfo.State.toString()`.
 */
class DesktopManualCheckTracker {
    private val _state = MutableStateFlow<List<WorkInfoKmp>>(emptyList())
    val state: StateFlow<List<WorkInfoKmp>> = _state.asStateFlow()

    val isRunning: Boolean get() = _state.value.any { it.state == RUNNING }

    @Volatile
    private var job: Job? = null

    /** The coroutine running the check; null once it has completed. */
    internal val trackedJob: Job? get() = job

    /** Remembers the coroutine running the check so [cancel] can stop it, and forgets it once it completes. */
    fun track(job: Job) {
        this.job = job
        // Runs at once if the job already completed
        job.invokeOnCompletion { if (this.job === job) this.job = null }
    }

    /** Cancels the running check; its runner ends the state as not RUNNING. */
    fun cancel() {
        job?.cancel()
    }

    fun tryStart(): Boolean {
        var started = false
        _state.update { current ->
            if (current.any { it.state == RUNNING }) {
                started = false
                current
            } else {
                started = true
                listOf(info(RUNNING, source = "", progress = null, max = null))
            }
        }
        return started
    }

    fun progress(max: Int, progress: Int, source: String) {
        _state.update { current ->
            if (current.any { it.state == RUNNING }) {
                listOf(info(RUNNING, source, progress, max))
            } else {
                current
            }
        }
    }

    /** Ends the run as stopped by the user: not a failure. */
    fun finishCancelled() {
        _state.update { current ->
            val last = current.firstOrNull()
            listOf(info(CANCELLED, last?.source.orEmpty(), last?.progress, last?.max))
        }
    }

    fun finish(success: Boolean) {
        _state.update { current ->
            val last = current.firstOrNull()
            listOf(info(if (success) SUCCEEDED else FAILED, last?.source.orEmpty(), last?.progress, last?.max))
        }
    }

    private fun info(state: String, source: String, progress: Int?, max: Int?) = WorkInfoKmp(
        state = state,
        source = source,
        progress = progress,
        max = max,
        nextScheduleTimeMillis = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()),
    )

    private companion object {
        const val RUNNING = "RUNNING"
        const val SUCCEEDED = "SUCCEEDED"
        const val FAILED = "FAILED"
        const val CANCELLED = "CANCELLED"
    }
}
