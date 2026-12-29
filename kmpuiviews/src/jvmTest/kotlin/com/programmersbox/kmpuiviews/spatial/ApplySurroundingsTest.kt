package com.programmersbox.kmpuiviews.spatial

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ApplySurroundingsTest {

    /** Says in [calls] what it was told. A load waits for [loaded], and a call named in [broken] throws. */
    private class FakeEnvironment : SurroundingsEnvironment<String> {
        val calls = mutableListOf<String>()
        val broken = mutableSetOf<String>()
        val loaded = CompletableDeferred<String>()
        override suspend fun load(): String {
            calls += "load"
            return loaded.await()
        }

        override fun showRoom() = call("room")

        override fun showScene(scene: String?) = call("scene $scene")

        override fun clear() = call("clear")

        override fun release(scene: String) = call("release $scene")

        private fun call(name: String) {
            calls += name
            check(name !in broken) { "$name is broken" }
        }
    }

    private val environment = FakeEnvironment()

    @Test
    fun my_room_loads_nothing() = runTest {
        val job = launch { applySurroundings(MutableStateFlow(Surroundings.MyRoom), environment) }
        runCurrent()
        assertEquals(listOf("room"), environment.calls)

        job.cancel()
        runCurrent()
        assertEquals(listOf("room", "clear"), environment.calls)
    }

    @Test
    fun the_scene_is_loaded_once_and_released_after_it_is_cleared() = runTest {
        val choices = MutableStateFlow(Surroundings.Virtual)
        environment.loaded.complete("lake")
        val job = launch { applySurroundings(choices, environment) }
        runCurrent()
        choices.value = Surroundings.MyRoom
        advanceUntilIdle()
        choices.value = Surroundings.Virtual
        advanceUntilIdle()
        job.cancel()
        runCurrent()

        assertEquals(
            listOf("load", "scene lake", "room", "scene lake", "clear", "release lake"),
            environment.calls,
        )
    }

    @Test
    fun a_choice_changed_while_loading_wins() = runTest {
        val choices = MutableStateFlow(Surroundings.Virtual)
        val job = launch { applySurroundings(choices, environment) }
        runCurrent()
        choices.value = Surroundings.MyRoom
        runCurrent()
        environment.loaded.complete("lake")
        runCurrent()
        assertEquals(listOf("load", "room"), environment.calls)

        choices.value = Surroundings.Virtual
        advanceUntilIdle()
        assertEquals("scene lake", environment.calls.last())
        job.cancel()
    }

    @Test
    fun rapid_changes_load_once_and_end_on_the_last_choice() = runTest {
        val choices = MutableSharedFlow<Surroundings>()
        environment.loaded.complete("lake")
        val job = launch { applySurroundings(choices, environment) }
        runCurrent()
        repeat(5) {
            choices.emit(Surroundings.MyRoom)
            runCurrent()
            choices.emit(Surroundings.Virtual)
            runCurrent()
        }
        advanceUntilIdle()

        // The first at once, and the last after the system's fade. Nothing in between.
        assertEquals(listOf("room", "load", "scene lake"), environment.calls)
        job.cancel()
    }

    @Test
    fun changing_back_during_the_fade_changes_nothing() = runTest {
        val choices = MutableStateFlow(Surroundings.MyRoom)
        val job = launch { applySurroundings(choices, environment) }
        runCurrent()
        choices.value = Surroundings.Virtual
        runCurrent()
        choices.value = Surroundings.MyRoom
        advanceUntilIdle()

        assertEquals(listOf("room"), environment.calls)
        job.cancel()
    }

    @Test
    fun the_same_choice_again_changes_nothing() = runTest {
        val choices = MutableSharedFlow<Surroundings>()
        val job = launch { applySurroundings(choices, environment) }
        runCurrent()
        // The saved value comes again whenever another setting changes.
        repeat(3) { choices.emit(Surroundings.MyRoom) }
        runCurrent()

        assertEquals(listOf("room"), environment.calls)
        job.cancel()
    }

    @Test
    fun leaving_while_loading_shows_no_scene() = runTest {
        val job = launch { applySurroundings(MutableStateFlow(Surroundings.Virtual), environment) }
        runCurrent()
        job.cancel()
        environment.loaded.complete("lake")
        runCurrent()

        assertEquals(listOf("load", "clear"), environment.calls)
    }

    @Test
    fun a_load_that_throws_shows_the_systems_environment() = runTest {
        environment.loaded.completeExceptionally(IllegalStateException("broken file"))
        val job = launch { applySurroundings(MutableStateFlow(Surroundings.Virtual), environment) }
        runCurrent()
        assertEquals(listOf("load", "scene null"), environment.calls)

        job.cancel()
        runCurrent()
        assertEquals(listOf("load", "scene null", "clear"), environment.calls)
    }

    /** SceneCore does this when it gives up by itself. It must not look like leaving Full Space. */
    @Test
    fun a_load_that_cancels_itself_shows_the_systems_environment() = runTest {
        environment.loaded.completeExceptionally(CancellationException("gave up"))
        val choices = MutableStateFlow(Surroundings.Virtual)
        val job = launch { applySurroundings(choices, environment) }
        runCurrent()
        assertEquals(listOf("load", "scene null"), environment.calls)

        choices.value = Surroundings.MyRoom
        advanceUntilIdle()
        assertEquals("room", environment.calls.last())
        job.cancel()
    }

    @Test
    fun leaving_during_the_fade_drops_the_waiting_change() = runTest {
        val choices = MutableStateFlow(Surroundings.MyRoom)
        val job = launch { applySurroundings(choices, environment) }
        runCurrent()
        choices.value = Surroundings.Virtual
        advanceTimeBy(500)
        job.cancel()
        advanceUntilIdle()

        assertEquals(listOf("room", "clear"), environment.calls)
    }

    @Test
    fun the_next_change_waits_for_the_systems_fade() = runTest {
        val choices = MutableStateFlow(Surroundings.MyRoom)
        environment.loaded.complete("lake")
        val job = launch { applySurroundings(choices, environment) }
        runCurrent()
        choices.value = Surroundings.Virtual
        advanceTimeBy(1_499)
        runCurrent()
        assertEquals(listOf("room"), environment.calls)

        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf("room", "load", "scene lake"), environment.calls)
        job.cancel()
    }

    @Test
    fun a_room_that_cannot_be_shown_does_not_stop_the_next_choice() = runTest {
        val choices = MutableStateFlow(Surroundings.MyRoom)
        environment.broken += "room"
        environment.loaded.complete("lake")
        val job = launch { applySurroundings(choices, environment) }
        runCurrent()
        assertEquals(listOf("room"), environment.calls)

        choices.value = Surroundings.Virtual
        advanceUntilIdle()
        assertEquals(listOf("room", "load", "scene lake"), environment.calls)
        job.cancel()
    }

    /** The failed call may have changed something, so the room is asked for again. */
    @Test
    fun going_back_after_a_scene_that_cannot_be_shown_shows_the_room_again() = runTest {
        val choices = MutableStateFlow(Surroundings.MyRoom)
        environment.broken += "scene lake"
        environment.loaded.complete("lake")
        val job = launch { applySurroundings(choices, environment) }
        runCurrent()
        choices.value = Surroundings.Virtual
        advanceUntilIdle()
        choices.value = Surroundings.MyRoom
        advanceUntilIdle()

        assertEquals(listOf("room", "load", "scene lake", "room"), environment.calls)
        job.cancel()
    }

    @Test
    fun a_scene_that_may_still_be_up_is_not_released() = runTest {
        environment.broken += "clear"
        environment.loaded.complete("lake")
        val job = launch { applySurroundings(MutableStateFlow(Surroundings.Virtual), environment) }
        runCurrent()
        job.cancel()
        runCurrent()

        assertEquals(listOf("load", "scene lake", "clear"), environment.calls)
    }
}
