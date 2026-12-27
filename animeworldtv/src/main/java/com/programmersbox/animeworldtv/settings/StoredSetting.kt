package com.programmersbox.animeworldtv.settings

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How long after a read that failed. */
private const val AGAIN_MILLIS = 2_000L

/** Reads again after an error, which would end the changes. [onError] runs at each. */
internal fun <T> Flow<T>.readAgain(onError: suspend () -> Unit = {}): Flow<T> = retryWhen { cause, _ ->
    if (cause !is Exception) return@retryWhen false
    Log.w("Settings", "Not read: ${cause::class.simpleName}")
    onError()
    delay(AGAIN_MILLIS)
    true
}

/**
 * The stored value, and every change to it. Null until it is read. `setting.stored { asFlow() }` works for each of the
 * app's kinds of stores, which have no type in common.
 */
@Composable
internal fun <H : Any, T : Any> H.stored(flow: H.() -> Flow<T>): T? {
    val value by remember(this) { flow().readAgain() }.collectAsStateWithLifecycle(null)
    return value
}

/** Runs what stores a setting, in the order of the calls and to its end, also when the page closes right after it. */
@Composable
internal fun rememberSave(): (suspend () -> Unit) -> Unit {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        { store ->
            // Starts at once, or closing the page could come before it
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    withContext(NonCancellable) { store() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The row still shows what is stored
                    Log.w("Settings", "Not stored: ${e::class.simpleName}")
                }
            }
        }
    }
}
