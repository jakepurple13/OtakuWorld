package com.programmersbox.animeworldtv.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FilterListOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.goToMenuPage
import com.programmersbox.animeworldtv.titles.AddToListPanel
import com.programmersbox.animeworldtv.titles.TitleActions
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleOpener
import com.programmersbox.animeworldtv.titles.TitlePanel
import com.programmersbox.animeworldtv.titles.titles
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.LocalCardSize
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvChip
import com.programmersbox.animeworldtv.ui.TvCoverCard
import com.programmersbox.animeworldtv.ui.TvCoverGrid
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvMessage
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvTextPanel
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.domain.FavoriteGroup
import com.programmersbox.kmpuiviews.presentation.components.moodLabel
import com.programmersbox.kmpuiviews.presentation.favorite.FavoriteSection
import com.programmersbox.kmpuiviews.presentation.favorite.FavoriteSort
import com.programmersbox.kmpuiviews.presentation.favorite.FavoriteViewModel
import com.programmersbox.kmpuiviews.presentation.favorite.QuickFilter
import com.programmersbox.kmpuiviews.presentation.favorite.SectionHeader
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.CoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.rememberCoverHandoff
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

// Focus keys. A cover's is its title behind a prefix, so it can't be one of these.
private const val FILTER = "filter"
private const val SORT = "sort"
private const val SEARCH = "search"
private const val CLEAR_FILTERS = "clearFilters"
private const val BROWSE = "browse"

/** Favorites with one title share a cover. */
private fun coverKey(group: FavoriteGroup) = "cover:${group.title}"
private fun headerKey(label: String) = "header:$label"

private val FavoriteSort.label
    get() = when (this) {
        FavoriteSort.TITLE -> "Title"
        FavoriteSort.CHAPTERS -> "Episodes"
        FavoriteSort.ADDED -> "Date added"
    }

private val QuickFilter.label
    get() = when (this) {
        QuickFilter.RECENT -> "Recently added"
        QuickFilter.MULTI_SOURCE -> "2+ sources"
        QuickFilter.UPDATES_OFF -> "Updates off"
    }

/** Null for the ones that the grid leaves out. */
private val SectionHeader.label
    get() = when (this) {
        SectionHeader.Added.THIS_WEEK -> "This week"
        SectionHeader.Added.THIS_MONTH -> "This month"
        SectionHeader.Added.EARLIER -> "Earlier"
        SectionHeader.Chapters.OVER_500 -> "500+ episodes"
        SectionHeader.Chapters.FROM_100 -> "100–499 episodes"
        SectionHeader.Chapters.UNDER_100 -> "Under 100 episodes"
        is SectionHeader.Letter, is SectionHeader.Match -> null
    }

private enum class Body { Covers, NoMatch, NoFavorites, Loading }

private enum class OpenPanel { Filter, Sort, Query, Search }

/** A title from several sources, before it is known which one is meant. [forMenu] when OK was held. */
private class SourceChoice(val group: FavoriteGroup, val forMenu: Boolean)

private class HeldCover(val card: TitleCard, val handoff: CoverHandoff?)

/**
 * Every favorite, with sorting, filters and search.
 *
 * @param contentModifier for everything but the panels
 */
@Composable
internal fun FavoritesTab(
    memory: TvFocusMemory,
    opener: TitleOpener,
    actions: TitleActions,
    contentModifier: Modifier,
    viewModel: FavoriteViewModel = koinViewModel(),
) {
    val favoritesRepository = koinInject<FavoritesRepository>()
    val sourceRepository = koinInject<SourceRepository>()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val sources by sourceRepository.sources.collectAsState()
    // The view model can't tell none from not read yet
    val hasNone by remember(favoritesRepository) { favoritesRepository.getAllFavoritesFlow().map { it.isEmpty() } }.collectAsState(false)
    val sections = viewModel.sections
    val query = viewModel.searchText.text.toString()
    val scope = rememberCoroutineScope()
    var clearing by remember { mutableStateOf(false) }
    val body = when {
        sections.isNotEmpty() && !clearing -> Body.Covers
        viewModel.totalCount > 0 -> Body.NoMatch
        hasNone -> Body.NoFavorites
        else -> Body.Loading
    }
    val gridState = rememberLazyGridState()
    val order = listOf(viewModel.sort, viewModel.searchQuery, viewModel.quickFilters, viewModel.selectedSources, viewModel.selectedMoods)
    val shownOrder = remember { arrayOf(order) }
    if (shownOrder[0] != order) {
        shownOrder[0] = order
        // While composing, or the grid would first follow the cover that was at its top
        Snapshot.withoutReadObservation { gridState.requestScrollToItem(0) }
    }
    var panel by remember { mutableStateOf<OpenPanel?>(null) }
    var choosing by remember { mutableStateOf<SourceChoice?>(null) }
    var held by remember { mutableStateOf<HeldCover?>(null) }
    // The card itself, because it may leave the page while its panel is open
    var addingToList by remember { mutableStateOf<TitleCard?>(null) }

    fun displayName(source: String) = sources.service(source)?.displayName ?: source
    fun card(favorite: DbModel) = TitleCard(
        key = favorite.url,
        title = favorite.title,
        description = favorite.description,
        url = favorite.url,
        imageUrl = favorite.imageUrl,
        sourceName = favorite.source,
        source = sources.service(favorite.source),
        openedFrom = OpenedFrom.FAVORITES,
    )

    Box(Modifier.fillMaxSize()) {
        Column(contentModifier) {
            if (body == Body.Covers || body == Body.NoMatch) {
                Toolbar(viewModel, query, memory, onOpen = { panel = it })
            }
            when (body) {
                Body.Covers -> Covers(
                    sections = sections,
                    gridState = gridState,
                    memory = memory,
                    onClick = { group, handoff ->
                        if (group.items.size > 1) choosing = SourceChoice(group, forMenu = false) else {
                            handoff.handOff()
                            actions.open(card(group.items.single()))
                        }
                    },
                    onHold = { group, handoff ->
                        if (group.items.size > 1) choosing = SourceChoice(group, forMenu = true)
                        else held = HeldCover(card(group.items.single()), handoff)
                    },
                )

                Body.NoMatch -> TvMessage(
                    title = "Nothing matches",
                    text = if (viewModel.canDescribe) "Press OK on your search to find it by its description." else null,
                ) {
                    TvButton(
                        text = "Clear filters",
                        icon = Icons.Default.FilterListOff,
                        primary = true,
                        onClick = {
                            viewModel.resetFilters()
                            viewModel.searchText.clearText()
                            // The cleared search follows a moment later. Until then the message stays, or focus would go to a
                            // match of the old search, which can be far down in the full grid.
                            clearing = true
                            scope.launch {
                                snapshotFlow { viewModel.searchQuery }.first { it.isEmpty() }
                                clearing = false
                            }
                        },
                        modifier = Modifier.focusMemory(memory, CLEAR_FILTERS),
                    )
                }

                Body.NoFavorites -> TvMessage("No favorites yet", "Hold OK on any title to add it to your favorites.") {
                    TvButton(
                        text = "Browse titles",
                        icon = Icons.Default.Explore,
                        primary = true,
                        onClick = { navActions.goToMenuPage(TvDestination.Browse.key) },
                        modifier = Modifier.focusMemory(memory, BROWSE),
                    )
                }

                Body.Loading -> Unit
            }
        }

        val closePanel = { panel = null }
        FilterPanel(panel == OpenPanel.Filter, viewModel, ::displayName, onDismiss = closePanel)
        TvPanel(
            visible = panel == OpenPanel.Sort,
            title = "Sort by",
            subtitle = null,
            items = FavoriteSort.entries.map { sort ->
                TvPanelItem(sort.name, sort.label, selected = sort == viewModel.sort) { viewModel.sort = sort }
            },
            onDismiss = closePanel,
        )
        QueryPanel(
            visible = panel == OpenPanel.Query,
            query = query,
            viewModel = viewModel,
            onChange = { panel = OpenPanel.Search },
            onDismiss = closePanel,
        )
        TvTextPanel(
            visible = panel == OpenPanel.Search,
            title = "Search favorites",
            subtitle = null,
            initial = query,
            button = "Search",
            singleLine = true,
            keyboard = KeyboardType.Text,
            onDone = {
                viewModel.searchText.setTextAndPlaceCursorAtEnd(it)
                null
            },
            onDismiss = closePanel,
            placeholder = "Title, description or note",
            icon = Icons.Default.Search,
        )

        val choice = choosing
        TvPanel(
            visible = choice != null,
            title = "Choose a source",
            subtitle = choice?.group?.title,
            items = choice?.group?.items.orEmpty().map { favorite ->
                TvPanelItem(favorite.url, displayName(favorite.source), icon = Icons.Default.Extension) {
                    val card = card(favorite)
                    if (choice?.forMenu == true) held = HeldCover(card, handoff = null) else actions.open(card)
                }
            },
            onDismiss = { choosing = null },
        )
        val heldCard = held?.card
        val favorites by opener.favorites.collectAsState()
        TitlePanel(
            card = heldCard,
            favorite = heldCard?.url in favorites,
            actions = actions,
            onAddToList = { addingToList = heldCard },
            extra = emptyList(),
            onDismiss = { held = null },
            handoff = held?.handoff,
        )
        AddToListPanel(addingToList, onDismiss = { addingToList = null })
    }

    val keys = remember(sections, body) {
        buildList {
            addAll(LibraryTabKeys)
            if (body == Body.Covers || body == Body.NoMatch) {
                add(FILTER)
                add(SORT)
                add(SEARCH)
            }
            when (body) {
                Body.Covers -> sections.forEach { section -> section.groups.mapTo(this, ::coverKey) }
                Body.NoMatch -> add(CLEAR_FILTERS)
                Body.NoFavorites -> add(BROWSE)
                Body.Loading -> Unit
            }
        }
    }
    val fallback = remember { FocusFallback(whileEmpty = LibraryTab.Favorites.focusKey) }
    RestoreFocus(
        memory = memory,
        keys = keys,
        first = fallback.update(
            newKeys = keys,
            // Unobserved, or every focus move would run this tab again
            last = Snapshot.withoutReadObservation { memory.lastKey },
            start = when (body) {
                Body.NoMatch -> CLEAR_FILTERS
                Body.NoFavorites -> BROWSE
                Body.Covers, Body.Loading -> LibraryTab.Favorites.focusKey
            },
        ),
    )

    // A filter or a search that leaves nothing. Focus is on its chip then, which is still there.
    val stuck = body == Body.NoMatch && panel == null
    LaunchedEffect(stuck) {
        if (!stuck) return@LaunchedEffect
        // The button is laid out by the next frame
        withFrameNanos { }
        memory.moveTo(CLEAR_FILTERS)
    }
}

private fun List<KmpSourceInformation>.service(name: String) = find { it.apiService.serviceName == name }?.apiService

/** What narrows or orders the covers, and how many there are. */
@Composable
private fun Toolbar(viewModel: FavoriteViewModel, query: String, memory: TvFocusMemory, onOpen: (OpenPanel) -> Unit) {
    // A mood that no favorite has anymore filters nothing
    val moods = viewModel.moodCounts.count { (mood) -> viewModel.selectedMoods.any { it.equals(mood, ignoreCase = true) } }
    val filters = viewModel.quickFilters.size + viewModel.selectedSources.size + moods
    val shown = viewModel.resultCount
    val total = viewModel.totalCount
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TvChip(
            text = if (filters == 0) "Filter" else "Filter: $filters",
            selected = filters > 0,
            onClick = { onOpen(OpenPanel.Filter) },
            modifier = Modifier.focusMemory(memory, FILTER),
        )
        TvChip(
            text = "Sort: ${viewModel.sort.label}",
            selected = false,
            onClick = { onOpen(OpenPanel.Sort) },
            modifier = Modifier.focusMemory(memory, SORT),
        )
        TvChip(
            text = query.ifEmpty { "Search favorites" },
            selected = query.isNotEmpty(),
            onClick = { onOpen(if (query.isEmpty()) OpenPanel.Search else OpenPanel.Query) },
            modifier = Modifier.widthIn(max = 260.dp).focusMemory(memory, SEARCH),
        )
        Text(
            if (shown == total) titles(total) else "$shown of ${titles(total)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** What was searched for. A longer one can be a description, which a model turns into words to search for. */
@Composable
private fun QueryPanel(visible: Boolean, query: String, viewModel: FavoriteViewModel, onChange: () -> Unit, onDismiss: () -> Unit) {
    val describing = viewModel.describing
    val keywords = viewModel.keywords
    val notifier = koinInject<InAppNotifier>()
    val dismiss by rememberUpdatedState(onDismiss)
    DisposableEffect(visible, viewModel) {
        onDispose { if (visible) viewModel.stopDescribing() }
    }
    LaunchedEffect(visible, viewModel) {
        if (visible) snapshotFlow { viewModel.describing }.drop(1).filter { !it }.collect {
            if (viewModel.keywords != null) dismiss() else notifier.info("Nothing came up for that description", key = "describe")
        }
    }
    TvPanel(
        visible = visible,
        title = "Search favorites",
        subtitle = "“$query”" + if (keywords == null) "" else "\n✦ Finds: ${keywords.joinToString()}",
        items = listOfNotNull(
            TvPanelItem("change", "Change", icon = Icons.Default.Edit, onClick = onChange),
            TvPanelItem("clear", "Clear", icon = Icons.Default.Close) { viewModel.searchText.clearText() },
            if (!describing && !viewModel.canDescribe) null else TvPanelItem(
                key = "describe",
                title = if (describing) "Thinking…" else "Find by description",
                icon = Icons.Default.AutoAwesome,
                closes = false,
                onClick = viewModel::describe,
            ),
        ),
        onDismiss = onDismiss,
    )
}

/** Stays open, because filters add up. */
@Composable
private fun FilterPanel(visible: Boolean, viewModel: FavoriteViewModel, displayName: (String) -> String, onDismiss: () -> Unit) {
    val selectedSources = viewModel.selectedSources
    // One that is on stays, or it couldn't be switched off
    val sources = (viewModel.sourceCounts + selectedSources.map { it to 0 })
        .distinctBy { it.first }
        .filter { (source, count) -> count > 0 || source in selectedSources }

    fun row(key: String, title: String, count: Int, header: String?, checked: Boolean, toggle: () -> Unit) = TvPanelItem(
        key = key, title = title, detail = titles(count), header = header, checked = checked, closes = false, onClick = toggle,
    )

    val rows = QuickFilter.entries.mapIndexed { index, filter ->
        row(
            key = "quick:$filter",
            title = filter.label,
            count = viewModel.quickCounts[filter] ?: 0,
            header = "Show only".takeIf { index == 0 },
            checked = filter in viewModel.quickFilters,
        ) { viewModel.toggleQuickFilter(filter) }
    } + sources.mapIndexed { index, (source, count) ->
        row(
            key = "source:$source",
            title = displayName(source),
            count = count,
            header = "Sources".takeIf { index == 0 },
            checked = source in selectedSources,
        ) { viewModel.toggleSource(source) }
    } + viewModel.moodCounts.mapIndexed { index, (mood, count) ->
        row(
            key = "mood:${mood.lowercase()}",
            title = moodLabel(mood),
            count = count,
            header = "Moods".takeIf { index == 0 },
            checked = viewModel.selectedMoods.any { it.equals(mood, ignoreCase = true) },
        ) { viewModel.toggleMood(mood) }
    }
    TvPanel(
        visible = visible,
        title = "Filter",
        subtitle = "${viewModel.resultCount} of ${titles(viewModel.totalCount)}",
        // Last, because focus would follow a new first row
        items = if (rows.none { it.checked == true }) rows else {
            rows + TvPanelItem("clear", "Clear filters", icon = Icons.Default.FilterListOff, closes = false) { viewModel.resetFilters() }
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun Covers(
    sections: List<FavoriteSection>,
    gridState: LazyGridState,
    memory: TvFocusMemory,
    onClick: (FavoriteGroup, CoverHandoff) -> Unit,
    onHold: (FavoriteGroup, CoverHandoff) -> Unit,
) {
    // Without headers it is all one block
    val blocks = remember(sections) {
        if (sections.any { it.header.label != null }) sections.map { it.header.label to it.groups }
        else listOf(null to sections.flatMap { it.groups })
    }
    val columns = LocalCardSize.current.columns
    TvCoverGrid(
        state = gridState,
        memory = memory,
        rows = remember(blocks, columns) { blocks.flatMap { (_, groups) -> groups.map(::coverKey).chunked(columns) } },
        keys = remember(blocks) { blocks.flatMap { (header, groups) -> listOfNotNull(header?.let(::headerKey)) + groups.map(::coverKey) } },
    ) {
        blocks.forEach { (header, groups) ->
            if (header != null) {
                item(key = headerKey(header), span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        header,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            items(groups, key = ::coverKey) { group -> Cover(group, memory, onClick, onHold) }
        }
    }
}

@Composable
private fun LazyGridItemScope.Cover(
    group: FavoriteGroup,
    memory: TvFocusMemory,
    onClick: (FavoriteGroup, CoverHandoff) -> Unit,
    onHold: (FavoriteGroup, CoverHandoff) -> Unit,
) {
    val favorite = group.items.first()
    val sharedKey = remember(favorite.url, favorite.source) { SharedItemKey(favorite.url, favorite.source) }
    val handoff = rememberCoverHandoff(sharedKey)
    TvCoverCard(
        title = group.title,
        imageUrl = favorite.imageUrl,
        headers = emptyMap(),
        sharedKey = sharedKey,
        onImage = handoff.onImageSet,
        onClick = { onClick(group, handoff) },
        onHold = { onHold(group, handoff) },
        modifier = Modifier.animateItem().focusMemory(memory, coverKey(group)),
    )
}
