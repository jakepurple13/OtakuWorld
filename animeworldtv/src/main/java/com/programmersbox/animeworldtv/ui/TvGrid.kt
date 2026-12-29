package com.programmersbox.animeworldtv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp

internal val CoverColumnGap = 21.dp
internal val CoverRowGap = 20.dp

/**
 * A page's grid of covers, with as many columns as [LocalCardSize] says.
 *
 * @param rows as for [keepColumn]
 * @param keys the key of every item in the grid, in order. For a grid with more than covers.
 */
@Composable
internal fun TvCoverGrid(
    state: LazyGridState,
    memory: TvFocusMemory,
    rows: List<List<String>>,
    modifier: Modifier = Modifier,
    keys: List<String>? = null,
    content: LazyGridScope.() -> Unit,
) {
    val size = LocalCardSize.current
    OnCardSizeChange {
        val index = (keys ?: rows.flatten()).indexOf(memory.lastKey)
        if (index >= 0) state.requestScrollToItem(index)
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(size.columns),
        state = state,
        // The top leaves room for a focused cover to grow
        contentPadding = PaddingValues(top = 12.dp, bottom = TvSizes.SafeY),
        horizontalArrangement = Arrangement.spacedBy(CoverColumnGap),
        verticalArrangement = Arrangement.spacedBy(CoverRowGap),
        modifier = modifier
            .width(size.cover.width * size.columns + CoverColumnGap * (size.columns - 1))
            .fillMaxHeight()
            .keepColumn(state, memory, rows),
        content = content,
    )
}

/**
 * Runs [scroll] when the cards got another size, also while the page was away. What had focus last can be off screen then,
 * and focus would go to something else. Put it before the list.
 */
@Composable
internal fun OnCardSizeChange(scroll: () -> Unit) {
    val size = LocalCardSize.current
    val shown = rememberSaveable { arrayOf(size) }
    if (shown[0] == size) return
    shown[0] = size
    Snapshot.withoutReadObservation(scroll)
}

/**
 * Makes Up and Down stay in their column of a `LazyVerticalGrid`, at any speed. Put it on the grid.
 *
 * Without it, a press toward a row that isn't composed yet goes to the wrong column. The focus search has the grid add
 * items one at a time, and takes the first it gets.
 *
 * A row that is too short for the column gives its last item, and the way on or back returns to the column. At the
 * first and the last row the press is left to the focus search, so it can leave the grid.
 *
 * @param rows the [focusMemory] key of every item in the grid, by row. Nothing else in the grid can have focus.
 */
@Composable
fun Modifier.keepColumn(state: LazyGridState, memory: TvFocusMemory, rows: List<List<String>>): Modifier {
    val keeper = remember(LocalCardSize.current) { ColumnKeeper() }
    return onKeyEvent {
        if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
        when (it.key) {
            Key.DirectionDown -> keeper.move(1, state, memory, rows)
            Key.DirectionUp -> keeper.move(-1, state, memory, rows)
            Key.DirectionLeft, Key.DirectionRight -> {
                keeper.forgetColumn()
                false
            }
            else -> false
        }
    }
}

private class ColumnKeeper {
    private var column = 0

    /** The item that Up or Down last went to. It may be in another column, when its row is short. */
    private var reached: String? = null

    /** The item that has focus at the next Up or Down decides the column. */
    fun forgetColumn() {
        reached = null
    }

    /** False when the grid has no such row. */
    fun move(by: Int, state: LazyGridState, memory: TvFocusMemory, rows: List<List<String>>): Boolean {
        val lastKey = memory.lastKey
        val from = rows.indexOfFirst { lastKey in it }
        if (from < 0) return false
        val row = rows.getOrNull(from + by) ?: return false
        if (lastKey != reached) column = rows[from].indexOf(lastKey)

        val key = row.getOrElse(column) { row.last() }
        // Scrolls at once to where the row begins, which composes it. Focus then brings all of it in, animated.
        while (!memory.isPlaced(key)) {
            if (state.dispatchRawDelta(state.layoutInfo.distanceToNextRow(by)) == 0f) return false
        }
        if (!memory.moveTo(key)) return false
        reached = key
        return true
    }
}

/** How far to scroll until one pixel shows of the row after the last visible one, or before the first when [rows] < 0. */
private fun LazyGridLayoutInfo.distanceToNextRow(rows: Int): Float {
    if (visibleItemsInfo.isEmpty()) return 0f
    return if (rows > 0) {
        val end = visibleItemsInfo.maxOf { it.offset.y + it.size.height }
        (end + mainAxisItemSpacing + 1 - viewportEndOffset).coerceAtLeast(1).toFloat()
    } else {
        val start = visibleItemsInfo.minOf { it.offset.y }
        (start - mainAxisItemSpacing - 1 - viewportStartOffset).coerceAtMost(-1).toFloat()
    }
}
