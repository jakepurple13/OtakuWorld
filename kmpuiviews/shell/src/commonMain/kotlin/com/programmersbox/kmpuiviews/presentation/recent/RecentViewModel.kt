package com.programmersbox.kmpuiviews.presentation.recent

import com.programmersbox.telemetry.events.SourceError
import com.programmersbox.kmpuiviews.telemetry.TelemetrySourceNamer
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.Buckets
import com.programmersbox.telemetry.events.OpenedFrom
import com.programmersbox.telemetry.events.Search
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.toDbModel
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SecondList
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.createConnectivity
import com.programmersbox.kmpuiviews.presentation.settings.languageorder.languageOrderState
import com.programmersbox.telemetry.CrashReporter
import com.programmersbox.kmpuiviews.repository.CurrentSourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.combineSources
import com.programmersbox.kmpuiviews.utils.dispatchIo
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.jetbrains.compose.resources.getString
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.banner_couldnt_load
import otakuworld.kmpuiviews.generated.resources.banner_retry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RecentViewModel(
    dao: ItemDao,
    sourceRepository: SourceRepository,
    currentSourceRepository: CurrentSourceRepository,
    settings: NewSettingsHandling,
    private val favoritesRepository: FavoritesRepository,
    private val exceptionDao: ExceptionDao,
    private val notifier: InAppNotifier,
    private val crashReporter: CrashReporter,
    private val analytics: Analytics = NoOpAnalytics,
    private val sourceNamer: TelemetrySourceNamer? = null,
) : ViewModel() {

    val favoriteList = mutableStateListOf<DbModel>()

    val observeNetwork = createConnectivity()
        .statusUpdates
        .map { it.isConnected }
        .flowOn(Dispatchers.IO)

    /** Null with no source, or once the last source was removed. */
    var currentSource by mutableStateOf<KmpApiService?>(null)
        private set

    private val recentFeed = SourceFeed(
        scope = viewModelScope,
        load = { source, page -> source.getRecentFlow(page).dispatchIo() },
        onError = { source, e -> onLoadError(BrowseList.Recent, source, e) },
    )

    private val secondFeed = SourceFeed(
        scope = viewModelScope,
        load = { source, page -> source.getListFlow(page).dispatchIo() },
        onError = { source, e -> onLoadError(BrowseList.Second, source, e) },
    )

    /** What the user picked. It carries across sources, so see [visibleList] for what is showing. */
    var selectedList by mutableStateOf(BrowseList.Recent)
        private set

    /** What the current source's second list holds. Null with no source. */
    val secondList: SecondList? get() = currentSource?.secondList

    val visibleList: BrowseList
        get() = if (secondList == SecondList.SameAsRecent) BrowseList.Recent else selectedList

    /** The feed of [visibleList]. */
    val feed: SourceFeed get() = feedOf(visibleList)

    /** True once [sources] holds what the first finished load found, so "nothing installed" isn't shown too early. */
    var sourcesLoaded by mutableStateOf(false)
        private set

    var searchText by mutableStateOf("")

    var searchResults by mutableStateOf<List<KmpItemModel>>(emptyList())
        private set

    var isSearching by mutableStateOf(false)
        private set

    private var searchJob: Job? = null

    val sources = mutableStateListOf<KmpSourceInformation>()

    var isIncognitoSource by mutableStateOf(false)

    init {
        // Same order as the source chooser: extension order, then the user's language order within each extension
        // Collected anew once loaded, so a list that comes with hasLoaded was read after the load, never before it
        sourceRepository.hasLoaded
            .flatMapLatest { hasLoaded ->
                combine(
                    combineSources(sourceRepository, dao),
                    languageOrderState(sourceRepository, settings),
                ) { list, languageOrder -> hasLoaded to list.groupBy { it.packageName }.values.flatMap(languageOrder::sort) }
            }
            .onEach { (hasLoaded, list) ->
                sources.clear()
                sources.addAll(list)
                sourcesLoaded = hasLoaded
            }
            .launchIn(viewModelScope)

        favoritesRepository
            .getAllFavoritesFlow()
            .onEach {
                favoriteList.clear()
                favoriteList.addAll(it)
            }
            .launchIn(viewModelScope)

        // CurrentSourceRepository can still hold the last source for a moment after it is removed
        combine(
            currentSourceRepository.asFlow(),
            sourceRepository.sources,
            sourceRepository.hasLoaded,
        ) { source, sources, hasLoaded -> source.takeUnless { hasLoaded && sources.isEmpty() } }
            .distinctUntilChanged()
            .onEach {
                currentSource = it
                clearSearch()
                recentFeed.setSource(it)
                secondFeed.setSource(it)
                feed.ensureLoaded()
            }
            .launchIn(viewModelScope)

        snapshotFlow { currentSource }
            .flatMapLatest { source -> source?.let { dao.getIncognitoSourceByName(it.serviceName) } ?: flowOf(null) }
            .onEach { isIncognitoSource = it?.isIncognito ?: false }
            .launchIn(viewModelScope)

        observeNetwork
            .onEach { if (it && feed.items.isEmpty() && feed.lastLoadFailed) feed.reset() }
            .launchIn(viewModelScope)
    }

    fun selectList(list: BrowseList) {
        selectedList = list
        feed.ensureLoaded()
    }

    fun search() {
        if (searchText.isBlank()) return
        searchJob?.cancel()
        val source = currentSource ?: return
        isSearching = true
        searchJob = viewModelScope.launch {
            try {
                source.searchSourceList(searchText, 1, feed.items).collect {
                    // The source may have changed while this one ignored cancellation
                    ensureActive()
                    searchResults = it
                    isSearching = false
                    analytics.log(Search(Search.SOURCE, sourceCount = 1, resultCount = Buckets.count(it.size)))
                }
            } finally {
                // A cancelled search was replaced by a newer one, which owns the searching flag
                if (isActive) isSearching = false
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchText = ""
        searchResults = emptyList()
        isSearching = false
    }

    internal fun feedOf(list: BrowseList): SourceFeed = when (list) {
        BrowseList.Recent -> recentFeed
        BrowseList.Second -> secondFeed
    }

    private suspend fun onLoadError(list: BrowseList, source: KmpApiService, error: Throwable) {
        val name = source.serviceName
        val operation = when (list) {
            BrowseList.Recent -> SourceError.RECENT
            BrowseList.Second -> SourceError.ALL
        }
        analytics.log(SourceError(sourceNamer?.name(name) ?: name, operation, error::class.simpleName ?: "Exception"))
        crashReporter.recordException(error)
        error.printStackTrace()
        exceptionDao.insertException(error)
        withContext(Dispatchers.Main) {
            notifier.error(
                title = getString(Res.string.banner_couldnt_load, name),
                subtitle = error.message,
                action = getString(Res.string.banner_retry),
                // By name, because an extension update replaces the instance
                onAction = { if (currentSource?.serviceName == name) feedOf(list).reset() },
            )
        }
    }

    fun favoriteAction(action: FavoriteAction) {
        when (action) {
            is FavoriteAction.Add -> {
                viewModelScope.launch {
                    favoritesRepository.addFavorite(action.info.toDbModel(), from = OpenedFrom.RECENT)
                }
            }

            is FavoriteAction.Remove -> {
                viewModelScope.launch {
                    favoritesRepository.removeFavorite(action.info.toDbModel(), userAction = true)
                }
            }
        }
    }

    sealed class FavoriteAction {
        data class Add(val info: KmpItemModel) : FavoriteAction()
        data class Remove(val info: KmpItemModel) : FavoriteAction()
    }
}