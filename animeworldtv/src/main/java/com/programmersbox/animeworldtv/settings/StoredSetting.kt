package com.programmersbox.animeworldtv.settings

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/** How long after a read that failed. Twice as long after each that follows, up to [MAX_AGAIN_MILLIS]. */
private const val AGAIN_MILLIS = 2_000L
private const val MAX_AGAIN_MILLIS = 60_000L

/** Reads again after an error, which would end the changes. [onError] runs at each. */
internal fun <T> Flow<T>.readAgain(onError: suspend () -> Unit = {}): Flow<T> = flow {
    var wait = AGAIN_MILLIS
    emitAll(
        onEach { wait = AGAIN_MILLIS }.retryWhen { cause, _ ->
            if (cause !is Exception) return@retryWhen false
            Log.w("Settings", "Not read: ${cause::class.simpleName}")
            onError()
            delay(wait)
            wait = (wait * 2).coerceAtMost(MAX_AGAIN_MILLIS)
            true
        }
    )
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

/** How often something wasn't stored. Only for the main thread. */
internal var failedSaves = 0
    private set

/**
 * Runs what stores a setting, in the order of the calls and to its end, also when the page closes right after it.
 *
 * @param failed what the user is told when it didn't work
 */
@Composable
internal fun rememberSave(failed: String = "Couldn't save that"): (suspend () -> Unit) -> Unit {
    val scope = rememberCoroutineScope()
    val notifier = koinInject<InAppNotifier>()
    return remember(scope, notifier, failed) {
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
                    failedSaves++
                    // One at a time, or holding a key would fill the screen with them
                    notifier.error(failed, key = "save")
                }
            }
        }
    }
}
