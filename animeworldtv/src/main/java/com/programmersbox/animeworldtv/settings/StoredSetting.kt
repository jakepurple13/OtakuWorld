package com.programmersbox.animeworldtv.settings

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.datastore.InternalDataStoreHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The stored value, and every change to it. Null until it is read. */
@Composable
internal fun <T : Any> InternalDataStoreHandler<T>.stored(): T? {
    val value by remember(this) { asFlow() }.collectAsStateWithLifecycle(null)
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
