package com.programmersbox.kmpuiviews.presentation.globalsearch

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.createConnectivity
import com.programmersbox.kmpuiviews.domain.SearchLanguagesState
import com.programmersbox.kmpuiviews.domain.searchLanguagesState
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.telemetry.TelemetrySourceNamer
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.Buckets
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.events.Search
import com.programmersbox.telemetry.events.SourceError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/** [connected] is as in [GlobalSearchSession]. */
class GlobalSearchViewModel(
    handle: Screen.GlobalSearchScreen,
    sourceRepository: SourceRepository,
    private val historyDao: HistoryDao,
    favoritesRepository: FavoritesRepository,
    private val exceptionDao: ExceptionDao,
    settings: NewSettingsHandling,
    private val analytics: Analytics = NoOpAnalytics,
    private val sourceNamer: TelemetrySourceNamer? = null,
    connected: Flow<Boolean> = createConnectivity().statusUpdates.map { it.isConnected }.offlineUntilAnswered(),
) : ViewModel() {

    private val languagesFlow = searchLanguagesState(sourceRepository, settings)

    val languages: StateFlow<SearchLanguagesState?> = languagesFlow.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val searchText = TextFieldState(handle.title.orEmpty())

    private val typed = snapshotFlow { searchText.text.toString() }

    val favoriteUrls: StateFlow<Set<String>> = favoritesRepository
        .getAllFavoritesFlow()
        .map { favorites -> favorites.map { it.url }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Recent searches that contain the typed text. Not a query: LIKE would read a typed % or _ as a wildcard. */
    val recent: StateFlow<List<HistoryItem>> = combine(historyDao.getAllHistory(), typed) { history, text ->
        history.filter { it.searchText.contains(text.trim(), ignoreCase = true) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val session = GlobalSearchSession(
        scope = viewModelScope,
        languages = languagesFlow,
        hasLoaded = sourceRepository.hasLoaded,
        connected = connected,
        favoriteUrls = favoriteUrls,
        typed = typed,
        onFirstFailure = ::report,
        onFinished = { sourceCount, resultCount ->
            analytics.log(Search(Search.GLOBAL, sourceCount = sourceCount, resultCount = Buckets.count(resultCount)))
        },
    )

    init {
        session.search(searchText.text.toString())
    }

    /** Searches [text] and adds it to the recent searches. Does nothing when it is blank. */
    fun submit(text: String) {
        val query = text.trim()
        if (query.isEmpty()) return
        searchText.setTextAndPlaceCursorAtEnd(query)
        viewModelScope.launch {
            historyDao.insertHistory(HistoryItem(time = Clock.System.now().toEpochMilliseconds(), searchText = query))
        }
        session.search(query)
    }

    fun deleteRecent(item: HistoryItem) {
        viewModelScope.launch { historyDao.deleteHistory(item) }
    }

    /** Puts the searched text back in the field, which shows its results again. False when there is nothing to put back. */
    fun stopEditing(): Boolean {
        val query = session.lastQuery ?: return false
        if (searchText.text.trim().toString() == query) return false
        searchText.setTextAndPlaceCursorAtEnd(query)
        return true
    }

    /** Searches every failed source again. */
    fun retryAll() {
        val sources = languages.value?.sourcesToSearch().orEmpty()
        session.retry(sources.map { SourceSearch(it, SourceOutcome.Failed).key }.toSet())
    }

    private fun report(source: KmpSourceInformation, error: Throwable) {
        val name = source.apiService.serviceName
        analytics.log(SourceError(sourceNamer?.name(name) ?: name, SourceError.SEARCH, error::class.simpleName ?: "Exception"))
        // On its own, so a new search does not cancel it
        viewModelScope.launch {
            try {
                exceptionDao.insertException(error)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Only the entry on the Exceptions screen is lost
            }
        }
    }
}

/**
 * Starts with false when the check gives no answer for 2 seconds. On desktop the check is a web request that can hang
 * for 10 seconds, and a search waits for its answer. Offline has a button to search at once, and the search still
 * runs by itself when the check answers.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<Boolean>.offlineUntilAnswered(): Flow<Boolean> = this
    .map<Boolean, Boolean?> { it }
    .onStart { emit(null) }
    .transformLatest { online ->
        if (online == null) delay(2.seconds)
        emit(online ?: false)
    }
