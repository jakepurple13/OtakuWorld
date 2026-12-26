package com.programmersbox.animeworldtv.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.ui.CoverShape
import com.programmersbox.animeworldtv.ui.NoCover
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvChip
import com.programmersbox.animeworldtv.ui.TvCoverCard
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvMessage
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.keepColumn
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SecondList
import com.programmersbox.kmpuiviews.domain.SearchLanguages
import com.programmersbox.kmpuiviews.presentation.recent.BrowseList
import com.programmersbox.kmpuiviews.presentation.recent.RecentViewModel
import com.programmersbox.kmpuiviews.presentation.settings.languageorder.languageDisplayName
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.CoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.rememberCoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.sharedItemKey
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private const val COLUMNS = 7
private val ColumnGap = 21.dp
private val RowGap = 20.dp
private val GridWidth = TvSizes.CoverWidth * COLUMNS + ColumnGap * (COLUMNS - 1)

// Focus keys. A cover's is its URL behind a prefix, so it can't be one of these.
private const val SOURCE = "source"
private const val RECENT = "recent"
private const val SECOND = "second"
private const val SEARCH = "search"
private const val RETRY = "retry"
private const val EXTENSIONS = "extensions"

private fun coverKey(item: KmpItemModel) = "cover:${item.url}"

/**
 * What Browse shows.
 *
 * @param items the loaded part of [list]
 * @param favorites the URLs of all favorites
 * @param loading the first page or another one is on its way
 * @param failed the last page didn't load
 */
data class BrowseUi(
    val source: KmpApiService? = null,
    val sources: List<KmpSourceInformation> = emptyList(),
    val sourcesLoaded: Boolean = false,
    val list: BrowseList = BrowseList.Recent,
    val items: List<KmpItemModel> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val loading: Boolean = false,
    val failed: Boolean = false,
    val canLoadMore: Boolean = true,
    val gridState: LazyGridState = LazyGridState(),
)

class BrowseActions(
    val open: (KmpItemModel) -> Unit,
    val setFavorite: (KmpItemModel, favorite: Boolean) -> Unit,
    val chooseSource: (KmpApiService) -> Unit,
    val chooseList: (BrowseList) -> Unit,
    val loadMore: () -> Unit,
    val search: () -> Unit,
    val reset: () -> Unit,
    val getExtensions: () -> Unit,
)

/** One source's covers: its recent list or its second one. */
@Composable
fun BrowseScreen(viewModel: RecentViewModel = koinViewModel()) {
    val dataStoreHandling = koinInject<DataStoreHandling>()
    val navActions = LocalNavActions.current
    val backStack = LocalNav3Actions.current?.backStack.orEmpty()
    val scope = rememberCoroutineScope()
    val favorites by remember(viewModel) { derivedStateOf { viewModel.favoriteList.mapTo(mutableSetOf()) { it.url } } }
    val actions = remember(viewModel, navActions, backStack, dataStoreHandling) {
        BrowseActions(
            open = {
                val from = if (viewModel.visibleList == BrowseList.Recent) OpenedFrom.RECENT else OpenedFrom.ALL
                navActions.details(it, from)
            },
            setFavorite = { item, favorite ->
                viewModel.favoriteAction(
                    if (favorite) RecentViewModel.FavoriteAction.Add(item) else RecentViewModel.FavoriteAction.Remove(item)
                )
            },
            chooseSource = { scope.launch { dataStoreHandling.currentService.set(it.serviceName) } },
            chooseList = viewModel::selectList,
            loadMore = { viewModel.feed.loadMore() },
            search = {
                val search = TvDestination.Search.key
                // A page may be on the stack only once
                if (search in backStack) navActions.popBackStack(search, inclusive = false) else navActions.globalSearch()
            },
            reset = { viewModel.feed.reset() },
            getExtensions = navActions::extensionList,
        )
    }
    val source = viewModel.currentSource
    val list = viewModel.visibleList
    val feed = viewModel.feed
    BrowseContent(
        ui = BrowseUi(
            source = source,
            sources = viewModel.sources.toList(),
            sourcesLoaded = viewModel.sourcesLoaded,
            list = list,
            items = feed.items,
            favorites = favorites,
            loading = feed.isRefreshing || !feed.hasStarted,
            failed = feed.lastLoadFailed,
            canLoadMore = (if (list == BrowseList.Recent) source?.canScroll else source?.canScrollAll) == true,
            gridState = feed.gridState,
        ),
        actions = actions,
    )
}

private class HeldCover(val item: KmpItemModel, val handoff: CoverHandoff)

private enum class Body { Covers, NoSources, Loading, Failed, Empty }

@Composable
internal fun BrowseContent(ui: BrowseUi, actions: BrowseActions) {
    // A source can return an item twice, and keys must be unique
    val covers = remember(ui.items) { ui.items.distinctBy { it.url } }
    val body = when {
        covers.isNotEmpty() -> Body.Covers
        ui.sourcesLoaded && ui.sources.isEmpty() -> Body.NoSources
        ui.source == null || ui.loading -> Body.Loading
        ui.failed -> Body.Failed
        else -> Body.Empty
    }
    val secondList = when (ui.source?.secondList) {
        SecondList.Popular -> "Popular"
        SecondList.All -> "All"
        SecondList.SameAsRecent, null -> null
    }
    val memory = rememberTvFocusMemory()
    var sourcesOpen by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf<HeldCover?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY)) {
            if (body != Body.NoSources) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvButton(
                        text = ui.source?.displayName ?: "Sources",
                        icon = Icons.Default.Extension,
                        onClick = { sourcesOpen = true },
                        modifier = Modifier.widthIn(max = 320.dp).focusMemory(memory, SOURCE),
                    )
                    if (secondList != null) {
                        TvChip(
                            text = "Recent",
                            selected = ui.list == BrowseList.Recent,
                            onClick = { actions.chooseList(BrowseList.Recent) },
                            modifier = Modifier.focusMemory(memory, RECENT),
                        )
                        TvChip(
                            text = secondList,
                            selected = ui.list == BrowseList.Second,
                            onClick = { actions.chooseList(BrowseList.Second) },
                            modifier = Modifier.focusMemory(memory, SECOND),
                        )
                    }
                    TvChip(
                        text = "Search",
                        selected = false,
                        onClick = actions.search,
                        modifier = Modifier.focusMemory(memory, SEARCH),
                    )
                }
            }
            when (body) {
                // Each list has its own scroll position and its own idea of where its end is
                Body.Covers -> key(ui.gridState) { CoverGrid(ui, covers, memory, actions, onHold = { held = it }) }

                Body.Loading -> LoadingCovers()

                Body.NoSources -> TvMessage(
                    title = "Nothing to watch yet",
                    text = "Extensions connect the app to sites. Add one and its titles fill this page.",
                ) {
                    TvButton(
                        text = "Get extensions",
                        icon = Icons.Default.Extension,
                        primary = true,
                        onClick = actions.getExtensions,
                        modifier = Modifier.focusMemory(memory, EXTENSIONS),
                    )
                }

                Body.Failed, Body.Empty -> TvMessage(
                    title = ui.source?.displayName.orEmpty().let {
                        if (body == Body.Failed) "Couldn't load $it" else "$it has nothing here"
                    },
                    text = if (body == Body.Failed) "The site may be down, or the TV may be offline." else null,
                ) {
                    TvButton(
                        text = "Try again",
                        icon = Icons.Default.Refresh,
                        primary = true,
                        onClick = actions.reset,
                        modifier = Modifier.focusMemory(memory, RETRY),
                    )
                }
            }
        }

        SourcePanel(sourcesOpen, ui, actions, onDismiss = { sourcesOpen = false })
        CoverPanel(held, ui, actions, onDismiss = { held = null })
    }

    RestoreFocus(
        memory = memory,
        keys = remember(covers, body, secondList) {
            buildList {
                if (body != Body.NoSources) add(SOURCE)
                if (secondList != null) {
                    add(RECENT)
                    add(SECOND)
                }
                if (body != Body.NoSources) add(SEARCH)
                when (body) {
                    Body.Covers -> covers.mapTo(this, ::coverKey)
                    Body.NoSources -> add(EXTENSIONS)
                    Body.Failed, Body.Empty -> add(RETRY)
                    Body.Loading -> Unit
                }
            }
        },
        first = when (body) {
            Body.Covers -> coverKey(covers.first())
            Body.NoSources -> EXTENSIONS
            Body.Failed, Body.Empty -> RETRY
            Body.Loading -> SOURCE
        },
    )
}

@Composable
private fun CoverGrid(
    ui: BrowseUi,
    covers: List<KmpItemModel>,
    memory: TvFocusMemory,
    actions: BrowseActions,
    onHold: (HeldCover) -> Unit,
) {
    // The last cover there was when more were asked for
    var askedAfter by remember { mutableStateOf<String?>(null) }
    // Whether focus was away from the last rows since then
    var leftTheEnd by remember { mutableStateOf(false) }

    fun onFocused(index: Int) {
        val nearEnd = index / COLUMNS >= covers.lastIndex / COLUMNS - 1
        if (!nearEnd) leftTheEnd = true
        if (!nearEnd || !ui.canLoadMore || ui.loading) return
        // Once per page, or every move at the end of the list would ask again. Going away and coming back retries a page
        // that failed. Not sooner, because every failure is reported and shows a banner.
        val last = covers.last().url
        if (askedAfter == last && !(ui.failed && leftTheEnd)) return
        askedAfter = last
        leftTheEnd = false
        actions.loadMore()
    }

    val keys = remember(covers) { covers.map(::coverKey) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(COLUMNS),
        state = ui.gridState,
        // The top leaves room for a focused cover to grow
        contentPadding = PaddingValues(top = 12.dp, bottom = TvSizes.SafeY),
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalArrangement = Arrangement.spacedBy(RowGap),
        modifier = Modifier
            .width(GridWidth)
            .fillMaxHeight()
            .keepColumn(ui.gridState, memory, keys, COLUMNS)
            // In a short list every row is one of the last, so leaving the grid counts too
            .onFocusChanged { if (!it.hasFocus) leftTheEnd = true },
    ) {
        itemsIndexed(covers, key = { _, item -> coverKey(item) }) { index, item ->
            val handoff = rememberCoverHandoff(item.sharedItemKey())
            TvCoverCard(
                title = item.title,
                imageUrl = item.imageUrl,
                headers = item.extras,
                badge = if (item.url in ui.favorites) Icons.Default.Favorite else null,
                sharedKey = item.sharedItemKey(),
                onImage = handoff.onImageSet,
                onClick = {
                    handoff.handOff()
                    actions.open(item)
                },
                onHold = { onHold(HeldCover(item, handoff)) },
                modifier = Modifier
                    .animateItem()
                    .focusMemory(memory, coverKey(item))
                    .onFocusChanged { if (it.hasFocus) onFocused(index) },
            )
        }
    }
}

/** Where the covers will be. It stands still, because a slow TV is busy loading. */
@Composable
private fun LoadingCovers() {
    Column(
        verticalArrangement = Arrangement.spacedBy(RowGap),
        modifier = Modifier
            .fillMaxHeight()
            .clipToBounds()
            // The last row runs off the screen
            .wrapContentHeight(Alignment.Top, unbounded = true)
            .padding(top = 12.dp)
            .semantics { contentDescription = "Loading" },
    ) {
        repeat(3) {
            Row(horizontalArrangement = Arrangement.spacedBy(ColumnGap)) {
                repeat(COLUMNS) {
                    // As tall as a cover with its title
                    Box(Modifier.size(TvSizes.CoverWidth, TvSizes.CoverHeight + 23.dp)) {
                        Box(Modifier.size(TvSizes.CoverWidth, TvSizes.CoverHeight).background(NoCover, CoverShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun SourcePanel(visible: Boolean, ui: BrowseUi, actions: BrowseActions, onDismiss: () -> Unit) {
    // A pick is stored by name, so two sources with one name are one choice
    val sources = ui.sources.map { it.apiService }.distinctBy { it.serviceName }
    TvPanel(
        visible = visible,
        title = "Sources",
        subtitle = null,
        items = sources.map { source ->
            TvPanelItem(
                key = "source:${source.serviceName}",
                title = source.displayName,
                detail = source.language?.let { if (it == SearchLanguages.ALL) "All languages" else languageDisplayName(it) },
                icon = Icons.Default.Extension,
                selected = source.serviceName == ui.source?.serviceName,
                onClick = { actions.chooseSource(source) },
            )
        } + TvPanelItem(
            key = EXTENSIONS,
            title = "Get more extensions",
            icon = Icons.Default.Add,
            onClick = actions.getExtensions,
        ),
        onDismiss = onDismiss,
    )
}

/** What holding OK on a cover offers. Open while [cover] isn't null. */
@Composable
private fun CoverPanel(cover: HeldCover?, ui: BrowseUi, actions: BrowseActions, onDismiss: () -> Unit) {
    val item = cover?.item
    val isFavorite = item?.url in ui.favorites
    TvPanel(
        visible = item != null,
        title = item?.title.orEmpty(),
        subtitle = ui.source?.displayName,
        items = if (item == null) emptyList() else listOf(
            TvPanelItem("details", "Details", icon = Icons.Default.Info) {
                cover.handoff.handOff()
                actions.open(item)
            },
            TvPanelItem(
                key = "favorite",
                title = if (isFavorite) "Remove from favorites" else "Add to favorites",
                icon = if (isFavorite) Icons.Default.FavoriteBorder else Icons.Default.Favorite,
            ) { actions.setFavorite(item, !isFavorite) },
        ),
        onDismiss = onDismiss,
    )
}
