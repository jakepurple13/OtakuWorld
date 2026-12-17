package com.programmersbox.kmpuiviews.domain

import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

data class SourceSearchResult(val source: KmpSourceInformation, val items: List<KmpItemModel>)

/** Searches every source in parallel; emits one result per source as each finishes. A source that throws emits an empty list after [onError]. */
fun searchSources(
    sources: List<KmpSourceInformation>,
    query: String,
    onError: suspend (KmpSourceInformation, Throwable) -> Unit = { _, _ -> },
): Flow<SourceSearchResult> = channelFlow {
    sources.forEach { source ->
        launch {
            val items = try {
                // searchSourceList swallows source errors, so call search directly to surface them.
                withContext(Dispatchers.IO) { source.apiService.search(query, 1, emptyList()) }
            } catch (e: Throwable) { // Errors too: extensions throw NoSuchMethodError etc.
                if (e is CancellationException) throw e
                onError(source, e)
                emptyList()
            }
            send(SourceSearchResult(source, items))
        }
    }
}
