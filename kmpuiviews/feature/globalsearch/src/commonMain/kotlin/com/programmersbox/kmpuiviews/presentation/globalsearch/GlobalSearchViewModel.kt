package com.programmersbox.kmpuiviews.presentation.globalsearch

import androidx.compose.foundation.text.input.TextFieldState
import com.programmersbox.telemetry.events.SourceError
import com.programmersbox.kmpuiviews.telemetry.TelemetrySourceNamer
import com.programmersbox.telemetry.events.Search
import com.programmersbox.telemetry.Buckets
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.Analytics
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.createConnectivity
import com.programmersbox.kmpuiviews.domain.searchLanguagesState
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.utils.dispatchIoAndCatchList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GlobalSearchViewModel(
    handle: Screen.GlobalSearchScreen,
    val sourceRepository: SourceRepository,
    val dao: HistoryDao,
    private val exceptionDao: ExceptionDao,
    settings: NewSettingsHandling,
    private val analytics: Analytics = NoOpAnalytics,
    private val sourceNamer: TelemetrySourceNamer? = null,
) : ViewModel() {

    private val languagesFlow = searchLanguagesState(sourceRepository, settings)

    val languages = languagesFlow.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val initialSearch: String = handle.title ?: ""

    val observeNetwork = createConnectivity()
        .statusUpdates
        .map { it.isConnected }
        .flowOn(Dispatchers.IO)

    var searchText by mutableStateOf(TextFieldState(initialSearch))
    var searchListPublisher by mutableStateOf<List<SearchModel>>(emptyList())
    var isRefreshing by mutableStateOf(false)
    var isSearching by mutableStateOf(false)

    /** The query behind [searchListPublisher], which can differ from [searchText] once the user edits it. */
    var searchedText by mutableStateOf("")
        private set

    private var searchJob: Job? = null

    init {
        if (initialSearch.isNotEmpty()) {
            searchForItems()
        }
    }

    fun searchForItems() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            // this populates dynamically
            isRefreshing = true
            isSearching = true
            searchListPublisher = emptyList()
            searchedText = searchText.text.toString()
            //TODO: Add option to have live population or all at once
            searchFlow().collect()
            //searchAllFlow()
            analytics.log(
                Search(
                    Search.GLOBAL,
                    sourceCount = languagesFlow.first().sourcesToSearch().size,
                    resultCount = Buckets.count(searchListPublisher.sumOf { it.data.size }),
                )
            )
            isRefreshing = false
            isSearching = false
        }
    }

    private fun searchFlow() = channelFlow {
        languagesFlow
            .first()
            .sourcesToSearch()
            .map { a ->
                a
                    .apiService
                    .searchSourceList(searchText.text.toString(), list = emptyList())
                    .dispatchIoAndCatchList { e ->
                        val s = a.apiService.serviceName
                        analytics.log(SourceError(sourceNamer?.name(s) ?: s, SourceError.SEARCH, e::class.simpleName ?: "Exception"))
                    }
                    .map { SearchModel(a.apiService.displayName, it, a.apiService.language, a.apiService.serviceName) }
                    .filter { it.data.isNotEmpty() }
                    .onEach {
                        searchListPublisher += it
                        // Stop the placeholder once there is something to show; searchForItems clears it when every source is done
                        isRefreshing = false
                    }
                    .catch { exceptionDao.insertException(it) }
            }
            .forEach { launch { send(it.firstOrNull()) } }
    }

    private suspend fun searchAllFlow() {
        // this populates after it all finishes
        val d = coroutineScope {
            sourceRepository
                .list
                .map { a ->
                    async {
                        a
                            .apiService
                            .searchSourceList(searchText.text.toString(), list = emptyList())
                            .dispatchIoAndCatchList()
                            .map { SearchModel(a.apiService.displayName, it, a.apiService.language, a.apiService.serviceName) }
                            .filter { it.data.isNotEmpty() }
                            .firstOrNull()
                    }
                }
                .awaitAll()
                .filterNotNull()
        }
        searchListPublisher = d
        isRefreshing = false
    }

}

data class SearchModel(
    val apiName: String,
    val data: List<KmpItemModel>,
    val language: String? = null,
    val serviceName: String,
) {
    /** [apiName] without the language suffix, which is shown as a badge instead. */
    val title: String get() = language?.let { apiName.removeSuffix(" ($it)") } ?: apiName
}