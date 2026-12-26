package com.programmersbox.animeworldtv.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.ResumeTarget
import com.programmersbox.anime.shared.episodeRanges
import com.programmersbox.anime.shared.episodesOldestFirst
import com.programmersbox.anime.shared.gridItemKeys
import com.programmersbox.anime.shared.resumeTarget
import com.programmersbox.anime.shared.videoplayer.formatPlayerTime
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvChip
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.presentation.details.OtherSourceRow
import com.programmersbox.kmpuiviews.presentation.details.OtherSourceStatus

/** Room on both sides of a list, so that it doesn't cut off a focused row, which is wider than the others. */
internal val RowGrowth = 10.dp

private const val ORDER = "order"
private const val RANGE = "range:"
private const val EPISODE = "episode:"

private fun rangeKey(range: IntRange) = "$RANGE${range.first}"

/**
 * One range of the episodes, and what is on the screen for it. Episodes are named by their index, the oldest first.
 *
 * @param resume null while there are no episodes
 * @param ranges in the order they are shown
 * @param rows the episodes of [range] in the order they are shown
 */
internal class EpisodeListState(
    val episodes: List<KmpChapterModel>,
    val resume: ResumeTarget?,
    val ranges: List<IntRange>,
    val range: IntRange,
    val rows: List<Int>,
    val newestFirst: Boolean,
    val focusKeys: List<String>,
    val scroll: LazyListState,
    val memory: TvFocusMemory,
    private val shown: Int,
    private val episodeKeys: List<String>,
    private val setNewestFirst: (Boolean) -> Unit,
    private val setAnchor: (Int) -> Unit,
) {
    fun keyOf(episode: Int) = episodeKeys[episode]

    /** Goes to the episode to resume, or to where the list started when it is in another range. */
    fun focusEpisode(): Boolean {
        val episode = resume?.index?.takeIf { it in rows } ?: shown
        val position = rows.indexOf(episode)
        // Scrolls at once, which composes the row. Focus then brings all of it in, animated.
        while (!memory.isPlaced(keyOf(episode))) {
            val screen = scroll.layoutInfo.viewportSize.height.toFloat()
            if (scroll.dispatchRawDelta(if (position < scroll.firstVisibleItemIndex) -screen else screen) == 0f) return false
        }
        return memory.moveTo(keyOf(episode))
    }

    fun choose(range: IntRange) = setAnchor(start(range, newestFirst))

    fun reverse() {
        setAnchor(start(range, !newestFirst))
        setNewestFirst(!newestFirst)
    }

    /** Stops following the episode to resume, so that the list doesn't change under the user. */
    fun stay() = setAnchor(shown)

    private fun start(range: IntRange, newestFirst: Boolean): Int {
        val resume = resume?.index
        return if (resume != null && resume + 1 in range) resume else (if (newestFirst) range.last else range.first) - 1
    }
}

@Composable
internal fun rememberEpisodeListState(ui: DetailsUi, memory: TvFocusMemory): EpisodeListState {
    val episodes = remember(ui.info) { ui.info?.episodesOldestFirst().orEmpty() }
    // A source can list a URL twice, and keys must be unique
    val episodeKeys = remember(episodes) { gridItemKeys(episodes.map { it.url }).map { EPISODE + it } }
    val resume = remember(episodes, ui.watched, ui.positions) {
        resumeTarget(episodes, ui.watched) { ui.positions[it] ?: 0 }
    }
    val newestFirst: MutableState<Boolean> = rememberSaveable { mutableStateOf(true) }
    // The episode that the list started on, which also decides the range. Null while it follows the one to resume.
    val anchor: MutableState<Int?> = rememberSaveable { mutableStateOf(null) }
    val shown = (anchor.value ?: resume?.index ?: 0).coerceIn(0, episodes.lastIndex.coerceAtLeast(0))
    val ranges = remember(episodes.size, newestFirst.value) {
        episodeRanges(episodes.size).let { if (newestFirst.value) it.reversed() else it }
    }
    val range = ranges.find { shown + 1 in it } ?: IntRange.EMPTY
    val rows = remember(range, newestFirst.value) {
        range.map { it - 1 }.let { if (newestFirst.value) it.reversed() else it }
    }
    val scroll = rememberSaveable(shown, newestFirst.value, episodes.isEmpty(), saver = LazyListState.Saver) {
        LazyListState(firstVisibleItemIndex = rows.indexOf(shown).coerceAtLeast(0))
    }
    val focusKeys = remember(ranges, rows, episodeKeys) {
        ranges.map(::rangeKey) + ORDER + rows.map { episodeKeys[it] }
    }
    return EpisodeListState(
        episodes = episodes,
        resume = resume,
        ranges = ranges,
        range = range,
        rows = rows,
        newestFirst = newestFirst.value,
        focusKeys = focusKeys,
        scroll = scroll,
        memory = memory,
        shown = shown,
        episodeKeys = episodeKeys,
        setNewestFirst = { newestFirst.value = it },
        setAnchor = { anchor.value = it },
    )
}

@Composable
internal fun EpisodeList(
    state: EpisodeListState,
    ui: DetailsUi,
    onPlay: (KmpChapterModel) -> Unit,
    onHold: (Int) -> Unit,
) {
    val memory = state.memory
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.onFocusChanged { if (it.hasFocus) state.stay() },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = RowGrowth),
        ) {
            RangeChips(state, Modifier.weight(1f, fill = false))
            TvChip(
                text = if (state.newestFirst) "Newest" else "Oldest",
                selected = false,
                onClick = state::reverse,
                modifier = Modifier.focusMemory(memory, ORDER),
            )
        }
        key(state.scroll) {
            LazyColumn(
                state = state.scroll,
                contentPadding = PaddingValues(start = RowGrowth, end = RowGrowth, top = 6.dp, bottom = TvSizes.SafeY),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                // Up from the first row goes to the chip of this range, not to whichever is nearest
                modifier = Modifier.onKeyEvent {
                    it.type == KeyEventType.KeyDown && it.key == Key.DirectionUp &&
                        memory.lastKey == state.keyOf(state.rows.first()) && memory.moveTo(rangeKey(state.range))
                },
            ) {
                items(state.rows, key = { state.keyOf(it) }) { index ->
                    val episode = state.episodes[index]
                    TvRow(
                        title = episode.name,
                        detail = episode.status(ui),
                        leading = when {
                            episode.url in ui.watched -> Icons.Default.CheckCircle
                            index == state.resume?.index || episode.url in ui.positions -> Icons.Default.PlayCircle
                            else -> Icons.Default.RadioButtonUnchecked
                        },
                        onClick = { onPlay(episode) },
                        onHold = { onHold(index) },
                        modifier = Modifier
                            .animateItem()
                            .focusMemory(memory, state.keyOf(index)),
                    )
                }
            }
        }
    }
}

@Composable
private fun RangeChips(state: EpisodeListState, modifier: Modifier) {
    val selected = state.ranges.indexOf(state.range)
    val scroll = rememberLazyListState(initialFirstVisibleItemIndex = selected)
    LaunchedEffect(selected) {
        // A range that the user just chose is on screen already
        if (state.memory.lastKey?.startsWith(RANGE) != true) scroll.scrollToItem(selected)
    }
    LazyRow(
        state = scroll,
        // Room for a focused chip to grow
        contentPadding = PaddingValues(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        items(state.ranges, key = ::rangeKey) { range ->
            TvChip(
                text = if (state.ranges.size == 1) "All ${range.last}" else "${range.first}–${range.last}",
                selected = range == state.range,
                onClick = { state.choose(range) },
                modifier = Modifier
                    .animateItem()
                    .focusMemory(state.memory, rangeKey(range)),
            )
        }
    }
}

/** Such as "Watched, 14 Dec". Null when nothing is known about it. */
internal fun KmpChapterModel.status(ui: DetailsUi): String? = listOfNotNull(
    if (url in ui.watched) "Watched" else ui.positions[url]?.let { "Stopped at ${formatPlayerTime(it)}" },
    uploaded.takeIf { it.isNotBlank() },
).joinToString().ifEmpty { null }

/** Where the episodes will be. It stands still, because a slow TV is busy loading. */
@Composable
internal fun LoadingEpisodes() {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            // Below the chips
            .padding(start = RowGrowth, end = RowGrowth, top = 48.dp)
            .semantics { contentDescription = "Loading" },
    ) {
        repeat(6) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .background(Color.White.copy(alpha = .07f), RoundedCornerShape(12.dp))
            )
        }
    }
}

@Composable
internal fun NoEpisodes(onRefresh: () -> Unit, buttonModifier: Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize(),
    ) {
        Text("No episodes yet", style = MaterialTheme.typography.titleLarge)
        TvButton("Refresh from source", onClick = onRefresh, icon = Icons.Default.Refresh, modifier = buttonModifier)
    }
}

/** What the search for the title in other sources found. Empty while nobody asked for it. */
@Composable
internal fun OtherSources(
    sources: List<OtherSourceRow>?,
    found: List<OtherSourceRow>,
    memory: TvFocusMemory,
    onOpen: (KmpItemModel) -> Unit,
) {
    if (sources == null) return
    Column {
        Text(
            when {
                found.isNotEmpty() -> "Found on other sources"
                sources.any { it.status == OtherSourceStatus.Searching } -> "Searching other sources…"
                else -> "No other source has this title"
            },
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = RowGrowth),
        )
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            contentPadding = PaddingValues(start = RowGrowth, end = RowGrowth, top = 6.dp, bottom = TvSizes.SafeY),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(found, key = ::foundKey) { source ->
                val item = source.items.first()
                TvRow(
                    title = item.title,
                    detail = source.sourceName,
                    onClick = { onOpen(item) },
                    modifier = Modifier
                        .animateItem()
                        .focusMemory(memory, foundKey(source)),
                )
            }
        }
    }
}
