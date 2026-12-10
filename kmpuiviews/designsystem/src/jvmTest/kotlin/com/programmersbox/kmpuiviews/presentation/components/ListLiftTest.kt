package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ListLiftTest {
    @Test
    fun `rows that move up from the rest lift for a while`() = runComposeUiTest {
        mainClock.autoAdvance = false
        var suggested by mutableStateOf(emptyList<String>())
        var rest by mutableStateOf(listOf("a", "b", "c"))
        var lifting: Set<String> = emptySet()
        setContent { lifting = rememberLifting(suggested, rest).toSet() }
        mainClock.advanceTimeByFrame()

        suggested = listOf("b")
        rest = listOf("a", "c")
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        assertEquals(setOf("b"), lifting)

        mainClock.advanceTimeBy(600)
        assertEquals(emptySet(), lifting)
    }

    @Test
    fun `rows already in the box when first shown don't lift`() = runComposeUiTest {
        mainClock.autoAdvance = false
        var lifting: Set<String> = emptySet()
        setContent { lifting = rememberLifting(listOf("b"), listOf("a", "c")).toSet() }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()

        assertEquals(emptySet(), lifting)
    }
}
