package com.programmersbox.kmpuiviews.workers

import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.RunEvent
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkRunTransitions
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerDisplayRegistry
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.workerKeyOf
import com.programmersbox.kmpuiviews.repository.WorkRunHistory
import com.programmersbox.kmpuiviews.telemetry.koinCrashReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/** Records run starts and ends in [history] from WorkManager state changes. */
class WorkRunWatcher(
    private val workManager: WorkManager,
    private val history: WorkRunHistory,
    private val registry: WorkerDisplayRegistry,
) {
    fun start(scope: CoroutineScope) {
        val transitions = WorkRunTransitions(keyOf = { workerKeyOf(it.tags, registry) })
        var first = true
        workManager
            .allWorkInfosFlow()
            .map { infos -> infos.map { it.toSnapshot() } }
            .onEach { items ->
                val now = System.currentTimeMillis()
                if (first) {
                    first = false
                    // Runs left open by a killed process never got an end event.
                    val running = items.filter { it.state == WorkInfo.State.RUNNING.name }.map { it.id }.toSet()
                    safely("close open runs") { history.closeOpenRunsExcept(running, now) }
                }
                transitions.onSnapshot(items).forEach { event ->
                    // A failed write must not stop the watcher.
                    safely("record run event") {
                        when (event) {
                            is RunEvent.Started -> history.runStarted(event.workId, event.workerKey, now)
                            is RunEvent.Finished -> history.runFinished(event.workId, event.result, event.message, now)
                        }
                    }
                }
            }
            .flowOn(Dispatchers.IO)
            .launchIn(scope)
    }

    private suspend fun safely(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reporter = koinCrashReporter()
            reporter.log("work run history: $what failed (${e::class.simpleName})")
            reporter.recordException(e)
        }
    }
}
