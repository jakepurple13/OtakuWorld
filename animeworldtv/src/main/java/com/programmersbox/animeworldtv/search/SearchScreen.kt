package com.programmersbox.animeworldtv.search

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import com.programmersbox.animeworldtv.details.StartEpisode
import com.programmersbox.animeworldtv.extensions.NoExtensionsMessage
import com.programmersbox.animeworldtv.extensions.waitForTrust
import com.programmersbox.animeworldtv.shell.goToDetails
import com.programmersbox.animeworldtv.shell.goToExtensions
import com.programmersbox.animeworldtv.titles.AddToListPanel
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitlePanel
import com.programmersbox.animeworldtv.titles.toTitleCard
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.SourceOrder
import com.programmersbox.favoritesdatabase.toDbModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchUiState
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchViewModel
import com.programmersbox.kmpuiviews.presentation.globalsearch.SourceOutcome
import com.programmersbox.kmpuiviews.presentation.globalsearch.SourceSearch
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import java.util.UUID

/** How long nothing may be typed before it is searched. */
private const val TYPING_PAUSE_MILLIS = 600L

/** A shorter text would match nearly everything. */
private const val MIN_LENGTH = 2

private const val EXTENSIONS = "extensions"

/**
 * What Search shows.
 *
 * @param results may be those of the search before, while the next one has none yet
 * @param progress null when nothing was searched
 * @param recent the recent searches, the latest first
 * @param favorites the URLs of all favorites
 * @param more what was loaded beyond the first page, by [rowKey]
 * @param order the place of each package among the sources
 * @param extensionsWait whether some are installed that don't run until the user trusts them
 */
internal data class SearchUi(
    val results: GlobalSearchUiState,
    val progress: SearchProgress?,
    val recent: List<HistoryItem>,
    val favorites: Set<String>,
    val more: Map<String, More> = emptyMap(),
    val order: Map<String, Int> = emptyMap(),
    val extensionsWait: Boolean = false,
)

class SearchActions(
    val searchAgain: (HistoryItem) -> Unit,
    val removeRecent: (HistoryItem) -> Unit,
    val open: (KmpItemModel) -> Unit,
    val setFavorite: (KmpItemModel, favorite: Boolean) -> Unit,
    /** Keeps what is on screen in its place when more sources answer. */
    val holdResults: () -> Unit,
    val retry: (SourceSearch) -> Unit,
    val retryAll: () -> Unit,
    /** Loads the next page of a source into its row. */
    val loadMore: (SourceSearch) -> Unit,
    val searchNow: () -> Unit,
    /** Searches what is typed without waiting for more. */
    val searchTyped: () -> Unit,
    val getExtensions: () -> Unit,
)

/**
 * The results to show for [states]. The search itself has none to show from the first new letter on, and this keeps the
 * old ones until there are others. It is a view model so that they are still there after a visit to Details.
 *
 * @param sourceOrder as it is stored
 */
internal class ShownResults(states: StateFlow<GlobalSearchUiState>, sourceOrder: Flow<List<SourceOrder>>) : ViewModel() {
    private val nothing: GlobalSearchUiState = GlobalSearchUiState.Start("")

    val state: StateFlow<GlobalSearchUiState> = states
        .scan(nothing) { shown, new ->
            when {
                new.hasNothingYet && shown.isWorthKeeping -> shown
                new is GlobalSearchUiState.Start -> nothing
                else -> new
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, nothing)

    /** The place of each package. Known at once after a visit to Details, so the rows don't move then. */
    val order: StateFlow<Map<String, Int>> = sourceOrder
        .map { rows -> rows.associate { it.source to it.order } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyMap())
}

/** Something is typed, but no source has found anything for it so far. */
private val GlobalSearchUiState.hasNothingYet
    get() = when (this) {
        is GlobalSearchUiState.Start -> typed.isNotEmpty()
        is GlobalSearchUiState.Results -> resultCount == 0
        else -> false
    }

/** Not a search that has found nothing so far: when it is left, nothing would ever replace its loading state. */
private val GlobalSearchUiState.isWorthKeeping
    get() = when (this) {
        is GlobalSearchUiState.Results -> resultCount > 0
        is GlobalSearchUiState.NoMatches, is GlobalSearchUiState.AllFailed, GlobalSearchUiState.Offline -> true
        else -> false
    }

private fun GlobalSearchUiState.progress(): SearchProgress? = when (this) {
    is GlobalSearchUiState.Results -> {
        val failed = sources.count { it.outcome == SourceOutcome.Failed }
        SearchProgress(
            answered = sources.count { it.outcome != SourceOutcome.Searching } - failed,
            failed = failed,
            total = sources.size,
            searching = !finished,
        )
    }

    is GlobalSearchUiState.NoMatches -> SearchProgress(answered, failed.size, answered + failed.size, searching = false)
    is GlobalSearchUiState.AllFailed -> SearchProgress(answered = 0, failed = sourceCount, total = sourceCount, searching = false)
    else -> null
}

/**
 * Search, opened from the page of [title] to find it in other sources.
 *
 * @param id makes every one a page of its own, so that Back leads to the page it was opened from and nothing that was
 * typed on an older one is left
 */
@Serializable
data class FindTitle(val title: String, val id: String = UUID.randomUUID().toString()) : NavKey

/** Searches every source, with letters to type on the left. */
@Composable
fun SearchScreen(viewModel: GlobalSearchViewModel) {
    val session = viewModel.session
    val itemDao = koinInject<ItemDao>()
    val shownResults = viewModel { ShownResults(session.state, itemDao.getSourceOrder()) }
    val moreResults = viewModel { MoreResults(session.state, shownResults.state) }
    val favoritesRepository = koinInject<FavoritesRepository>()
    val notifier = koinInject<InAppNotifier>()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val startEpisode = koinInject<StartEpisode>()
    val actions = remember(viewModel, shownResults, moreResults, favoritesRepository, navActions, startEpisode) {
        SearchActions(
            searchAgain = { viewModel.submit(it.searchText) },
            removeRecent = viewModel::deleteRecent,
            open = { item ->
                (shownResults.state.value as? GlobalSearchUiState.Results)?.let { viewModel.addToRecent(it.query) }
                startEpisode.put(item.url, null)
                navActions.goToDetails(item, OpenedFrom.SEARCH)
            },
            setFavorite = { item, favorite ->
                viewModel.viewModelScope.launch {
                    if (favorite) {
                        favoritesRepository.addFavorite(item.toDbModel(), from = OpenedFrom.LONG_PRESS)
                    } else {
                        favoritesRepository.removeFavorite(item.toDbModel(), userAction = true)
                    }
                }
            },
            holdResults = session::hold,
            // The page shows none of these while another text is typed
            retry = {
                viewModel.stopEditing()
                session.retry(setOf(it.key))
            },
            retryAll = {
                viewModel.stopEditing()
                session.retryAll()
            },
            loadMore = { source ->
                (shownResults.state.value as? GlobalSearchUiState.Results)?.let { moreResults.load(it, source) }
            },
            searchNow = {
                viewModel.stopEditing()
                session.searchNow()
            },
            searchTyped = {
                val query = viewModel.searchText.text.trim().toString()
                if (query.isNotEmpty() && query != session.lastQuery) session.search(query)
            },
            getExtensions = navActions::goToExtensions,
        )
    }
    val onVoice = rememberVoiceSearch(
        onText = viewModel::submit,
        onFailure = { notifier.error("Couldn't start voice search") },
    )

    LaunchedEffect(viewModel) {
        snapshotFlow { viewModel.searchText.text.toString() }.collectLatest { typed ->
            delay(TYPING_PAUSE_MILLIS)
            val query = typed.trim()
            if (query.length >= MIN_LENGTH && query != session.lastQuery) session.search(query)
        }
    }

    val state = session.state.collectAsState()
    val shownState = shownResults.state.collectAsState()
    val shown by shownState
    val recent by viewModel.recent.collectAsState()
    val favorites by viewModel.favoriteUrls.collectAsState()
    val more by moreResults.state.collectAsState()
    val order by shownResults.order.collectAsState()
    val installed by koinInject<SourceRepository>().sources.collectAsState()
    // The state changes with every letter, and this doesn't
    val progress by remember(state, shownState) {
        derivedStateOf {
            if (state.value !is GlobalSearchUiState.Start) {
                state.value.progress()
            } else {
                // The rest of a search that was left never shows
                shownState.value.progress()?.takeIf { !it.searching }
            }
        }
    }
    SearchContent(
        text = viewModel.searchText,
        ui = remember(shown, progress, recent, favorites, more, order, installed) {
            // The search also asks those that don't run
            val results = if (installed.isNotEmpty() && installed.all { it.apiService.notWorking }) GlobalSearchUiState.NoSources else shown
            SearchUi(results, progress, recent, favorites, more, order, installed.waitForTrust())
        },
        actions = actions,
        onVoice = onVoice,
    )
}

@Composable
internal fun SearchContent(text: TextFieldState, ui: SearchUi, actions: SearchActions, onVoice: (() -> Unit)?) {
    val memory = rememberTvFocusMemory()
    val places = rememberSaveable { HashMap<String, String>() }
    val focus = remember(memory) { SearchFocus(memory, places) }
    val noSources = ui.results is GlobalSearchUiState.NoSources
    val lines = remember(ui.results, ui.recent, ui.more, ui.order) {
        when (val results = ui.results) {
            is GlobalSearchUiState.Start -> recentLines(ui.recent)
            is GlobalSearchUiState.Results -> results.lines(ui.more, ui.order)
            else -> emptyList()
        }
    }
    val rows = remember(ui.results, lines) { ui.results.focusRows(lines) }
    val others = remember(noSources, onVoice != null) {
        if (noSources) listOf(EXTENSIONS) else keyboardKeys(hasVoice = onVoice != null)
    }
    var heldCover by remember { mutableStateOf<HeldCover?>(null) }
    var addingToList by remember { mutableStateOf<TitleCard?>(null) }
    var heldRecent by remember { mutableStateOf<HistoryItem?>(null) }

    Box(Modifier.fillMaxSize()) {
        if (noSources) {
            NoExtensionsMessage(
                title = "Nothing to search yet",
                wait = ui.extensionsWait,
                then = "to search it.",
                onClick = actions.getExtensions,
                modifier = Modifier.focusMemory(memory, EXTENSIONS),
            )
        } else {
            Row(Modifier.padding(start = TvSizes.ContentStart).typeInto(text, LocalIsTopPage.current)) {
                TypedFromPhone(text, onDone = actions.searchTyped) {
                    SearchKeyboard(
                        text = text,
                        memory = memory,
                        progress = ui.progress,
                        onVoice = onVoice,
                        modifier = Modifier
                            .side(cameFrom = FocusDirection.Left, onEnter = focus::enterKeyboard)
                            .padding(top = TvSizes.SafeY),
                    )
                }
                Spacer(Modifier.width(32.dp - CardGrowth))
                ResultsSide(ui.results, actions, focus) {
                    SearchResults(
                        results = ui.results,
                        lines = lines,
                        favorites = ui.favorites,
                        focus = focus,
                        actions = actions,
                        onHoldCover = { heldCover = it },
                        onHoldRecent = { heldRecent = it },
                    )
                }
            }
        }
        val heldItem = heldCover?.result?.item
        TitlePanel(
            item = heldItem,
            favorite = heldItem?.url in ui.favorites,
            open = actions.open,
            setFavorite = actions.setFavorite,
            onAddToList = { addingToList = heldItem?.toTitleCard() },
            onDismiss = { heldCover = null },
            handoff = heldCover?.handoff,
        )
        AddToListPanel(addingToList, onDismiss = { addingToList = null })
        RecentPanel(heldRecent, actions, onDismiss = { heldRecent = null })
    }

    RestoreFocus(
        memory = memory,
        keys = remember(others, rows) { others + rows.flatten() },
        first = focus.update(rows, others),
    )
}

/** Holds [results] for as long as focus is in them. */
@Composable
private fun ResultsSide(
    results: GlobalSearchUiState,
    actions: SearchActions,
    focus: SearchFocus,
    content: @Composable () -> Unit,
) {
    var hasFocus by remember { mutableStateOf(false) }
    // Again for new results, because a new search and a retry both let go
    LaunchedEffect(hasFocus, results) { if (hasFocus) actions.holdResults() }
    Box(
        Modifier
            .fillMaxHeight()
            .onFocusChanged { hasFocus = it.hasFocus }
            .side(cameFrom = FocusDirection.Right, onEnter = focus::enterResults)
    ) { content() }
}

/** The keyboard or the results. [onEnter] picks what to focus when focus comes from the other one. */
private fun Modifier.side(cameFrom: FocusDirection, onEnter: () -> Unit) = this
    .focusProperties { this.onEnter = { if (requestedFocusDirection == cameFrom) onEnter() } }
    .focusGroup()

/** What holding OK on a recent search offers. Open while [recent] isn't null. */
@Composable
private fun RecentPanel(recent: HistoryItem?, actions: SearchActions, onDismiss: () -> Unit) = TvPanel(
    visible = recent != null,
    title = recent?.searchText.orEmpty(),
    subtitle = null,
    items = if (recent == null) emptyList() else listOf(
        TvPanelItem("remove", "Remove", icon = Icons.Default.Close) { actions.removeRecent(recent) },
    ),
    onDismiss = onDismiss,
)
