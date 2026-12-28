package com.programmersbox.animeworldtv.ui

import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type

/**
 * Makes Up and Down stay in their column of a `LazyVerticalGrid`, at any speed. Put it on the grid.
 *
 * Without it, a press toward a row that isn't composed yet goes to the wrong column. The focus search has the grid add
 * items one at a time, and takes the first it gets.
 *
 * A last row that is too short for the column gives its last item, and the way back up returns to the column. At the
 * first and the last row the press is left to the focus search, so it can leave the grid.
 *
 * @param keys the [focusMemory] key of every item in the grid, in order. The grid has nothing but these items.
 */
@Composable
fun Modifier.keepColumn(state: LazyGridState, memory: TvFocusMemory, keys: List<String>, columns: Int): Modifier {
    val keeper = remember { ColumnKeeper() }
    return onKeyEvent {
        if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
        when (it.key) {
            Key.DirectionDown -> keeper.move(1, state, memory, keys, columns)
            Key.DirectionUp -> keeper.move(-1, state, memory, keys, columns)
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
    fun move(rows: Int, state: LazyGridState, memory: TvFocusMemory, keys: List<String>, columns: Int): Boolean {
        val index = keys.indexOf(memory.lastKey)
        val row = index / columns + rows
        if (index < 0 || row !in 0..keys.lastIndex / columns) return false
        if (memory.lastKey != reached) column = index % columns

        val key = keys[(row * columns + column).coerceAtMost(keys.lastIndex)]
        // Scrolls at once to where the row begins, which composes it. Focus then brings all of it in, animated.
        while (!memory.isPlaced(key)) {
            if (state.dispatchRawDelta(state.layoutInfo.distanceToNextRow(rows)) == 0f) return false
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
