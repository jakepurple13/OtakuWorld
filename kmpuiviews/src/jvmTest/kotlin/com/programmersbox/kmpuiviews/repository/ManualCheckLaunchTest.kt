package com.programmersbox.kmpuiviews.repository

import com.programmersbox.telemetry.NoOpCrashReporter
import dev.nucleusframework.scheduler.TaskResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// runCurrent, not advanceUntilIdle: the latter skips backgroundScope work
@OptIn(ExperimentalCoroutinesApi::class)
class ManualCheckLaunchTest {

    @Test
    fun cancelBeforeStartEndsCancelledNotRunning() = runTest {
        val tracker = DesktopManualCheckTracker()
        var ran = false
        assertTrue(backgroundScope.launchManualCheck(tracker, NoOpCrashReporter) { ran = true; TaskResult.Success })
        // Not dispatched yet: cancel before the check starts
        tracker.cancel()
        runCurrent()

        assertFalse(tracker.isRunning)
        assertEquals("CANCELLED", tracker.state.value.single().state)
        assertNull(tracker.trackedJob)
        assertFalse(ran)
    }

    @Test
    fun stopMidRunEndsCancelledNotFailed() = runTest {
        val tracker = DesktopManualCheckTracker()
        backgroundScope.launchManualCheck(tracker, NoOpCrashReporter) { awaitCancellation() }
        runCurrent()
        assertTrue(tracker.isRunning)

        tracker.cancel()
        runCurrent()

        assertEquals("CANCELLED", tracker.state.value.single().state)
        assertNull(tracker.trackedJob)
    }

    @Test
    fun failureResultEndsFailedAndClearsJob() = runTest {
        val tracker = DesktopManualCheckTracker()
        backgroundScope.launchManualCheck(tracker, NoOpCrashReporter) { TaskResult.Failure("boom") }
        runCurrent()

        assertEquals("FAILED", tracker.state.value.single().state)
        assertNull(tracker.trackedJob)
    }

    @Test
    fun successEndsSucceeded() = runTest {
        val tracker = DesktopManualCheckTracker()
        backgroundScope.launchManualCheck(tracker, NoOpCrashReporter) { TaskResult.Success }
        runCurrent()

        assertEquals("SUCCEEDED", tracker.state.value.single().state)
    }

    @Test
    fun secondLaunchWhileRunningIsRejected() = runTest {
        val tracker = DesktopManualCheckTracker()
        backgroundScope.launchManualCheck(tracker, NoOpCrashReporter) { awaitCancellation() }
        assertFalse(backgroundScope.launchManualCheck(tracker, NoOpCrashReporter) { TaskResult.Success })
        tracker.cancel()
    }

    @Test
    fun desktopRepositoryCannotPrune() {
        assertFalse(WorkerRepositoryImpl(DesktopManualCheckTracker(), NoOpCrashReporter).canPruneWork)
    }
}
