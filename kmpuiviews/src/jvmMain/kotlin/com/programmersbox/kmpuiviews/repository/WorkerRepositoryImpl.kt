package com.programmersbox.kmpuiviews.repository

import com.programmersbox.telemetry.CrashReporter
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandlerImpl.Companion.ManualSyncId
import dev.nucleusframework.scheduler.TaskData
import dev.nucleusframework.scheduler.TaskResult
import dev.nucleusframework.scheduler.testing.TestTaskRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WorkerRepositoryImpl(
    private val tracker: DesktopManualCheckTracker,
    private val crashReporter: CrashReporter,
) : WorkRepository {
    override val manualCheck: Flow<List<WorkInfoKmp>>
        get() = tracker.state
    override val allWorkCheck: Flow<List<WorkInfoKmp>>
        get() = emptyFlow()

    override fun pruneWork() {

    }

    // Desktop keeps no finished work list to clear
    override val canPruneWork: Boolean get() = false

    private val scope = CoroutineScope(Dispatchers.IO)

    override fun checkManually() {
        run(SyncCheckWorker.SyncCheckData(cancel = true))
    }

    override fun retryFailedUpdates(): Boolean =
        run(SyncCheckWorker.SyncCheckData(cancel = true, retryFailed = true))

    private fun run(data: SyncCheckWorker.SyncCheckData): Boolean =
        scope.launchManualCheck(tracker, crashReporter) {
            TestTaskRunner.runTask(
                SyncCheckWorker(),
                ManualSyncId,
                inputData = TaskData.of(data)
            )
        }
}

/**
 * Starts [check] as the manual update check unless one is already running. Returns false when one is.
 * A check stopped through [DesktopManualCheckTracker.cancel] ends CANCELLED, not FAILED, even when
 * cancelled before it started (ATOMIC start, so the cleanup always runs).
 */
internal fun CoroutineScope.launchManualCheck(
    tracker: DesktopManualCheckTracker,
    crashReporter: CrashReporter,
    check: suspend () -> TaskResult,
): Boolean {
    if (!tracker.tryStart()) return false
    val job = launch(start = CoroutineStart.ATOMIC) {
        try {
            ensureActive()
            val result = check()
            when {
                !isActive -> tracker.finishCancelled()
                else -> tracker.finish(result !is TaskResult.Failure)
            }
        } catch (e: CancellationException) {
            tracker.finishCancelled()
            throw e
        } catch (e: Exception) {
            crashReporter.log("manual update check failed (${e::class.simpleName})")
            crashReporter.recordException(e)
        } finally {
            // Whatever ended the run (exception, error, cancellation), never leave it RUNNING
            if (tracker.isRunning) tracker.finish(false)
        }
    }
    tracker.track(job)
    return true
}
