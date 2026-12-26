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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.player.LOADING_FADE_MILLIS
import com.programmersbox.animeworldtv.ui.CoverShape
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.NoCover
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvCoverCard
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvMessage
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvWideCard
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.recent.RecentViewModel
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.CoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.rememberCoverHandoff
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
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
    val loading: Boolean = false,
    val failed: Boolean = false,
    val resuming: ResumeState? = null,
)

class HomeActions(
    val open: (HomeCard) -> Unit,
    val resume: (HomeCard) -> Unit,
    val cancelResume: () -> Unit,
    val setFavorite: (HomeCard, favorite: Boolean) -> Unit,
    val remove: (HomeCard) -> Unit,
    val retry: () -> Unit,
    val getExtensions: () -> Unit,
)

/** What to go on with, what is new, and the lists. */
@Composable
fun HomeScreen(viewModel: HomeViewModel = koinViewModel(), recentViewModel: RecentViewModel = koinViewModel()) {
    val anime = koinInject<GenericAnimeTv>()
    val notifier = koinInject<InAppNotifier>()
    val navActions = LocalNavActions.current
    val actions = remember(viewModel, recentViewModel, anime, notifier, navActions) {
        HomeActions(
            open = { card -> viewModel.open(card) { navActions.details(it, card.openedFrom) } },
            resume = { card ->
                viewModel.resume(card) { episode, show ->
                    anime.playUnderLoadingScreen(viewModel.viewModelScope, episode, show, navActions, notifier)
                }
            },
            cancelResume = viewModel::cancelResume,
            setFavorite = viewModel::setFavorite,
            remove = viewModel::remove,
            retry = { recentViewModel.feed.reset() },
            getExtensions = navActions::extensionList,
        )
    }
    val saved by viewModel.saved.collectAsState()
    val sources by viewModel.sources.collectAsState()
    val source = recentViewModel.currentSource
    val feed = recentViewModel.feed
    val recentItems = feed.items
    val rows = remember(saved, sources, source, recentItems) {
        saved?.let { homeRows(it.continuing, it.updates, source?.let { recentRow(source, recentItems) }, it.lists, sources) }
    }
    HomeContent(
        ui = HomeUi(
            rows = rows,
            favorites = saved?.favorites.orEmpty(),
            source = source,
            sourcesLoaded = recentViewModel.sourcesLoaded,
            hasSources = recentViewModel.sources.isNotEmpty(),
            loading = feed.isRefreshing || !feed.hasStarted,
            failed = feed.lastLoadFailed,
            resuming = viewModel.resuming,
        ),
        actions = actions,
    )
}

/**
 * Plays [episode] in [scope], and returns once the loading screen covers the page. From then on Cancel is up to that
 * screen, and a source may take minutes to notice it.
 */
private suspend fun GenericAnimeTv.playUnderLoadingScreen(
    scope: CoroutineScope,
    episode: KmpChapterModel,
    show: KmpInfoModel,
    navActions: NavigationActions,
    notifier: InAppNotifier,
) {
    val playing = scope.launch(Dispatchers.IO) {
        try {
            chapterOnClick(episode, show.chapters, show, navActions)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // An outdated extension throws errors, not only exceptions
            notifier.error("Couldn't play ${episode.name}", e.message)
        }
    }
    try {
        merge(
            snapshotFlow { episodeLoader.state != null }.filter { it },
            flow {
                playing.join()
                emit(true)
            },
        ).first()
    } catch (e: CancellationException) {
        playing.cancel()
        throw e
    }
    // It fades in over this page
    if (playing.isActive) delay(LOADING_FADE_MILLIS.toLong())
}

/** "Part 3, 14 min left", or the source. Null for a source that isn't installed, because its saved name may be a number. */
internal val HomeCard.detail: String?
    get() {
        if (resume == null) return source?.displayName
        if (resume.durationMs <= 0) return resume.episodeName
        val minutes = (resume.durationMs - resume.positionMs + 59_999) / 60_000
        return "${resume.episodeName}, ${minutes.coerceAtLeast(1)} min left"
    }

/** How much of the episode was watched, from 0 to 1. Null while unknown. */
internal val HomeCard.progress: Float?
    get() = resume?.takeIf { it.durationMs > 0 }?.let { (it.positionMs.toFloat() / it.durationMs).coerceIn(0f, 1f) }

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
    var held by remember { mutableStateOf<HeldCard?>(null) }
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
                        val cards = remember(rows) { rows.flatMap { it.cards }.associateBy { it.key } }
                        val spotlight = rememberSpotlight(cards, { memory.lastKey }, fallbackKey = firstCard!!)
                        SpotlightBackground(spotlight)
                        Column {
                            Spotlight(spotlight, Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY, end = TvSizes.SafeX))
                            CardRows(rows, ui.favorites, focus, actions, onHold = { held = it })
                        }
                        CardPanel(held, cards, ui.favorites, actions, onDismiss = { held = null })
                    }

                    // Reading what is saved takes no time, so nothing is announced for it
                    Body.Loading -> if (ui.rows != null) LoadingCards()

                    Body.NoSources -> HomeMessage(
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

                    Body.Failed, Body.Empty -> HomeMessage(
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
            RestoreFocus(
                memory = memory,
                keys = remember(rows, body) {
                    when (body) {
                        Body.Rows -> rows.flatMap { row -> row.cards.map { it.key } }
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
        ResumeHost(ui.resuming, actions)
    }
}

@Composable
private fun HomeMessage(title: String, text: String?, button: @Composable () -> Unit) =
    TvMessage(title, text, Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY), button)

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
    remember(row.cards.map { it.key }) {
        Snapshot.withoutReadObservation {
            val lastKey = focus.memory.lastKey
            val index = row.cards.indexOfFirst { it.key == lastKey }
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
                if (card.resume != null) {
                    TvWideCard(
                        title = card.title,
                        detail = card.detail.orEmpty(),
                        imageUrl = card.imageUrl,
                        headers = card.headers,
                        progress = card.progress,
                        onClick = { actions.resume(card) },
                        onHold = { onHold(HeldCard(card.key, handoff = null)) },
                        modifier = cardModifier,
                    )
                } else {
                    CoverCard(card, card.url in favorites, focus, actions, onHold, cardModifier)
                }
            }
        }
    }
}

@Composable
private fun CoverCard(
    card: HomeCard,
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
            actions.open(card)
        },
        onHold = { onHold(HeldCard(card.key, handoff)) },
        modifier = modifier,
    )
}

/** What holding OK on a card offers. Open while [held] is one of [cards]. */
@Composable
private fun CardPanel(
    held: HeldCard?,
    cards: Map<String, HomeCard>,
    favorites: Set<String>,
    actions: HomeActions,
    onDismiss: () -> Unit,
) {
    val card = held?.let { cards[it.key] }
    val isFavorite = card?.url in favorites
    TvPanel(
        visible = card != null,
        title = card?.title.orEmpty(),
        subtitle = card?.detail,
        items = if (card == null) emptyList() else listOfNotNull(
            TvPanelItem("resume", "Resume episode", icon = Icons.Default.PlayArrow) { actions.resume(card) }
                .takeIf { card.resume != null },
            TvPanelItem("details", "Details", icon = Icons.Default.Info) {
                held.handoff?.handOff()
                actions.open(card)
            },
            TvPanelItem(
                key = "favorite",
                title = if (isFavorite) "Remove from favorites" else "Add to favorites",
                icon = if (isFavorite) Icons.Default.FavoriteBorder else Icons.Default.Favorite,
            ) { actions.setFavorite(card, !isFavorite) },
            TvPanelItem("remove", "Remove from Continue watching", icon = Icons.Default.Close) { actions.remove(card) }
                .takeIf { card.resume != null },
        ),
        onDismiss = onDismiss,
    )
}

/** Where the first row will be. It stands still, because a slow TV is busy loading. */
@Composable
private fun LoadingCards() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(CardGap),
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .padding(start = TvSizes.ContentStart, top = TvSizes.SafeY + SpotlightHeight + HeadingHeight)
            .semantics { contentDescription = "Loading" },
    ) {
        repeat(7) { Box(Modifier.size(TvSizes.CoverWidth, TvSizes.CoverHeight).background(NoCover, CoverShape)) }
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
        val left = newRows.flatMapTo(mutableSetOf()) { row -> row.cards.map { it.key } }
        // It went earlier, and focus hasn't come back to the rows since
        if (last != null && last !in left && rowOf(last) < 0) last = target
        if (last in left) return last

        val oldRow = rowOf(last)
        if (oldRow >= 0) {
            val cards = rows[oldRow].cards.map { it.key }
            val index = cards.indexOf(last)
            (cards.drop(index + 1) + cards.take(index).reversed()).firstOrNull { it in left }?.let { return it }
            // The whole row is gone
            val rowsLeft = newRows.associateBy { it.key }
            (rows.drop(oldRow + 1) + rows.take(oldRow).reversed()).firstNotNullOfOrNull { rowsLeft[it.key] }?.let { return place(it) }
        }
        return newRows.firstOrNull()?.cards?.first()?.key
    }

    private fun place(row: HomeRow) = places[row.key]?.takeIf { place -> row.cards.any { it.key == place } } ?: row.cards.first().key

    private fun rowOf(card: String?) = rows.indexOfFirst { row -> row.cards.any { it.key == card } }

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
        while (next.cards.none { memory.isPlaced(it.key) }) {
            if (listState.dispatchRawDelta(by * listState.layoutInfo.viewportSize.height / 2f) == 0f) return true
        }
        memory.moveTo(place(next)) || memory.moveTo(next.cards.first { memory.isPlaced(it.key) }.key)
        return true
    }
}
