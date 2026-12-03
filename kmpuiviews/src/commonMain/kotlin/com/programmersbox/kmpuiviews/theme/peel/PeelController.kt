package com.programmersbox.kmpuiviews.theme.peel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlin.coroutines.coroutineContext

/**
 * Drives a peel: snapshots the old screen, swaps [displayed] to the new value, then animates [progress].
 * A new [change] cancels a running peel; the old overlay is dropped and the new change takes a fresh snapshot.
 */
class PeelController<T>(
    initial: T,
    private val snapshot: suspend () -> ImageBitmap?,
) {
    var displayed: T by mutableStateOf(initial)
        private set
    var overlay: ImageBitmap? by mutableStateOf(null)
        private set
    var progress: Float by mutableFloatStateOf(0f)
        private set

    private var current: Job? = null

    /** Applies [target] immediately: cancels any running change and drops the overlay. */
    fun snapTo(target: T) {
        current?.cancel()
        current = null
        displayed = target
        overlay = null
        progress = 0f
    }

    suspend fun change(target: T, animate: suspend (onFrame: (Float) -> Unit) -> Unit) {
        current?.cancelAndJoin()
        coroutineScope {
            val job = coroutineContext[Job]
            current = job
            val bitmap = try {
                snapshot()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (bitmap == null) {
                displayed = target
                overlay = null
                progress = 0f
                return@coroutineScope
            }
            overlay = bitmap
            displayed = target
            progress = 0f
            try {
                animate { progress = it }
            } finally {
                // Only the latest change owns the overlay; a cancelled one must not clear its successor's.
                if (current === job) {
                    overlay = null
                    progress = 0f
                    current = null
                }
            }
        }
    }
}
