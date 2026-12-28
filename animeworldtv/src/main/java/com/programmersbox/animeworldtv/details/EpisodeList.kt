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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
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
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.presentation.details.OtherSourceRow
import com.programmersbox.kmpuiviews.presentation.details.OtherSourceStatus
import kotlin.math.abs
import kotlin.math.roundToInt

/** Room on both sides of a list, so that it doesn't cut off a focused row, which is wider than the others. */
internal val RowGrowth = 10.dp

private const val ORDER = "order"
private const val RANGE = "range:"
private const val EPISODE = "episode:"

private const val DOWNLOADED = "Downloaded"

private fun rangeKey(range: IntRange) = "$RANGE${range.first}"

/**
 * Where the list begins. It is kept until the episode to resume changes.
 *
 * @param resume the episode to resume that this was made for
 * @param episode the one the list started on, which also decides the range
 */
private class ListStart(
    val resume: Int,
    val episode: Int,
    val newestFirst: Boolean,
    val scroll: LazyListState,
) {
    companion object {
        // One value, so that a scroll position is never restored for another episode
        val Saver = Saver<ListStart?, List<Any>>(
            save = { start ->
                start?.run {
                    listOf(resume, episode, newestFirst, scroll.firstVisibleItemIndex, scroll.firstVisibleItemScrollOffset)
                }
            },
            restore = { (resume, episode, newestFirst, index, offset) ->
                ListStart(resume as Int, episode as Int, newestFirst as Boolean, LazyListState(index as Int, offset as Int))
            },
        )
    }
}

/**
 * One range of the episodes, and what is on the screen for it. Episodes are named by their index, the oldest first.
 *
 * @param resume null while there are no episodes
 * @param ranges in the order they are shown
 * @param rows the episodes of [range] in the order they are shown
 * @param openedKey the focus key of the episode that the page was opened for. Null when it isn't in [rows].
 */
internal class EpisodeListState(
    val episodes: List<KmpChapterModel>,
    val resume: ResumeTarget?,
    val ranges: List<IntRange>,
    val range: IntRange,
    val rows: List<Int>,
    val newestFirst: Boolean,
    val focusKeys: List<String>,
    val openedKey: String?,
    val scroll: LazyListState,
    val memory: TvFocusMemory,
    private val firstEpisode: Int,
    private val episodeKeys: List<String>,
    private val show: (IntRange, newestFirst: Boolean) -> Unit,
) {
    fun keyOf(episode: Int) = episodeKeys[episode]

    /** Goes to the episode to resume, or to where the list started when the user chose another range. */
    fun focusEpisode(): Boolean {
        val episode = resume?.index?.takeIf { it in rows } ?: firstEpisode
        val position = rows.indexOf(episode)
        // Scrolls at once, which composes the row. Focus then brings all of it in, animated.
        while (!memory.isPlaced(keyOf(episode))) {
            val screen = scroll.layoutInfo.viewportSize.height.toFloat()
            if (scroll.dispatchRawDelta(if (position < scroll.firstVisibleItemIndex) -screen else screen) == 0f) return false
        }
        return memory.moveTo(keyOf(episode))
    }

    /** Shows [range] until there is another episode to resume. */
    fun choose(range: IntRange) = show(range, newestFirst)

    fun reverse() = show(range, !newestFirst)
}

@Composable
internal fun rememberEpisodeListState(ui: DetailsUi, memory: TvFocusMemory): EpisodeListState {
    val episodes = remember(ui.info) { ui.info?.episodesOldestFirst().orEmpty() }
    // A source can list a URL twice, and keys must be unique
    val episodeKeys = remember(episodes) { gridItemKeys(episodes.map { it.url }).map { EPISODE + it } }
    val resume = remember(episodes, ui.watched, ui.positions) {
        resumeTarget(episodes, ui.watched) { ui.positions[it] ?: 0 }
    }
    val oldestFirstRanges = remember(episodes.size) { episodeRanges(episodes.size) }
    fun rangeOf(episode: Int) = oldestFirstRanges.find { episode + 1 in it } ?: IntRange.EMPTY

    // Null as well when the show no longer has it
    val opened = remember(episodes, ui.startEpisode) {
        episodes.indexOfFirst { it.url == ui.startEpisode }.takeIf { it >= 0 }
    }

    fun startIn(range: IntRange, newestFirst: Boolean, resume: Int, preferred: Int = resume): ListStart {
        val top = if (newestFirst) range.last else range.first
        val episode = if (preferred + 1 in range) preferred else top - 1
        // One row above it stays in sight. That is the one just played when the oldest is first.
        val position = (abs(top - 1 - episode) - 1).coerceAtLeast(0)
        return ListStart(resume, episode, newestFirst, LazyListState(position))
    }

    var saved by rememberSaveable(stateSaver = ListStart.Saver) { mutableStateOf<ListStart?>(null) }
    val arriving = remember { booleanArrayOf(true) }
    val old = saved
    val start = when {
        resume == null || old?.resume == resume.index -> old
        // What was watched is often known only after the episodes, and must not move the list away from this one
        opened != null && old == null -> startIn(rangeOf(opened), newestFirst = true, resume.index, opened)
        opened != null && old?.episode == opened -> ListStart(resume.index, opened, old.newestFirst, old.scroll)
        // The user is in this list, so it stays where it is
        old != null && !arriving[0] && rangeOf(old.episode) == rangeOf(resume.index) &&
            Snapshot.withoutReadObservation { memory.lastKey }?.startsWith(EPISODE) == true ->
            ListStart(resume.index, resume.index, old.newestFirst, old.scroll)
        else -> startIn(rangeOf(resume.index), old?.newestFirst ?: true, resume.index)
    }
    SideEffect {
        saved = start
        arriving[0] = false
    }

    val newestFirst = start?.newestFirst ?: true
    val firstEpisode = (start?.episode ?: 0).coerceIn(0, episodes.lastIndex.coerceAtLeast(0))
    val range = rangeOf(firstEpisode)
    val ranges = remember(oldestFirstRanges, newestFirst) {
        if (newestFirst) oldestFirstRanges.reversed() else oldestFirstRanges
    }
    val rows = remember(range, newestFirst) {
        range.map { it - 1 }.let { if (newestFirst) it.reversed() else it }
    }
    val focusKeys = remember(ranges, rows, episodeKeys) {
        ranges.map(::rangeKey) + ORDER + rows.map { episodeKeys[it] }
    }
    val noScroll = remember { LazyListState() }
    return EpisodeListState(
        episodes = episodes,
        resume = resume,
        ranges = ranges,
        range = range,
        rows = rows,
        newestFirst = newestFirst,
        focusKeys = focusKeys,
        openedKey = opened?.takeIf { it in rows }?.let(episodeKeys::get),
        scroll = start?.scroll ?: noScroll,
        memory = memory,
        firstEpisode = firstEpisode,
        episodeKeys = episodeKeys,
        show = { chosen, order -> if (resume != null) saved = startIn(chosen, order, resume.index) },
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
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    val bookmarked = episode.url in ui.bookmarks
                    TvRow(
                        title = episode.name,
                        detail = episode.status(ui),
                        leading = when {
                            episode.url in ui.watched -> Icons.Default.CheckCircle
                            index == state.resume?.index || episode.url in ui.positions -> Icons.Default.PlayCircle
                            else -> Icons.Default.RadioButtonUnchecked
                        },
                        trailing = Icons.Default.Bookmark.takeIf { bookmarked },
                        onClick = { onPlay(episode) },
                        onHold = { onHold(index) },
                        end = { DownloadMark(episode.url, ui.downloads) },
                        modifier = Modifier
                            .animateItem()
                            .semantics { if (bookmarked) stateDescription = "Bookmarked" }
                            .focusMemory(memory, state.keyOf(index)),
                    )
                }
            }
        }
    }
}

/** Whether the episode is saved, or how far its download is. On its own, so that only this changes with every percent. */
@Composable
private fun DownloadMark(url: String, downloads: Map<String, ChapterDownloadUiState>) {
    val label by remember(url, downloads) {
        derivedStateOf {
            when (val state = downloads[url]) {
                null, ChapterDownloadUiState.None -> null
                ChapterDownloadUiState.Queued -> "Waiting"
                is ChapterDownloadUiState.Downloading ->
                    if (state.fraction < 0) "Downloading" else "${(state.fraction * 100).roundToInt()}%"
                ChapterDownloadUiState.Downloaded -> DOWNLOADED
            }
        }
    }
    when (val text = label) {
        null -> Unit
        DOWNLOADED -> Icon(Icons.Default.DownloadDone, contentDescription = DOWNLOADED, modifier = Modifier.size(20.dp))
        else -> Text(text, style = MaterialTheme.typography.bodySmall)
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
