package com.programmersbox.kmpuiviews.spatial

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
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

        override fun showDimmableRoom() = call("dimmable room")

        override fun dimRoom(opacity: Float) = call("dim $opacity")

        override fun clear() = call("clear")

        override fun release(scene: String) = call("release $scene")

        private fun call(name: String) {
            calls += name
            check(name !in broken) { "$name is broken" }
        }
    }

    private val environment = FakeEnvironment()

    private val surroundings = MutableStateFlow(Surroundings.MyRoom)
    private val dims = MutableStateFlow(true)

    /** Null while no episode is open. */
    private val playing = MutableStateFlow<Boolean?>(null)

    /** In two steps with a second between them. */
    private suspend fun fadeInTwo(from: Float, to: Float, onOpacity: (Float) -> Unit) {
        onOpacity((from + to) / 2)
        delay(1_000)
        onOpacity(to)
    }

    private fun TestScope.applyAll() = launch {
        applySurroundings(surroundings, environment, roomLight(dims, playing), ::fadeInTwo)
    }

    /** The calls since the last time. */
    private fun TestScope.newCalls(): List<String> {
        advanceUntilIdle()
        return environment.calls.toList().also { environment.calls.clear() }
    }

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

    @Test
    fun the_room_dims_while_playing_and_brightens_on_pause() = runTest {
        playing.value = false
        val job = applyAll()
        assertEquals(listOf("dimmable room"), newCalls())

        playing.value = true
        assertEquals(listOf("dim 0.645", "dim 0.3"), newCalls())
        playing.value = false
        assertEquals(listOf("dim 0.645", "dim 0.99"), newCalls())
        job.cancel()
    }

    @Test
    fun opening_and_leaving_the_player_each_change_the_environment_once() = runTest {
        val job = applyAll()
        assertEquals(listOf("room"), newCalls())

        playing.value = true
        assertEquals(listOf("dimmable room", "dim 0.645", "dim 0.3"), newCalls())
        playing.value = null
        assertEquals(listOf("room"), newCalls())
        job.cancel()
    }

    @Test
    fun entering_full_space_with_an_open_episode_never_shows_the_plain_room() = runTest {
        playing.value = true
        val job = applyAll()

        assertEquals(listOf("dimmable room", "dim 0.645", "dim 0.3"), newCalls())
        job.cancel()
        assertEquals(listOf("clear"), newCalls())
    }

    /** At exactly 1 the system blacks out the whole view, the video included. */
    @Test
    fun pausing_never_uses_full_opacity() = runTest {
        playing.value = true
        val job = applyAll()
        repeat(3) {
            advanceUntilIdle()
            playing.value = playing.value != true
        }
        val opacities = newCalls().mapNotNull { it.removePrefix("dim ").toFloatOrNull() }

        assertEquals(0.99f, opacities.max())
        assertEquals(0.3f, opacities.min())
        job.cancel()
    }

    @Test
    fun a_pause_in_the_middle_goes_on_from_there() = runTest {
        playing.value = false
        val job = applyAll()
        newCalls()
        playing.value = true
        advanceTimeBy(500)
        playing.value = false

        assertEquals(listOf("dim 0.645", "dim 0.8175", "dim 0.99"), newCalls())
        job.cancel()
    }

    /** Any preference that is saved sends all of them again. */
    @Test
    fun the_same_values_again_leave_a_running_fade_alone() = runTest {
        val dims = MutableSharedFlow<Boolean>(replay = 1)
        dims.emit(true)
        playing.value = true
        val job = launch { applySurroundings(surroundings, environment, roomLight(dims, playing), ::fadeInTwo) }
        advanceTimeBy(2_000)
        dims.emit(true)

        assertEquals(listOf("dimmable room", "dim 0.645", "dim 0.3"), newCalls())
        job.cancel()
    }

    @Test
    fun a_room_that_does_not_come_back_is_asked_for_again() = runTest {
        playing.value = true
        val job = applyAll()
        newCalls()
        environment.broken += "room"
        playing.value = null
        runCurrent()
        assertEquals(listOf("room"), environment.calls)

        environment.broken.clear()
        assertEquals(listOf("room", "room"), newCalls())
        job.cancel()
    }

    @Test
    fun a_room_that_never_comes_back_is_given_up_until_something_changes() = runTest {
        playing.value = true
        val job = applyAll()
        newCalls()
        environment.broken += "room"
        playing.value = null
        advanceTimeBy(60_000)
        assertEquals(List(3) { "room" }, environment.calls)
        environment.calls.clear()

        playing.value = true
        assertEquals(listOf("dimmable room", "dim 0.645", "dim 0.3"), newCalls())
        environment.broken.clear()
        playing.value = null
        assertEquals(listOf("room"), newCalls())
        job.cancel()
    }

    @Test
    fun the_light_goes_down_after_the_systems_fade() = runTest {
        playing.value = true
        val job = applyAll()
        advanceTimeBy(1_499)
        assertEquals(listOf("dimmable room"), environment.calls)

        advanceTimeBy(2)
        assertEquals(listOf("dimmable room", "dim 0.645"), environment.calls)
        job.cancel()
    }

    @Test
    fun turning_the_setting_off_brings_the_room_back() = runTest {
        playing.value = true
        val job = applyAll()
        newCalls()

        dims.value = false
        assertEquals(listOf("room"), newCalls())
        playing.value = false
        playing.value = null
        assertEquals(emptyList(), newCalls())

        playing.value = false
        dims.value = true
        assertEquals(listOf("dimmable room"), newCalls())
        job.cancel()
    }

    @Test
    fun a_virtual_scene_is_not_dimmed() = runTest {
        surroundings.value = Surroundings.Virtual
        environment.loaded.complete("lake")
        val job = applyAll()
        assertEquals(listOf("load", "scene lake"), newCalls())

        playing.value = true
        assertEquals(emptyList(), newCalls())
        playing.value = false
        playing.value = null
        assertEquals(emptyList(), newCalls())
        job.cancel()
    }

    @Test
    fun surroundings_can_change_while_an_episode_plays() = runTest {
        environment.loaded.complete("lake")
        playing.value = true
        val job = applyAll()
        newCalls()

        surroundings.value = Surroundings.Virtual
        assertEquals(listOf("load", "scene lake"), newCalls())
        surroundings.value = Surroundings.MyRoom
        assertEquals(listOf("dimmable room", "dim 0.645", "dim 0.3"), newCalls())
        job.cancel()
    }

    @Test
    fun leaving_full_space_while_the_light_changes_clears_it() = runTest {
        playing.value = false
        val job = applyAll()
        newCalls()
        playing.value = true
        advanceTimeBy(500)
        job.cancel()

        assertEquals(listOf("dim 0.645", "clear"), newCalls())
    }

    @Test
    fun a_room_that_cannot_be_dimmed_is_left_alone() = runTest {
        environment.broken += "dimmable room"
        playing.value = true
        val job = applyAll()
        assertEquals(listOf("dimmable room"), newCalls())

        playing.value = null
        assertEquals(listOf("room"), newCalls())
        job.cancel()
    }
}
