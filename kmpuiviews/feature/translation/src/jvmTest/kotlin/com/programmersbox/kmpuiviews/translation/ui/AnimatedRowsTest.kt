package com.programmersbox.kmpuiviews.translation.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AnimatedRowsTest {

    /** The row's height on screen, clipped by its enter or exit. */
    private fun ComposeUiTest.height(text: String) = onNodeWithText(text).fetchSemanticsNode().boundsInRoot.height

    @Test
    fun aRemovedRowStaysInPlaceUntilItsExitEnds() = runComposeUiTest {
        val items = mutableStateOf(listOf("a", "b", "c"))
        val positions = mutableMapOf<String, Pair<Int, Int>>()
        val leaving = mutableMapOf<String, Boolean>()
        mainClock.autoAdvance = false
        setContent {
            Column {
                AnimatedRows(items.value, key = { it }) { item, index, count, isLeaving ->
                    positions[item] = index to count
                    leaving[item] = isLeaving
                    Text(item)
                }
            }
        }
        mainClock.advanceTimeByFrame()
        val full = height("b")

        items.value = listOf("a", "c")
        mainClock.advanceTimeBy(100)
        onNodeWithText("b").assertExists()
        assertTrue(height("b") < full, "shrinking")
        assertEquals(1 to 3, positions["b"], "keeps its place among the rows")
        assertEquals(true, leaving["b"], "a leaving row is told, so it can disable its actions")
        assertEquals(false, leaving["c"])

        mainClock.advanceTimeBy(2_000)
        onNodeWithText("b").assertDoesNotExist()
        assertEquals(1 to 2, positions["c"])
    }

    @Test
    fun rowsOnTheFirstFrameShowAtOnce_laterOnesExpandIn() = runComposeUiTest {
        val items = mutableStateOf(listOf("a"))
        mainClock.autoAdvance = false
        setContent { Column { AnimatedRows(items.value, key = { it }) { item, _, _, _ -> Text(item) } } }
        mainClock.advanceTimeByFrame()
        val full = height("a")

        items.value = listOf("a", "b")
        mainClock.advanceTimeBy(100)
        assertTrue(height("b") < full, "expanding")

        mainClock.advanceTimeBy(2_000)
        assertEquals(full, height("b"))
    }

    @Test
    fun aRowAddedBackWhileLeavingReturns() = runComposeUiTest {
        val items = mutableStateOf(listOf("a", "b"))
        mainClock.autoAdvance = false
        setContent { Column { AnimatedRows(items.value, key = { it }) { item, _, _, _ -> Text(item) } } }
        mainClock.advanceTimeByFrame()
        val full = height("b")

        items.value = listOf("a")
        mainClock.advanceTimeBy(100)
        items.value = listOf("a", "b")
        mainClock.advanceTimeBy(2_000)
        assertEquals(full, height("b"))
    }
}
