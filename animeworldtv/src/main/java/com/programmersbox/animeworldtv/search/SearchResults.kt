package com.programmersbox.animeworldtv.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.ui.CoverShape
import com.programmersbox.animeworldtv.ui.LocalCardSize
import com.programmersbox.animeworldtv.ui.NoCover
import com.programmersbox.animeworldtv.ui.OnCardSizeChange
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvCover
import com.programmersbox.animeworldtv.ui.TvCoverCard
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvMessage
import com.programmersbox.animeworldtv.ui.TvMoreCard
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchUiState
import com.programmersbox.kmpuiviews.presentation.globalsearch.SourceOutcome
import com.programmersbox.kmpuiviews.presentation.globalsearch.SourceSearch
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.CoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuImageElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.customSharedElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.rememberCoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.sharedItemKey

/** Room beside the first card for it to grow. */
internal val CardGrowth = 12.dp
private val CardGap = 21.dp
private val RowGap = 18.dp

// Focus keys of the buttons in a message
private const val RETRY = "retry"
private const val SEARCH_ANYWAY = "searchAnyway"

private const val RECENT_PREFIX = "recent:"
private const val MORE_PREFIX = "more:"

/** One line of the results. [focusKeys] are what can have focus in it, from left to right. */
internal sealed interface SearchLine {
    val key: String
    val focusKeys: List<String>

    data class Heading(val text: String) : SearchLine {
        override val key = "heading"
        override val focusKeys = emptyList<String>()
    }

    data class Recent(val item: HistoryItem) : SearchLine {
        override val key = "$RECENT_PREFIX${item.searchText}"
        override val focusKeys = listOf(key)
    }

    /** The best match, with a button for every source that has it. */
    data class Best(val title: String, val copies: List<Result>) : SearchLine {
        override val key = "best"
        override val focusKeys = copies.map { it.key }
    }

    /** @param more null when the source has no more */
    data class Covers(override val key: String, val source: String, val covers: List<Result>, val more: MoreCard?) : SearchLine {
        override val focusKeys = covers.map { it.key } + listOfNotNull(more?.key)
    }

    data class Failed(override val key: String, val source: SourceSearch) : SearchLine {
        override val focusKeys = listOf(key)
    }
}

internal data class Result(val key: String, val item: KmpItemModel, val source: String)

/** The last card of a row, which loads the next page. */
internal data class MoreCard(val key: String, val status: More.Status, val source: SourceSearch)

private val SourceSearch.name get() = source.apiService.displayName

internal fun recentLines(recent: List<HistoryItem>): List<SearchLine> =
    listOf(SearchLine.Heading(if (recent.isEmpty()) "Search every source at once" else "Recent searches")) +
        recent.map(SearchLine::Recent)

/**
 * Every focus key has the number of the search in it, so new results never look like the old ones.
 *
 * @param more by [rowKey]
 * @param order the place of each package. Those with the same are in the order in which they answered.
 */
internal fun GlobalSearchUiState.Results.lines(more: Map<String, More>, order: Map<String, Int>): List<SearchLine> = buildList {
    card?.let { card ->
        val copies = card.copies.mapNotNull { copy ->
            sources
                .find { source -> (source.outcome as? SourceOutcome.Found)?.items.orEmpty().any { it === copy } }
                ?.let { Result("copy:$generation:${it.key}", copy, it.name) }
        }
        add(SearchLine.Best(card.title, copies))
    }
    // As Browse sorts them
    rows.sortedBy { order[it.source.source.packageName] ?: 0 }.mapTo(this) { row ->
        val key = rowKey(row.source)
        val next = more[key] ?: More()
        SearchLine.Covers(
            key = "row:$key",
            source = row.source.name,
            covers = (row.covers + next.items).map { Result("cover:$key:${it.url}", it, row.source.name) },
            // Another one for every page, so that focus goes on to what it brought
            more = MoreCard("$MORE_PREFIX${next.page}:$key", next.status, row.source).takeIf { next.status != More.Status.End },
        )
    }
    sources.filter { it.outcome == SourceOutcome.Failed }.mapTo(this) { SearchLine.Failed("failed:$generation:${it.key}", it) }
}

/** What can have focus beside the keyboard: a list for every line. */
internal fun GlobalSearchUiState.focusRows(lines: List<SearchLine>): List<List<String>> = when (this) {
    GlobalSearchUiState.Offline -> listOf(listOf(SEARCH_ANYWAY))
    is GlobalSearchUiState.AllFailed -> listOf(listOf(RETRY))
    is GlobalSearchUiState.NoMatches -> if (failed.isEmpty()) emptyList() else listOf(listOf(RETRY))
    else -> lines.map { it.focusKeys }.filter { it.isNotEmpty() }
}

/** What is beside the keyboard. [lines] are those of [results], or the recent searches. */
@Composable
internal fun SearchResults(
    results: GlobalSearchUiState,
    lines: List<SearchLine>,
    favorites: Set<String>,
    focus: SearchFocus,
    actions: SearchActions,
    onHoldCover: (HeldCover) -> Unit,
    onHoldRecent: (HistoryItem) -> Unit,
) {
    when (results) {
        GlobalSearchUiState.Offline -> TvMessage(
            title = "You're offline",
            text = "The search runs once the TV is online again.",
        ) {
            TvButton(
                text = "Search anyway",
                primary = true,
                onClick = actions.searchNow,
                modifier = Modifier.focusMemory(focus.memory, SEARCH_ANYWAY),
            )
        }

        is GlobalSearchUiState.AllFailed -> TvMessage(
            title = "No source answered",
            text = "The sites may be down, or the TV may be offline.",
        ) { RetryButton(focus.memory, RETRY, actions.retryAll) }

        is GlobalSearchUiState.NoMatches -> TvMessage(
            title = "No source has “${results.query}”",
            text = if (results.failed.isEmpty()) {
                "Try fewer letters, or another spelling."
            } else {
                "No answer from ${results.failed.joinToString { it.name }}."
            },
        ) { if (results.failed.isNotEmpty()) RetryButton(focus.memory, RETRY, actions.retryAll) }

        else -> if (lines.isEmpty()) {
            LoadingRow()
        } else {
            // A new search starts at the top
            key((results as? GlobalSearchUiState.Results)?.generation) {
                Lines(lines, favorites, focus, actions, onHoldCover, onHoldRecent)
            }
        }
    }
}

@Composable
private fun RetryButton(memory: TvFocusMemory, key: String, onClick: () -> Unit) = TvButton(
    text = "Try again",
    icon = Icons.Default.Refresh,
    onClick = onClick,
    modifier = Modifier.focusMemory(memory, key),
)

@Composable
private fun Lines(
    lines: List<SearchLine>,
    favorites: Set<String>,
    focus: SearchFocus,
    actions: SearchActions,
    onHoldCover: (HeldCover) -> Unit,
    onHoldRecent: (HistoryItem) -> Unit,
) {
    val listState = rememberLazyListState()
    // Lines come at any time, and the list itself would follow its first visible one
    remember(lines.map { it.key }) {
        Snapshot.withoutReadObservation {
            val visible = listState.layoutInfo.visibleItemsInfo
            val focused = lines.indexOfFirst { focus.memory.lastKey in it.focusKeys }
            val shown = visible.find { it.key == lines.getOrNull(focused)?.key }
            when {
                // Stays in place while the others move around it
                shown != null -> listState.requestScrollToItem(focused, -shown.offset)
                // The best match may come after other results
                visible.isNotEmpty() && listState.firstVisibleItemIndex == 0 -> listState.requestScrollToItem(0)
            }
        }
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = TvSizes.SafeY, bottom = TvSizes.SafeY),
        verticalArrangement = Arrangement.spacedBy(if (lines.first() is SearchLine.Heading) 6.dp else RowGap),
        modifier = Modifier
            .fillMaxSize()
            .onKeyEvent { it.type == KeyEventType.KeyDown && focus.onKey(it.key, listState) },
    ) {
        items(lines, key = { it.key }) { line ->
            // A line on its way to another place would be scrolled to where it still was
            val modifier = Modifier.animateItem(placementSpec = null)
            when (line) {
                is SearchLine.Heading -> Heading(line.text, modifier.padding(start = CardGrowth))

                is SearchLine.Recent -> TvRow(
                    title = line.item.searchText,
                    leading = Icons.Default.History,
                    onClick = { actions.searchAgain(line.item) },
                    onHold = { onHoldRecent(line.item) },
                    modifier = modifier
                        .padding(start = CardGrowth, end = TvSizes.SafeX)
                        .focusMemory(focus.memory, line.key),
                )

                is SearchLine.Best -> BestMatchCard(line, favorites, focus.memory, actions, modifier)
                is SearchLine.Covers -> CoverRow(line, favorites, focus.memory, actions, onHoldCover, modifier)

                is SearchLine.Failed -> Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = modifier.padding(start = CardGrowth, end = TvSizes.SafeX),
                ) {
                    Text(
                        "${line.source.name} didn't answer",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    RetryButton(focus.memory, line.key) { actions.retry(line.source) }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) = Text(
    text,
    style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.SemiBold,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier.height(34.dp).padding(end = TvSizes.SafeX),
)

@Composable
private fun BestMatchCard(
    best: SearchLine.Best,
    favorites: Set<String>,
    memory: TvFocusMemory,
    actions: SearchActions,
    modifier: Modifier,
) {
    val first = best.copies.first().item
    val handoff = rememberCoverHandoff(first.sharedItemKey())
    // The cover flies to whichever copy is opened
    val chosen by remember(best, memory) { derivedStateOf { best.copies.find { it.key == memory.lastKey }?.item } }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .padding(start = CardGrowth, end = TvSizes.SafeX)
            .fillMaxWidth()
            .background(Color.White.copy(alpha = .08f), RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        TvCover(
            imageUrl = first.imageUrl,
            headers = first.extras,
            onImage = handoff.onImageSet,
            modifier = Modifier
                .customSharedElement(chosen?.let { OtakuImageElement(it.sharedItemKey()) })
                .size(84.dp, 124.dp)
                .clip(CoverShape),
        )
        Column {
            Text(
                "Best match",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp),
            )
            Text(
                best.title,
                style = MaterialTheme.typography.titleLarge,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
            )
            LazyRow(
                // Leaves room for the first button to grow
                contentPadding = PaddingValues(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(best.copies, key = { _, copy -> copy.key }) { index, copy ->
                    val isFavorite = copy.item.url in favorites
                    TvButton(
                        text = copy.source,
                        icon = if (isFavorite) Icons.Default.Favorite else null,
                        primary = index == 0,
                        onClick = {
                            // Only the first copy's cover is loaded
                            if (index == 0) handoff.handOff()
                            actions.open(copy.item)
                        },
                        modifier = Modifier
                            .animateItem()
                            .then(if (isFavorite) Modifier.semantics { contentDescription = "In your favorites" } else Modifier)
                            .focusMemory(memory, copy.key),
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverRow(
    row: SearchLine.Covers,
    favorites: Set<String>,
    memory: TvFocusMemory,
    actions: SearchActions,
    onHold: (HeldCover) -> Unit,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    OnCardSizeChange {
        val index = row.focusKeys.indexOf(memory.lastKey)
        if (index >= 0) listState.requestScrollToItem(index)
    }
    Column(modifier) {
        Heading(row.source, Modifier.padding(start = CardGrowth))
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(start = CardGrowth, end = TvSizes.SafeX),
            horizontalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            items(row.covers, key = { it.key }) { cover ->
                CoverCard(
                    cover = cover,
                    isFavorite = cover.item.url in favorites,
                    memory = memory,
                    actions = actions,
                    onHold = onHold,
                    modifier = Modifier.animateItem().focusMemory(memory, cover.key),
                )
            }
            row.more?.let { more ->
                item(key = more.key) {
                    val (text, icon) = when (more.status) {
                        More.Status.Loading -> "Loading" to Icons.Default.HourglassEmpty
                        More.Status.Failed -> "Try again" to Icons.Default.Refresh
                        else -> "More" to Icons.AutoMirrored.Filled.ArrowForward
                    }
                    TvMoreCard(
                        text = text,
                        icon = icon,
                        onClick = { actions.loadMore(more.source) },
                        modifier = Modifier.animateItem().focusMemory(memory, more.key),
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverCard(
    cover: Result,
    isFavorite: Boolean,
    memory: TvFocusMemory,
    actions: SearchActions,
    onHold: (HeldCover) -> Unit,
    modifier: Modifier,
) {
    val item = cover.item
    val handoff = rememberCoverHandoff(item.sharedItemKey())
    // Two extensions for one site give the same title twice, and only one of its covers can fly
    val flies by remember(memory, cover.key) { derivedStateOf { memory.lastKey == cover.key } }
    TvCoverCard(
        title = item.title,
        imageUrl = item.imageUrl,
        headers = item.extras,
        badge = if (isFavorite) Icons.Default.Favorite else null,
        sharedKey = item.sharedItemKey().takeIf { flies },
        onImage = handoff.onImageSet,
        onClick = {
            handoff.handOff()
            actions.open(item)
        },
        onHold = { onHold(HeldCover(cover, handoff)) },
        modifier = modifier,
    )
}

internal class HeldCover(val result: Result, val handoff: CoverHandoff)

/** Where the first covers will be. It stands still, because a slow TV is busy loading. */
@Composable
private fun LoadingRow() {
    val size = LocalCardSize.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(CardGap),
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .padding(start = CardGrowth, top = TvSizes.SafeY + 34.dp)
            .semantics { contentDescription = "Loading" },
    ) {
        // The keyboard takes the place of two
        repeat(size.columns - 2) { Box(Modifier.size(size.cover).background(NoCover, CoverShape)) }
    }
}

/**
 * Where focus goes between the keyboard and the results, between the lines of the results, and when they change.
 *
 * @param places the key and the result that focus last left for the other side
 */
internal class SearchFocus(val memory: TvFocusMemory, private val places: MutableMap<String, String>) {
    private var rows = emptyList<List<String>>()

    /** What has focus, or should get it. */
    private var target: String? = null

    /** The result each row was left on, by the first one in it. */
    private val rowPlaces = HashMap<String, String>()

    /**
     * What has focus, or should get it once [newRows] are shown.
     *
     * @param others everything that isn't a result
     */
    fun update(newRows: List<List<String>>, others: List<String>): String = Snapshot.withoutReadObservation {
        val keys = newRows.flatMapTo(others.toMutableSet()) { it }
        // When it went earlier, focus hasn't come back since
        val last = memory.lastKey?.takeIf { it in keys || rowOf(it) != null } ?: target
        val next = if (last in keys) last else neighbor(last, newRows)
        (next ?: places[KEYBOARD]?.takeIf { it in others } ?: others.first()).also {
            target = it
            rows = newRows
        }
    }

    /** What to focus instead of [last]. Null for the keyboard. */
    private fun neighbor(last: String?, newRows: List<List<String>>): String? {
        val row = rowOf(last) ?: return null
        val left = newRows.flatten().toSet()
        val index = row.indexOf(last)
        val below = rows.drop(rows.indexOf(row) + 1)
        val above = rows.take(rows.indexOf(row)).reversed()
        fun nearest(rows: List<List<String>>) =
            rows.firstNotNullOfOrNull { other -> (listOfNotNull(rowPlaces[other.first()]) + other).firstOrNull { it in left } }
        if (row.first().startsWith(RECENT_PREFIX)) return nearest(below)
        if (row[index].startsWith(MORE_PREFIX)) {
            // The first of the new covers, or the last one if there are none
            val before = row.getOrNull(index - 1)
            val now = newRows.find { before in it }.orEmpty()
            now.getOrNull(now.indexOf(before) + 1)?.takeIf { before != null && !it.startsWith(MORE_PREFIX) }?.let { return it }
        }
        return (row.drop(index + 1) + row.take(index).reversed()).firstOrNull { it in left }
            ?: nearest(below + above)
            ?: newRows.firstOrNull()?.first()
    }

    private fun rowOf(key: String?) = rows.find { key in it }

    /** Goes back to the key that focus left. */
    fun enterKeyboard() {
        memory.lastKey?.let { places[RESULTS] = it }
        places[KEYBOARD]?.let(memory::moveTo)
    }

    /** Goes back to the result that focus left, or to the first one. */
    fun enterResults() {
        memory.lastKey?.let { places[KEYBOARD] = it }
        val place = places[RESULTS]
        if (place == null || !memory.moveTo(place)) rows.flatten().firstOrNull(memory::isPlaced)?.let(memory::moveTo)
    }

    /** The focus search would take any card that is roughly there, so only moves along a line are left to it. */
    fun onKey(key: Key, listState: LazyListState): Boolean {
        val by = when (key) {
            Key.DirectionUp -> -1
            Key.DirectionDown -> 1
            else -> return false
        }
        val last = memory.lastKey ?: return false
        val row = rowOf(last) ?: return false
        val next = rows.getOrNull(rows.indexOf(row) + by) ?: return true
        rowPlaces[row.first()] = last
        // Scrolls at once until the line is composed. Focus then brings it to its place, animated.
        while (next.none(memory::isPlaced)) {
            if (listState.dispatchRawDelta(by * listState.layoutInfo.viewportSize.height / 2f) == 0f) return true
        }
        val place = rowPlaces[next.first()]
        if (place == null || !memory.moveTo(place)) memory.moveTo(next.first(memory::isPlaced))
        return true
    }

    private companion object {
        const val KEYBOARD = "keyboard"
        const val RESULTS = "results"
    }
}
