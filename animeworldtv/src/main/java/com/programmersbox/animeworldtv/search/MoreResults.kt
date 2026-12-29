package com.programmersbox.animeworldtv.search

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchUiState
import com.programmersbox.kmpuiviews.presentation.globalsearch.SourceOutcome
import com.programmersbox.kmpuiviews.presentation.globalsearch.SourceSearch
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** As long as the search itself waits for a source. */
private val Patience = 30.seconds

/**
 * What a source has found beyond its first page.
 *
 * @param page the next one to load
 */
internal data class More(val items: List<KmpItemModel> = emptyList(), val page: Int = 2, val status: Status = Status.Ready) {
    enum class Status { Ready, Loading, Failed, End }
}

/** Tells the sources of one search apart, and those of another search from them. */
internal fun GlobalSearchUiState.Results.rowKey(source: SourceSearch) = "$generation:${source.key}"

/**
 * Loads the next pages of single sources. It is a view model for the same reason as [ShownResults].
 *
 * @param searches the state of the search, whose results [shown] only has once there are any
 */
internal class MoreResults(searches: Flow<GlobalSearchUiState>, shown: Flow<GlobalSearchUiState>) : ViewModel() {
    private val loads = HashMap<String, Job>()
    private val _state = MutableStateFlow(emptyMap<String, More>())

    /** By [rowKey]. One that isn't here has only its first page. */
    val state: StateFlow<Map<String, More>> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            searches.generations().collect { generation ->
                loads.filterKeys { !it.isOf(generation) }.forEach { (key, load) ->
                    load.cancel()
                    loads -= key
                    set(key) { it.copy(status = More.Status.Ready) }
                }
            }
        }
        viewModelScope.launch {
            shown.generations().collect { generation -> _state.update { all -> all.filterKeys { it.isOf(generation) } } }
        }
    }

    private fun Flow<GlobalSearchUiState>.generations() =
        filterIsInstance<GlobalSearchUiState.Results>().map { it.generation }.distinctUntilChanged()

    private fun String.isOf(generation: Int) = startsWith("$generation:")

    private fun set(key: String, change: (More) -> More) = _state.update { it + (key to change(it[key] ?: More())) }

    /** Loads the next page of [source], or the one that failed. Does nothing while it loads. */
    fun load(results: GlobalSearchUiState.Results, source: SourceSearch) {
        val key = results.rowKey(source)
        val more = _state.value[key] ?: More()
        if (more.status == More.Status.Loading || more.status == More.Status.End) return
        set(key) { it.copy(status = More.Status.Loading) }
        loads[key] = viewModelScope.launch {
            val known = (source.outcome as? SourceOutcome.Found)?.items.orEmpty() + more.items
            val new = search(source, results.query, more.page)?.let { found ->
                val urls = known.mapTo(HashSet()) { it.url }
                found.filter { urls.add(it.url) }
            }
            loads -= key
            set(key) {
                when {
                    new == null -> it.copy(status = More.Status.Failed)
                    // Some sources answer every page with the first one
                    new.isEmpty() -> it.copy(status = More.Status.End)
                    else -> More(it.items + new, it.page + 1)
                }
            }
        }
    }

    /** Null if it failed. As the search does it for the first page. */
    private suspend fun search(source: SourceSearch, query: String, page: Int): List<KmpItemModel>? {
        // Not a child of the caller: an extension that blocks its thread must not hold up the timeout
        val work = CoroutineScope(Dispatchers.IO).async { source.source.apiService.search(query, page, emptyList()) }
        return try {
            withContext(Dispatchers.Default) { withTimeout(Patience) { work.await() } }
        } catch (e: Throwable) { // Errors too: extensions throw NoSuchMethodError etc.
            // The timeout and a source have their own CancellationException
            if (e is CancellationException) currentCoroutineContext().ensureActive()
            Log.w("MoreResults", "No more results: ${e::class.simpleName}")
            null
        } finally {
            work.cancel()
        }
    }
}
