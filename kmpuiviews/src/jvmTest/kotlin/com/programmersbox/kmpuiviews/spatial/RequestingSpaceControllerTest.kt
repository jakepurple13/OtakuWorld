@file:OptIn(ExperimentalCoroutinesApi::class)

package com.programmersbox.kmpuiviews.spatial

import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.programmersbox.datastore.otakuDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class RequestingSpaceControllerTest {

    private val requests = mutableListOf<Space>()
    private var failures = 0

    @BeforeTest
    fun setUp() {
        otakuDataStore = PreferenceDataStoreFactory.createWithPath(
            produceFile = { File(createTempDirectory("space").toFile(), "otaku.preferences_pb").toOkioPath() },
        )
    }

    private fun TestScope.controller(
        centerWindow: suspend () -> Unit = {},
        answer: suspend () -> SpaceResult,
    ) = RequestingSpaceController(
        scope = backgroundScope,
        request = { requests += it; answer() },
        onFailed = { failures++ },
        centerWindow = centerWindow,
    ).apply { onResumed(true) }

    @Test
    fun a_second_press_while_switching_is_ignored() = runTest {
        val answer = CompletableDeferred<SpaceResult>()
        val controller = controller { answer.await() }

        controller.enterFullSpace()
        controller.enterFullSpace()
        runCurrent()
        controller.exitFullSpace()
        runCurrent()

        assertEquals(listOf(Space.Full), requests)
        assertTrue(controller.switching)
    }

    @Test
    fun a_refused_request_keeps_the_space_and_reports() = runTest {
        val controller = controller { SpaceResult.Error }

        controller.enterFullSpace()
        runCurrent()

        assertEquals(Space.Home, controller.space)
        assertEquals(1, failures)
        assertFalse(controller.switching)
    }

    @Test
    fun a_request_that_throws_is_a_failed_switch() = runTest {
        val controller = controller { error("no session") }

        controller.enterFullSpace()
        runCurrent()

        assertEquals(Space.Home, controller.space)
        assertEquals(1, failures)
        assertFalse(controller.switching)
        controller.enterFullSpace()
        runCurrent()
        assertEquals(listOf(Space.Full, Space.Full), requests)
    }

    /** It must not look like the app itself was closed. */
    @Test
    fun a_request_that_cancels_itself_is_a_failed_switch() = runTest {
        val controller = controller { throw CancellationException("gave up") }

        controller.enterFullSpace()
        runCurrent()

        assertEquals(1, failures)
        assertFalse(controller.switching)
    }

    @Test
    fun closing_the_app_while_switching_reports_nothing() = runTest {
        val app = CoroutineScope(coroutineContext + Job())
        val controller = RequestingSpaceController(app, { awaitCancellation() }, { failures++ })
        controller.onResumed(true)
        controller.enterFullSpace()
        runCurrent()

        app.cancel()
        runCurrent()

        assertEquals(0, failures)
        assertFalse(controller.switching)
    }

    @Test
    fun the_space_follows_the_system() = runTest {
        val controller = controller { SpaceResult.Success }
        controller.onSystemSpace(Space.Full)
        assertEquals(Space.Full, controller.space)

        controller.onSystemSpace(Space.Home)
        controller.enterFullSpace()
        runCurrent()
        controller.onSystemSpace(Space.Home)
        runCurrent()

        assertEquals(Space.Home, controller.space)
    }

    @Test
    fun success_still_waits_for_the_system() = runTest {
        val controller = controller { SpaceResult.Success }

        controller.enterFullSpace()
        runCurrent()
        assertEquals(Space.Home, controller.space)
        assertTrue(controller.switching)

        controller.onSystemSpace(Space.Full)
        runCurrent()
        assertFalse(controller.switching)
        assertEquals(0, failures)
    }

    @Test
    fun a_switch_that_never_happens_can_be_tried_again() = runTest {
        val controller = controller { awaitCancellation() }

        controller.enterFullSpace()
        runCurrent()
        advanceTimeBy(1.minutes)

        assertEquals(1, failures)
        assertFalse(controller.switching)
        controller.enterFullSpace()
        runCurrent()
        assertEquals(listOf(Space.Full, Space.Full), requests)
    }

    @Test
    fun time_under_a_system_dialog_does_not_count() = runTest {
        val answer = CompletableDeferred<SpaceResult>()
        val controller = controller { answer.await() }

        controller.enterFullSpace()
        controller.onResumed(false)
        advanceTimeBy(1.minutes)
        controller.exitFullSpace()
        runCurrent()
        assertEquals(listOf(Space.Full), requests)
        assertTrue(controller.switching)

        controller.onResumed(true)
        advanceTimeBy(1.seconds)
        assertTrue(controller.switching)
        answer.complete(SpaceResult.Success)
        controller.onSystemSpace(Space.Full)
        runCurrent()

        assertFalse(controller.switching)
        assertEquals(0, failures)
    }

    @Test
    fun a_switch_that_never_happens_fails_after_the_dialog_closes() = runTest {
        val controller = controller { awaitCancellation() }

        controller.enterFullSpace()
        controller.onResumed(false)
        advanceTimeBy(1.minutes)
        controller.onResumed(true)
        advanceTimeBy(1.minutes)

        assertEquals(1, failures)
        assertFalse(controller.switching)
    }

    @Test
    fun a_switch_that_comes_after_a_failure_is_followed_silently() = runTest {
        val controller = controller { awaitCancellation() }
        controller.enterFullSpace()
        advanceTimeBy(1.minutes)
        assertEquals(1, failures)

        controller.onSystemSpace(Space.Full)
        advanceTimeBy(1.minutes)

        assertEquals(Space.Full, controller.space)
        assertFalse(controller.switching)
        assertEquals(1, failures)
    }

    @Test
    fun leaving_waits_until_the_window_is_in_the_center() = runTest {
        val centered = CompletableDeferred<Unit>()
        val controller = controller(centerWindow = { centered.await() }) { SpaceResult.Success }
        controller.onSystemSpace(Space.Full)

        controller.exitFullSpace()
        assertTrue(controller.leavingFullSpace)
        runCurrent()
        assertEquals(emptyList(), requests)

        centered.complete(Unit)
        runCurrent()
        assertEquals(listOf(Space.Home), requests)
        // Until the system is done, or the window would go down again too early.
        assertTrue(controller.leavingFullSpace)

        controller.onSystemSpace(Space.Home)
        runCurrent()
        assertFalse(controller.leavingFullSpace)
    }

    @Test
    fun entering_does_not_wait_for_the_window() = runTest {
        val controller = controller(centerWindow = { awaitCancellation() }) { SpaceResult.Success }

        controller.enterFullSpace()
        runCurrent()

        assertEquals(listOf(Space.Full), requests)
        assertFalse(controller.leavingFullSpace)
    }

    @Test
    fun a_failed_exit_is_no_longer_leaving() = runTest {
        val controller = controller { SpaceResult.Error }
        controller.onSystemSpace(Space.Full)

        controller.exitFullSpace()
        runCurrent()

        assertEquals(1, failures)
        assertFalse(controller.leavingFullSpace)
    }

    @Test
    fun a_window_that_never_gets_to_the_center_is_a_failed_exit() = runTest {
        val controller = controller(centerWindow = { awaitCancellation() }) { SpaceResult.Success }
        controller.onSystemSpace(Space.Full)

        controller.exitFullSpace()
        advanceTimeBy(1.minutes)

        assertEquals(emptyList(), requests)
        assertEquals(1, failures)
        assertFalse(controller.leavingFullSpace)
        assertFalse(controller.switching)
    }

    @Test
    fun only_a_lowered_window_takes_time_to_center() = runTest {
        awaitCentered(0.dp)
        assertEquals(0, testScheduler.currentTime)

        awaitCentered(385.dp)
        assertTrue(testScheduler.currentTime > 0)
    }

    @Test
    fun asking_for_the_current_space_does_nothing() = runTest {
        val controller = controller { SpaceResult.Success }

        controller.exitFullSpace()
        runCurrent()

        assertEquals(emptyList(), requests)
        assertFalse(controller.switching)
    }

    @Test
    fun surroundings_are_saved_and_restored() = runTest {
        val controller = controller { SpaceResult.Success }
        assertEquals(Surroundings.MyRoom, controller.surroundings)

        controller.setSurroundings(Surroundings.Virtual)
        awaitVirtual(controller)

        awaitVirtual(controller { SpaceResult.Success })
    }

    /** The store works on its own threads, so its value arrives in real time. */
    private fun TestScope.awaitVirtual(controller: SpaceController) {
        val deadline = TimeSource.Monotonic.markNow() + 10.seconds
        while (controller.surroundings != Surroundings.Virtual) {
            check(deadline.hasNotPassedNow()) { "The surroundings never arrived" }
            runCurrent()
            Thread.sleep(5)
        }
    }
}
