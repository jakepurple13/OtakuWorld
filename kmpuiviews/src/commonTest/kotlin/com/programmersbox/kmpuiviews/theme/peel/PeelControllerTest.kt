package com.programmersbox.kmpuiviews.theme.peel

import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private class FakeBitmap : ImageBitmap {
    override val width = 1
    override val height = 1
    override val config = ImageBitmapConfig.Argb8888
    override val colorSpace: ColorSpace = ColorSpaces.Srgb
    override val hasAlpha = true
    override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
    override fun prepareToDraw() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class PeelControllerTest {
    @Test
    fun snapToCancelsAndAppliesInstantly() = runTest {
        val controller = PeelController("a") { FakeBitmap() }
        val gate = CompletableDeferred<Unit>()
        val job = launch { controller.change("b") { gate.await() } }
        advanceUntilIdle()
        assertNotNull(controller.overlay)
        controller.snapTo("c")
        advanceUntilIdle()
        assertEquals("c", controller.displayed)
        assertNull(controller.overlay)
        assertEquals(0f, controller.progress)
        assertTrue(job.isCompleted)
    }

    @Test
    fun snapshotFailureAppliesInstantly() = runTest {
        val controller = PeelController("a") { null }
        controller.change("b") { error("animate must not run") }
        assertEquals("b", controller.displayed)
        assertNull(controller.overlay)
    }

    @Test
    fun snapshotThrowAppliesInstantly() = runTest {
        val controller = PeelController("a") { throw IllegalStateException("no snapshot") }
        controller.change("b") { error("animate must not run") }
        assertEquals("b", controller.displayed)
        assertNull(controller.overlay)
    }

    @Test
    fun restartMidPeelJumpsToLatest() = runTest {
        val bitmaps = mutableListOf<ImageBitmap>()
        val controller = PeelController("a") { FakeBitmap().also { bitmaps.add(it) } }
        val started = CompletableDeferred<Unit>()
        var firstCancelled = false

        val first = launch {
            controller.change("b") { onFrame ->
                onFrame(0.3f)
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    firstCancelled = true
                }
            }
        }
        started.await()
        assertEquals("b", controller.displayed)
        assertSame(bitmaps[0], controller.overlay)

        val second = launch {
            controller.change("c") { onFrame -> onFrame(0.5f) }
        }
        advanceUntilIdle()

        assertTrue(first.isCancelled)
        assertTrue(firstCancelled)
        assertEquals(2, bitmaps.size)
        assertNotSame(bitmaps[0], bitmaps[1])
        assertEquals("c", controller.displayed)
        assertTrue(second.isCompleted)
        assertNull(controller.overlay)
        assertEquals(0f, controller.progress)
    }

    @Test
    fun cancelledPeelDoesNotClearSuccessorOverlay() = runTest {
        val controller = PeelController("a") { FakeBitmap() }
        val started = CompletableDeferred<Unit>()
        launch { controller.change("b") { started.complete(Unit); awaitCancellation() } }
        started.await()
        val gate = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        launch { controller.change("c") { secondStarted.complete(Unit); gate.await() } }
        secondStarted.await()
        assertNotNull(controller.overlay)
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(controller.overlay)
    }
}
