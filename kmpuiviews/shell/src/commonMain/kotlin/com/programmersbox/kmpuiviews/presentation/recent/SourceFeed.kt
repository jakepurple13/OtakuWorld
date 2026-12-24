package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class BrowseList { Recent, Second }

/** One paged list of the current source. Use it, and run [scope], on the main thread only. */
class SourceFeed(
    private val scope: CoroutineScope,
    private val load: (KmpApiService, page: Int) -> Flow<List<KmpItemModel>>,
    private val onError: suspend (KmpApiService, Throwable) -> Unit,
) {
    private val loaded = mutableStateListOf<KmpItemModel>()
    val items: List<KmpItemModel> by derivedStateOf { loaded.distinctBy { it.url } }

    val gridState = LazyGridState(0, 0)

    var isRefreshing by mutableStateOf(false)
        private set

    /** True when the last page load failed, so reconnecting should retry it. */
    var lastLoadFailed by mutableStateOf(false)
        private set

    /** True once a load was requested for the current source. */
    var hasStarted by mutableStateOf(false)
        private set

    private var source: KmpApiService? = null
    private var page = 1
    private var loadJob: Job? = null

    /** Clears the feed for [source]. Loads nothing until [ensureLoaded]. */
    fun setSource(source: KmpApiService?) {
        this.source = source
        clear()
        hasStarted = false
        gridState.requestScrollToItem(0)
    }

    /** Loads the first page, unless it was already requested. An empty feed whose load failed tries again. */
    fun ensureLoaded() {
        val shouldRetry = lastLoadFailed && loaded.isEmpty() && !isRefreshing
        if (!hasStarted || shouldRetry) reset()
    }

    fun reset() {
        clear()
        loadPage()
    }

    /** Loads the next page, or the last one again when it failed. */
    fun loadMore() {
        if (!hasStarted || loadJob?.isActive == true) return
        if (!lastLoadFailed) page++
        loadPage()
    }

    private fun clear() {
        loadJob?.cancel()
        isRefreshing = false
        lastLoadFailed = false
        page = 1
        loaded.clear()
    }

    private fun loadPage() {
        val source = source ?: return
        hasStarted = true
        lastLoadFailed = false
        isRefreshing = true
        loadJob = scope.launch {
            try {
                // A source can ignore cancellation, so check that this load wasn't replaced before using its answer
                load(source, page)
                    .catch {
                        ensureActive()
                        lastLoadFailed = true
                        onError(source, it)
                    }
                    .collect {
                        ensureActive()
                        loaded.addAll(it)
                    }
            } finally {
                // A cancelled load was replaced by a newer one, which owns the refreshing flag
                if (isActive) isRefreshing = false
            }
        }
    }
}
