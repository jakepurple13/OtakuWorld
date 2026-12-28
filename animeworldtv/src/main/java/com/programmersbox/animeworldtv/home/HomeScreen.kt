package com.programmersbox.animeworldtv.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.extensions.NoExtensionsMessage
import com.programmersbox.animeworldtv.extensions.waitForTrust
import com.programmersbox.animeworldtv.shell.goToAppUpdate
import com.programmersbox.animeworldtv.shell.goToList
import com.programmersbox.animeworldtv.titles.AddToListPanel
import com.programmersbox.animeworldtv.titles.ResumeState
import com.programmersbox.animeworldtv.titles.TitleActions
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleHost
import com.programmersbox.animeworldtv.titles.TitlePanel
import com.programmersbox.animeworldtv.titles.detail
import com.programmersbox.animeworldtv.titles.progress
import com.programmersbox.animeworldtv.titles.rememberTitleActions
import com.programmersbox.animeworldtv.ui.CoverShape
import com.programmersbox.animeworldtv.ui.LocalCardSize
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.NoCover
import com.programmersbox.animeworldtv.ui.OnCardSizeChange
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvCoverCard
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvMoreCard
import com.programmersbox.animeworldtv.ui.TvPageMessage
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvWideCard
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.recent.RecentViewModel
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.CoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.rememberCoverHandoff
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** The page the app starts on. */
@Serializable
data object TvHome : NavKey

private val HeadingHeight = 34.dp
private val CardGap = 21.dp
private val RowGap = 18.dp

/** Room beside the first card for it to grow. The rows end there, so that no card slides under the side menu. */
private val CardGrowth = 12.dp

/** Lets the last row come up to the Spotlight like every other one. */
private val RoomBelow = 480.dp

/** What is saved is there before that, or it takes long. */
private const val SAVED_MILLIS = 250L

// Focus keys of the buttons. Those of the cards begin with the key of their row.
private const val RETRY = "retry"
private const val EXTENSIONS = "extensions"

/**
 * What Home shows.
 *
 * @param rows null until it is known what is saved
 * @param favorites the URLs of all favorites
 * @param source the one the recent titles are from
 * @param sourcesLoaded whether [hasSources] is final
 * @param extensionsWait whether some are installed that don't run until the user trusts them
 * @param loading the recent titles are on their way
 * @param failed the recent titles didn't load
 * @param resuming how far going on with an episode is
 */
data class HomeUi(
    val rows: List<HomeRow>? = null,
    val favorites: Set<String> = emptySet(),
    val source: KmpApiService? = null,
    val sourcesLoaded: Boolean = false,
    val hasSources: Boolean = false,
    val extensionsWait: Boolean = false,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val resuming: ResumeState? = null,
)

class HomeActions(
    val titles: TitleActions,
    val remove: (TitleCard) -> Unit,
    val retry: () -> Unit,
    val openList: (uuid: String) -> Unit,
    val openUpdate: () -> Unit,
)

/** What to go on with, what is new, and the lists. */
@Composable
fun HomeScreen(viewModel: HomeViewModel = koinViewModel(), recentViewModel: RecentViewModel = koinViewModel()) {
    val titles = rememberTitleActions(viewModel.opener)
    val navActions = checkNotNull(LocalNav3Actions.current)
    val actions = remember(viewModel, recentViewModel, titles, navActions) {
        HomeActions(
            titles = titles,
            remove = viewModel::remove,
            retry = { recentViewModel.feed.reset() },
            openList = navActions::goToList,
            openUpdate = navActions::goToAppUpdate,
        )
    }
    val saved by viewModel.saved.collectAsState()
    val favorites by viewModel.opener.favorites.collectAsState()
    val sources by viewModel.sources.collectAsState()
    val source = recentViewModel.currentSource
    val feed = recentViewModel.feed
    val recentItems = feed.items
    val updates = koinInject<AppUpdateRepository>()
    // Not one that was skipped or put off
    val update by updates.promptedUpdate.collectAsState(null)
    val newVersion = update?.updateRealVersion?.let(AppUpdate::displayVersion)
    val rows = remember(saved, sources, source, recentItems, newVersion) {
        saved?.let { homeRows(it.continuing, it.updates, source?.let { recentRow(source, recentItems) }, it.lists, sources) }
            ?.let { if (newVersion == null) it else it.withUpdate(newVersion) }
    }
    HomeContent(
        ui = HomeUi(
            rows = rows,
            favorites = favorites,
            source = source,
            sourcesLoaded = recentViewModel.sourcesLoaded,
            hasSources = recentViewModel.sources.isNotEmpty(),
            extensionsWait = sources.waitForTrust(),
            loading = feed.isRefreshing || !feed.hasStarted,
            failed = feed.lastLoadFailed,
            resuming = viewModel.opener.state,
        ),
        actions = actions,
    )
}

private class HeldCard(val key: String, val handoff: CoverHandoff?)

private enum class Body { Rows, NoSources, Loading, Failed, Empty }

@Composable
internal fun HomeContent(ui: HomeUi, actions: HomeActions) {
    val rows = ui.rows.orEmpty()
    val body = when {
        rows.isNotEmpty() -> Body.Rows
        ui.rows == null -> Body.Loading
        ui.sourcesLoaded && !ui.hasSources -> Body.NoSources
        ui.source == null || ui.loading -> Body.Loading
        ui.failed -> Body.Failed
        else -> Body.Empty
    }
    val memory = rememberTvFocusMemory()
    val places = rememberSaveable { HashMap<String, String>() }
    val focus = remember(memory) { HomeFocus(memory, places) }
    val firstCard = focus.update(rows)
    val cards = remember(rows) { rows.flatMap { it.cards + listOfNotNull(it.showAll?.card) }.associateBy { it.key } }
    var held by remember { mutableStateOf<HeldCard?>(null) }
    // The card itself, because it may leave the page when it is taken off a list
    var addingToList by remember { mutableStateOf<TitleCard?>(null) }
    // Otherwise its menu would open by itself once the card is back
    if (held != null && rows.none { row -> row.cards.any { it.key == held?.key } }) SideEffect { held = null }

    val covered by rememberUpdatedState(ui.resuming != null)
    val isTopPage = LocalIsTopPage.current
    // Under the loading page this one leaves focus alone, and takes it back afterwards
    val isOnTop = remember(isTopPage) { { isTopPage() && !covered } }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalIsTopPage provides isOnTop) {
            Box(Modifier.fillMaxSize()) {
                when (body) {
                    Body.Rows -> {
                        val spotlight = rememberSpotlight(cards, { memory.lastKey }, fallbackKey = firstCard!!)
                        SpotlightBackground(spotlight)
                        Column {
                            Spotlight(spotlight, Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY, end = TvSizes.SafeX))
                            CardRows(rows, ui.favorites, focus, actions, onHold = { held = it })
                        }
                    }

                    Body.Loading -> {
                        // Reading what is saved takes no time, unless it waits for the extensions
                        val isLong by produceState(false) {
                            delay(SAVED_MILLIS)
                            value = true
                        }
                        if (ui.rows != null || isLong) LoadingCards()
                    }

                    Body.NoSources -> NoExtensionsMessage(
                        title = "Nothing to watch yet",
                        wait = ui.extensionsWait,
                        then = "and its titles fill this page.",
                        onClick = actions.titles.getExtensions,
                        modifier = Modifier.focusMemory(memory, EXTENSIONS),
                    )

                    Body.Failed, Body.Empty -> TvPageMessage(
                        title = ui.source?.displayName.orEmpty().let {
                            if (body == Body.Failed) "Couldn't load $it" else "$it has nothing here"
                        },
                        text = if (body == Body.Failed) "The site may be down, or the TV may be offline." else null,
                    ) {
                        TvButton(
                            text = "Try again",
                            icon = Icons.Default.Refresh,
                            primary = true,
                            onClick = actions.retry,
                            modifier = Modifier.focusMemory(memory, RETRY),
                        )
                    }
                }
            }
            val heldCard = held?.let { cards[it.key] }
            TitlePanel(
                card = heldCard,
                favorite = heldCard?.url in ui.favorites,
                actions = actions.titles,
                onAddToList = { addingToList = heldCard },
                extra = if (heldCard?.resume == null) emptyList() else listOf(
                    TvPanelItem("remove", "Remove from Continue watching", icon = Icons.Default.Close) {
                        actions.remove(heldCard)
                    }
                ),
                onDismiss = { held = null },
                handoff = held?.handoff,
                isOnPage = { it.key in cards },
            )
            AddToListPanel(addingToList, onDismiss = { addingToList = null })
            RestoreFocus(
                memory = memory,
                keys = remember(rows, body) {
                    when (body) {
                        Body.Rows -> rows.flatMap { it.keys }
                        Body.NoSources -> listOf(EXTENSIONS)
                        Body.Failed, Body.Empty -> listOf(RETRY)
                        Body.Loading -> emptyList()
                    }
                },
                first = when (body) {
                    Body.Rows -> firstCard
                    Body.NoSources -> EXTENSIONS
                    Body.Failed, Body.Empty -> RETRY
                    Body.Loading -> null
                },
            )
        }
        TitleHost(ui.resuming, actions.titles)
    }
}

/** Every row in its place, with the one that has focus right under the Spotlight. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardRows(
    rows: List<HomeRow>,
    favorites: Set<String>,
    focus: HomeFocus,
    actions: HomeActions,
    onHold: (HeldCard) -> Unit,
) {
    val alongARow = LocalBringIntoViewSpec.current
    val headingPx = with(LocalDensity.current) { HeadingHeight.toPx() }
    val toTheTop = remember(headingPx) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - headingPx
        }
    }
    val listState = rememberLazyListState()
    // Rows that come or go above the one with focus must not move it
    remember(rows) {
        val row = focus.focusedRow()
        if (row >= 0) Snapshot.withoutReadObservation { listState.requestScrollToItem(row) }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides toTheTop) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = RoomBelow),
            verticalArrangement = Arrangement.spacedBy(RowGap),
            modifier = Modifier
                .fillMaxSize()
                .padding(start = TvSizes.ContentStart - CardGrowth)
                .onKeyEvent { it.type == KeyEventType.KeyDown && focus.onKey(it.key, listState) },
        ) {
            items(rows, key = { it.key }) { row ->
                CompositionLocalProvider(LocalBringIntoViewSpec provides alongARow) {
                    // A row on its way to another place would be scrolled to where it still was
                    CardRow(row, favorites, focus, actions, onHold, Modifier.animateItem(placementSpec = null))
                }
            }
        }
    }
}

@Composable
private fun CardRow(
    row: HomeRow,
    favorites: Set<String>,
    focus: HomeFocus,
    actions: HomeActions,
    onHold: (HeldCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val focusedIndex = rememberSaveable { mutableIntStateOf(-1) }
    // The list only remembers its position, or follows its first visible card. An episode that was just watched moves to the
    // front of its row.
    remember(row.keys) {
        Snapshot.withoutReadObservation {
            val lastKey = focus.memory.lastKey
            val index = row.keys.indexOf(lastKey)
            if (index < 0) return@withoutReadObservation
            val layout = listState.layoutInfo
            val shown = layout.visibleItemsInfo.firstOrNull { it.key == lastKey }
            if (shown != null) {
                // The others move around it
                val end = layout.viewportEndOffset - layout.afterContentPadding - shown.size
                listState.requestScrollToItem(index, -shown.offset.coerceAtMost(end).coerceAtLeast(0))
            } else if (index != focusedIndex.intValue) {
                listState.requestScrollToItem(index)
            }
            focusedIndex.intValue = index
        }
    }
    // Every row, because each has a card that focus comes back to
    OnCardSizeChange { if (focusedIndex.intValue >= 0) listState.requestScrollToItem(focusedIndex.intValue) }
    Column(modifier) {
        Text(
            row.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.height(HeadingHeight).padding(start = CardGrowth, end = TvSizes.SafeX),
        )
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(start = CardGrowth, end = TvSizes.SafeX),
            horizontalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            itemsIndexed(row.cards, key = { _, card -> card.key }) { index, card ->
                val cardModifier = Modifier
                    .animateItem()
                    .focusMemory(focus.memory, card.key)
                    .onFocusChanged { if (it.hasFocus) focusedIndex.intValue = index }
                if (row.key == UPDATE_ROW) {
                    TvMoreCard(text = "Update", icon = Icons.Default.SystemUpdate, onClick = actions.openUpdate, modifier = cardModifier)
                } else if (card.resume != null) {
                    TvWideCard(
                        title = card.title,
                        detail = card.detail.orEmpty(),
                        imageUrl = card.imageUrl,
                        headers = card.headers,
                        progress = card.progress,
                        onClick = { actions.titles.resume(card) },
                        onHold = { onHold(HeldCard(card.key, handoff = null)) },
                        modifier = cardModifier,
                    )
                } else {
                    CoverCard(card, card.url in favorites, focus, actions, onHold, cardModifier)
                }
            }
            row.showAll?.let { showAll ->
                item(key = showAll.card.key) {
                    TvMoreCard(
                        text = "Show all",
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        onClick = { actions.openList(showAll.listUuid) },
                        modifier = Modifier
                            .animateItem()
                            .focusMemory(focus.memory, showAll.card.key)
                            .onFocusChanged { if (it.hasFocus) focusedIndex.intValue = row.cards.size },
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverCard(
    card: TitleCard,
    isFavorite: Boolean,
    focus: HomeFocus,
    actions: HomeActions,
    onHold: (HeldCard) -> Unit,
    modifier: Modifier,
) {
    val sharedKey = remember(card.url, card.sourceName) { SharedItemKey(card.url, card.sourceName) }
    val handoff = rememberCoverHandoff(sharedKey)
    // A title can be in several rows, and only one of its covers can fly
    val flies by remember(focus, card.key) { derivedStateOf { focus.memory.lastKey == card.key } }
    TvCoverCard(
        title = card.title,
        imageUrl = card.imageUrl,
        headers = card.headers,
        badge = if (isFavorite) Icons.Default.Favorite else null,
        sharedKey = sharedKey.takeIf { flies },
        onImage = handoff.onImageSet,
        onClick = {
            handoff.handOff()
            actions.titles.open(card)
        },
        onHold = { onHold(HeldCard(card.key, handoff)) },
        modifier = modifier,
    )
}

/** Where the first row will be. It stands still, because a slow TV is busy loading. */
@Composable
private fun LoadingCards() {
    val size = LocalCardSize.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(CardGap),
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .padding(start = TvSizes.ContentStart, top = TvSizes.SafeY + SpotlightHeight + HeadingHeight)
            .semantics { contentDescription = "Loading" },
    ) {
        repeat(size.columns) { Box(Modifier.size(size.cover).background(NoCover, CoverShape)) }
    }
}

/**
 * Where focus goes between the rows, and when they change.
 *
 * @param places the card each row was left on, by the row's key
 */
private class HomeFocus(val memory: TvFocusMemory, private val places: MutableMap<String, String>) {
    private var rows = emptyList<HomeRow>()

    /** The card that has focus, or should get it. */
    private var target: String? = null

    /** Null without rows. */
    fun update(newRows: List<HomeRow>): String? = Snapshot.withoutReadObservation {
        if (newRows != rows || target == null) {
            target = nextTarget(newRows)
            rows = newRows
        }
        target
    }

    /** The card with focus, or the one after it if that is gone. */
    private fun nextTarget(newRows: List<HomeRow>): String? {
        var last = memory.lastKey
        val left = newRows.flatMapTo(mutableSetOf()) { it.keys }
        // It went earlier, and focus hasn't come back to the rows since
        if (last != null && last !in left && rowOf(last) < 0) last = target
        if (last in left) return last

        val oldRow = rowOf(last)
        if (oldRow >= 0) {
            val cards = rows[oldRow].keys
            val index = cards.indexOf(last)
            (cards.drop(index + 1) + cards.take(index).reversed()).firstOrNull { it in left }?.let { return it }
            // The whole row is gone
            val rowsLeft = newRows.associateBy { it.key }
            (rows.drop(oldRow + 1) + rows.take(oldRow).reversed()).firstNotNullOfOrNull { rowsLeft[it.key] }?.let { return place(it) }
        }
        return newRows.firstOrNull()?.cards?.first()?.key
    }

    private fun place(row: HomeRow) = places[row.key]?.takeIf { it in row.keys } ?: row.cards.first().key

    private fun rowOf(card: String?) = rows.indexOfFirst { card in it.keys }

    fun focusedRow() = rowOf(target)

    /** The focus search would take any card that is roughly there, so only moves along a row are left to it. */
    fun onKey(key: Key, listState: LazyListState): Boolean {
        val row = rowOf(memory.lastKey)
        if (row < 0) return false
        return when (key) {
            Key.DirectionUp -> move(row, -1, listState)
            Key.DirectionDown -> move(row, 1, listState)
            else -> false
        }
    }

    private fun move(from: Int, by: Int, listState: LazyListState): Boolean {
        val next = rows.getOrNull(from + by) ?: return true
        memory.lastKey?.let { places[rows[from].key] = it }
        // Scrolls at once until the row is composed. Focus then brings it to its place, animated.
        while (next.keys.none(memory::isPlaced)) {
            if (listState.dispatchRawDelta(by * listState.layoutInfo.viewportSize.height / 2f) == 0f) return true
        }
        memory.moveTo(place(next)) || memory.moveTo(next.keys.first(memory::isPlaced))
        return true
    }
}
