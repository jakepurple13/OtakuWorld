package com.programmersbox.kmpuiviews.domain

import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

data class SourceSearchResult(val source: KmpSourceInformation, val items: List<KmpItemModel>, val error: Throwable? = null)

/**
 * Searches every source in parallel; emits one result per source as each finishes.
 * A source that throws, or does not answer within [timeout], emits an empty list with [SourceSearchResult.error] set, after [onError].
 * Cancelling the collector cancels the searches without calling [onError].
 */
fun searchSources(
    sources: List<KmpSourceInformation>,
    query: String,
    timeout: Duration = 30.seconds,
    onError: suspend (KmpSourceInformation, Throwable) -> Unit = { _, _ -> },
): Flow<SourceSearchResult> = channelFlow {
    sources.forEach { source ->
        launch {
            val result = try {
                SourceSearchResult(source, search(source, query, timeout))
            } catch (e: Throwable) { // Errors too: extensions throw NoSuchMethodError etc.
                // A source can throw its own CancellationException (a timeout); only rethrow if the collector is gone.
                if (e is CancellationException) currentCoroutineContext().ensureActive()
                onError(source, e)
                SourceSearchResult(source, emptyList(), e)
            }
            send(result)
        }
    }
}

private suspend fun search(source: KmpSourceInformation, query: String, timeout: Duration): List<KmpItemModel> {
    // Not a child of the caller: an extension that blocks its thread must not hold up the timeout.
    // searchSourceList swallows source errors, so call search directly to surface them.
    val work = CoroutineScope(Dispatchers.IO).async { source.apiService.search(query, 1, emptyList()) }
    return try {
        // Not IO: stuck extensions can fill that pool. Not the caller's: a test's virtual clock would fire the timeout early.
        withContext(Dispatchers.Default) { withTimeout(timeout) { work.await() } }
    } finally {
        work.cancel()
    }
}
