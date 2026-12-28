package com.programmersbox.animeworldtv.library

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.details.RowGrowth
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.goToMenuPage
import com.programmersbox.animeworldtv.titles.AddToListPanel
import com.programmersbox.animeworldtv.titles.TitleActions
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleOpener
import com.programmersbox.animeworldtv.titles.TitlePanel
import com.programmersbox.animeworldtv.titles.detail
import com.programmersbox.animeworldtv.titles.titles
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvChip
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvMessage
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.history.HistoryGroup
import com.programmersbox.kmpuiviews.presentation.history.HistoryViewModel
import com.programmersbox.kmpuiviews.presentation.history.groupByDay
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.IncognitoNames
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.TimeZone
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

// Focus keys. A row's begins with a prefix, so it can't be one of these.
private const val SOURCE = "source"
private const val CLEAR = "clear"
private const val BROWSE = "browse"

private fun rowKey(item: RecentModel) = "history:${item.url}"
private fun headerKey(group: HistoryGroup) = "header:${group.key}"

private val HistoryGroup.label
    get() = when (this) {
        HistoryGroup.Today -> "Today"
        HistoryGroup.Yesterday -> "Yesterday"
        HistoryGroup.ThisWeek -> "This week"
        is HistoryGroup.MonthOf -> "${month.name.lowercase().replaceFirstChar { it.uppercase() }} $year"
    }

/** What the heading of a row leaves open: the time, the weekday or the date. */
private val HistoryGroup.timeFlags
    get() = when (this) {
        HistoryGroup.Today, HistoryGroup.Yesterday -> DateUtils.FORMAT_SHOW_TIME
        HistoryGroup.ThisWeek -> DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_TIME
        is HistoryGroup.MonthOf -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR
    }

/** The shows in Continue watching that aren't incognito. Kept here so that they are there at once when the page comes back. */
class ContinuingViewModel(historyDao: HistoryDao, favoritesRepository: FavoritesRepository) : ViewModel() {
    /** Null until it is known. */
    val incognito: StateFlow<IncognitoNames?> = favoritesRepository.incognitoNames()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** By the show's URL. Null until the database has answered. */
    val shows: StateFlow<Map<String, ContinueWatching>?> = ShownHistory(historyDao, favoritesRepository).getContinueWatching()
        .map { rows -> rows.associateBy { it.itemUrl } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

private enum class HistoryBody { Rows, Empty, Loading }

private enum class HistoryPanel { Source, Clear }

private class HeldRow(val item: RecentModel, val card: TitleCard)

/**
 * What was watched, by day.
 *
 * @param contentModifier for everything but the panels
 */
@Composable
internal fun HistoryTab(
    memory: TvFocusMemory,
    opener: TitleOpener,
    actions: TitleActions,
    contentModifier: Modifier,
    viewModel: HistoryViewModel = koinViewModel(),
    continuingViewModel: ContinuingViewModel = koinViewModel(),
) {
    val sources by koinInject<SourceRepository>().sources.collectAsState()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val continuing by continuingViewModel.shows.collectAsState()
    val incognito by continuingViewModel.incognito.collectAsState()
    // The view model hides these rows at once, and deletes them even when it ends together with the page
    val removals = rememberRemovals<RecentModel, _>(
        remove = { viewModel.removeWithUndo(listOf(it)) },
        undo = viewModel::undoRemoval,
        commit = viewModel::commitRemoval,
    )
    val sourceFilter = viewModel.sourceFilter
    val rows = viewModel.filteredItems.filterNot(removals::isGone) +
        removals.waiting.filter {
            (sourceFilter == null || it.source == sourceFilter) && incognito?.hides(it.url, it.source) != true
        }
    val groups = remember(rows) { groupByDay(rows, Clock.System.now(), TimeZone.currentSystemDefault()) }
    val body = when {
        // Until both are known, OK on a row could do the wrong thing
        viewModel.isLoading || continuing == null -> HistoryBody.Loading
        rows.isEmpty() -> HistoryBody.Empty
        else -> HistoryBody.Rows
    }
    val hasSourceChip = body == HistoryBody.Rows && (viewModel.sources.size > 1 || sourceFilter != null)

    val listState = rememberLazyListState()
    var panel by remember { mutableStateOf<HistoryPanel?>(null) }
    var held by remember { mutableStateOf<HeldRow?>(null) }
    // The card itself, because it may leave the page while its panel is open
    var addingToList by remember { mutableStateOf<TitleCard?>(null) }

    fun service(name: String) = sources.find { it.apiService.serviceName == name }?.apiService
    fun displayName(source: String) = service(source)?.displayName ?: source
    fun card(item: RecentModel) = TitleCard(
        key = rowKey(item),
        title = item.title,
        description = item.description,
        url = item.url,
        imageUrl = item.imageUrl,
        sourceName = item.source,
        source = service(item.source),
        resume = continuing?.get(item.url),
        openedFrom = OpenedFrom.HISTORY,
    )

    Box(Modifier.fillMaxSize()) {
        Column(contentModifier) {
            when (body) {
                HistoryBody.Rows -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (hasSourceChip) {
                            TvChip(
                                text = "Source: ${sourceFilter?.let(::displayName) ?: "All"}",
                                selected = sourceFilter != null,
                                onClick = { panel = HistoryPanel.Source },
                                modifier = Modifier.widthIn(max = 260.dp).focusMemory(memory, SOURCE),
                            )
                        }
                        TvChip(
                            text = "Clear history",
                            selected = false,
                            onClick = { panel = HistoryPanel.Clear },
                            modifier = Modifier.focusMemory(memory, CLEAR),
                        )
                        val count = rows.count { !removals.isWaiting(it) }
                        // None while the last one can still come back
                        if (count > 0) {
                            Text(
                                titles(count),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Rows(
                        groups = groups,
                        listState = listState,
                        memory = memory,
                        removals = removals,
                        card = ::card,
                        onClick = { if (it.resume != null) actions.resume(it) else actions.open(it) },
                        onHold = { item, card -> held = HeldRow(item, card) },
                    )
                }

                HistoryBody.Empty -> TvMessage("Nothing watched yet", "Shows you play appear here.") {
                    TvButton(
                        text = "Browse titles",
                        icon = Icons.Default.Explore,
                        primary = true,
                        onClick = { navActions.goToMenuPage(TvDestination.Browse.key) },
                        modifier = Modifier.focusMemory(memory, BROWSE),
                    )
                }

                HistoryBody.Loading -> Unit
            }
        }

        val closePanel = { panel = null }
        TvPanel(
            visible = panel == HistoryPanel.Source,
            title = "Source",
            subtitle = null,
            items = (listOf(null) + viewModel.sources).map { source ->
                TvPanelItem(
                    key = "source:${source.orEmpty()}",
                    title = source?.let(::displayName) ?: "All sources",
                    icon = Icons.Default.Extension,
                    selected = source == sourceFilter,
                ) {
                    viewModel.updateSourceFilter(source)
                    listState.requestScrollToItem(0)
                }
            },
            onDismiss = closePanel,
        )
        TvPanel(
            visible = panel == HistoryPanel.Clear,
            title = "Clear history?",
            subtitle = "This empties Continue watching too. Favorites and lists stay as they are.",
            items = listOf(
                TvPanelItem("cancel", "Cancel", icon = Icons.Default.Close) {},
                TvPanelItem("clear", "Clear", icon = Icons.Default.Delete) {
                    viewModel.clearAll()
                    removals.forgetAll()
                },
            ),
            onDismiss = closePanel,
        )
        val heldRow = held
        val favorites by opener.favorites.collectAsState()
        TitlePanel(
            card = heldRow?.card,
            favorite = heldRow?.card?.url in favorites,
            actions = actions,
            onAddToList = { addingToList = heldRow?.card },
            extra = if (heldRow == null) emptyList() else listOf(
                TvPanelItem("remove", "Remove from history", icon = Icons.Default.Close) { removals.remove(heldRow.item) }
            ),
            onDismiss = { held = null },
        )
        AddToListPanel(addingToList, onDismiss = { addingToList = null })
    }

    val keys = remember(groups, body, hasSourceChip) {
        buildList {
            addAll(LibraryTabKeys)
            when (body) {
                HistoryBody.Rows -> {
                    if (hasSourceChip) add(SOURCE)
                    add(CLEAR)
                    groups.forEach { (_, items) -> items.mapTo(this, ::rowKey) }
                }

                HistoryBody.Empty -> add(BROWSE)
                HistoryBody.Loading -> Unit
            }
        }
    }
    val fallback = remember { FocusFallback(whileEmpty = LibraryTab.History.focusKey) }
    RestoreFocus(
        memory = memory,
        keys = keys,
        first = fallback.update(
            newKeys = keys,
            // Unobserved, or every focus move would run this tab again
            last = Snapshot.withoutReadObservation { memory.lastKey },
            start = if (body == HistoryBody.Empty) BROWSE else LibraryTab.History.focusKey,
        ),
    )
}

@Composable
private fun Rows(
    groups: List<Pair<HistoryGroup, List<RecentModel>>>,
    listState: LazyListState,
    memory: TvFocusMemory,
    removals: Removals<RecentModel, *>,
    card: (RecentModel) -> TitleCard,
    onClick: (TitleCard) -> Unit,
    onHold: (RecentModel, TitleCard) -> Unit,
) {
    val context = LocalContext.current
    KeepFocusInView(
        state = listState,
        memory = memory,
        keys = remember(groups) { groups.flatMap { (group, items) -> listOf(headerKey(group)) + items.map(::rowKey) } },
    )
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = RowGrowth, end = RowGrowth, top = 8.dp, bottom = TvSizes.SafeY),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .padding(end = TvSizes.SafeX - RowGrowth * 2)
            .offset(x = -RowGrowth)
            .fillMaxSize(),
    ) {
        groups.forEach { (group, items) ->
            item(key = headerKey(group)) {
                Text(
                    group.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.animateItem().padding(vertical = 4.dp),
                )
            }
            items(items, key = ::rowKey) { item ->
                val title = card(item)
                RemovableRow(
                    title = title.title,
                    detail = title.detail,
                    imageUrl = title.imageUrl,
                    removed = removals.isWaiting(item),
                    onClick = { onClick(title) },
                    onHold = { onHold(item, title) },
                    onUndo = { removals.undo(item) },
                    modifier = Modifier.animateItem().focusMemory(memory, rowKey(item)),
                ) {
                    Text(
                        remember(item.timestamp, group) { DateUtils.formatDateTime(context, item.timestamp, group.timeFlags) },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (title.resume != null) Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
