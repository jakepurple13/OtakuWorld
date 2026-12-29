package com.programmersbox.kmpuiviews.spatial

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ApplyOpenInTest {

    private class CountingController : SpaceController {
        var requests = 0
        override val space = Space.Home
        override val surroundings = Surroundings.MyRoom
        override val switching = false
        override fun enterFullSpace() {
            requests++
        }

        override fun exitFullSpace() = Unit
        override fun setSurroundings(value: Surroundings) = Unit
    }

    private val controller = CountingController()
    private var registry by mutableStateOf(SaveableStateRegistry(null) { true })
    private var shown by mutableStateOf(true)

    private fun ComposeUiTest.launch(saved: suspend () -> Space) = setContent {
        CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
            if (shown) ApplyOpenIn(controller, saved)
        }
    }

    /** What a recreated activity does: save, leave, and compose again from what was saved. */
    private fun ComposeUiTest.recreate() {
        val state = registry.performSave()
        shown = false
        waitForIdle()
        registry = SaveableStateRegistry(state) { true }
        shown = true
        waitForIdle()
    }

    @Test
    fun full_space_is_asked_for_at_launch() = runComposeUiTest {
        launch { Space.Full }
        waitForIdle()

        assertEquals(1, controller.requests)
    }

    @Test
    fun home_space_asks_for_nothing() = runComposeUiTest {
        launch { Space.Home }
        waitForIdle()

        assertEquals(0, controller.requests)
    }

    @Test
    fun a_recreated_activity_does_not_ask_again() = runComposeUiTest {
        launch { Space.Full }
        waitForIdle()
        recreate()

        assertEquals(1, controller.requests)
    }

    @Test
    fun choosing_full_space_later_waits_for_the_next_start() = runComposeUiTest {
        var choice = Space.Home
        launch { choice }
        waitForIdle()
        choice = Space.Full
        recreate()

        assertEquals(0, controller.requests)
    }

    @Test
    fun a_choice_read_late_is_still_applied() = runComposeUiTest {
        val choice = CompletableDeferred<Space>()
        launch { choice.await() }
        waitForIdle()
        recreate()
        choice.complete(Space.Full)
        waitForIdle()

        assertEquals(1, controller.requests)
    }
}
