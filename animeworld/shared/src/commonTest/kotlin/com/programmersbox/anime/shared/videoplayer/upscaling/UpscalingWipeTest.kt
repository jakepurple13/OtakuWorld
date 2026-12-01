package com.programmersbox.anime.shared.videoplayer.upscaling

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val FRAME_MS = 16L

/** Frame clock that ticks every [FRAME_MS] of virtual time. */
private class TestFrameClock(private val scheduler: TestCoroutineScheduler) : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
        delay(FRAME_MS)
        return onFrame(scheduler.currentTime * 1_000_000)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class UpscalingWipeTest {
    @Test
    fun switchAnimatesAndClearsPrevious() = runTest {
        val wipe = UpscalingWipe(Upscaling.Off)
        launch(TestFrameClock(testScheduler)) { wipe.switchTo(Upscaling.Fsr) }
        advanceTimeBy(100)
        runCurrent()
        assertEquals(Upscaling.Off, wipe.previous)
        assertEquals(WipeDirection.Forward, wipe.direction)
        assertTrue(wipe.progress > 0f && wipe.progress < 1f, "progress ${wipe.progress}")

        advanceUntilIdle()
        assertNull(wipe.previous)
        assertEquals(1f, wipe.progress)
        assertEquals(Upscaling.Fsr, wipe.shown)
    }

    @Test
    fun switchMidWipeSnapsPrevious() = runTest {
        val wipe = UpscalingWipe(Upscaling.Off)
        val clock = TestFrameClock(testScheduler)
        launch(clock) { wipe.switchTo(Upscaling.Anime4k) }
        advanceTimeBy(100)
        launch(clock) { wipe.switchTo(Upscaling.Fsr) }
        runCurrent()
        assertEquals(Upscaling.Anime4k, wipe.previous)
        assertEquals(Upscaling.Fsr, wipe.shown)
        assertEquals(WipeDirection.Backward, wipe.direction)

        advanceUntilIdle()
        assertNull(wipe.previous)
        assertEquals(Upscaling.Fsr, wipe.shown)
    }

    @Test
    fun firstFrameTimeoutStillWipes() = runTest {
        val wipe = UpscalingWipe(Upscaling.Off)
        val start = currentTime
        launch(TestFrameClock(testScheduler)) {
            wipe.switchTo(Upscaling.Fsr, awaitFirstFrame = { awaitCancellation() })
        }
        advanceUntilIdle()
        assertNull(wipe.previous)
        assertEquals(1f, wipe.progress)
        // Timeout plus the wipe; Animatable spends one frame picking its start time and one landing.
        val limit = UPSCALE_FIRST_FRAME_TIMEOUT_MS + UPSCALE_WIPE_MS + 2 * FRAME_MS
        assertTrue(currentTime - start <= limit, "took ${currentTime - start} ms")
    }

    @Test
    fun snapToShowsModeWithoutWipe() = runTest {
        val wipe = UpscalingWipe(Upscaling.Off)
        wipe.snapTo(Upscaling.Anime4k)
        assertEquals(Upscaling.Anime4k, wipe.shown)
        assertNull(wipe.previous)
        assertEquals(1f, wipe.progress)
    }

    @Test
    fun snapToMidWipeEndsIt() = runTest {
        val wipe = UpscalingWipe(Upscaling.Off)
        val clock = TestFrameClock(testScheduler)
        launch(clock) { wipe.switchTo(Upscaling.Anime4k) }
        advanceTimeBy(100)
        launch(clock) { wipe.snapTo(Upscaling.Fsr) }
        runCurrent()
        assertEquals(Upscaling.Fsr, wipe.shown)
        assertNull(wipe.previous)
        assertEquals(1f, wipe.progress)

        advanceUntilIdle()
        assertEquals(Upscaling.Fsr, wipe.shown)
        assertNull(wipe.previous)
        assertEquals(1f, wipe.progress)
    }
}
