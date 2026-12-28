package com.programmersbox.animeworldtv.setup

import android.app.Application
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvFrontTest {

    private val navigation = Navigation3Actions(TvHome)

    // All that can go on has done so when a call of the test returns
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val activity = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }
    private val video = VideoScreen("https://videos.example/1.mp4", "Part 1", true, "")

    @After
    fun stop() = scope.cancel()

    private fun front(patience: Duration = Duration.INFINITE) =
        TvFront(navigation, EpisodeLoader(), patience).also { it.follow(activity.lifecycle) }

    private fun change(block: () -> Unit) {
        block()
        Snapshot.sendApplyNotifications()
    }

    private fun assertTrueSoon(prompt: Deferred<Boolean>) = assertTrue(runBlocking { withTimeout(10.seconds) { prompt.await() } })

    // Android's settings and its prompts open as a panel at the side, so the activity below is only paused
    @Test
    fun no_prompt_over_a_panel_of_android() {
        val front = front()
        activity.lifecycle.currentState = Lifecycle.State.STARTED
        val prompt = scope.async { front.awaitPrompt() }
        assertFalse(prompt.isCompleted)
        activity.lifecycle.currentState = Lifecycle.State.RESUMED
        assertTrueSoon(prompt)
    }

    // First the app comes back, and then a video starts in it
    @Test
    fun a_video_that_starts_while_the_app_is_away() {
        val front = front()
        activity.lifecycle.currentState = Lifecycle.State.CREATED
        val prompt = scope.async { front.awaitPrompt() }
        change { navigation.navigate(video) }
        activity.lifecycle.currentState = Lifecycle.State.RESUMED
        assertFalse(prompt.isCompleted)
        change { navigation.popBackStack() }
        assertTrueSoon(prompt)
    }

    @Test
    fun an_app_that_stays_away() {
        val front = front(patience = 1.milliseconds)
        activity.lifecycle.currentState = Lifecycle.State.CREATED
        assertFalse(runBlocking { withTimeout(10.seconds) { front.awaitPrompt() } })
        // Nor may a video hold it up then
        change { navigation.navigate(video) }
        assertFalse(runBlocking { withTimeout(10.seconds) { front.awaitPrompt() } })
    }

    @Test
    fun it_is_free_only_in_front_and_without_a_video() {
        val front = front()
        assertFalse(front.isFree)
        activity.lifecycle.currentState = Lifecycle.State.RESUMED
        assertTrue(front.isFree)
        change { navigation.navigate(video) }
        assertFalse(front.isFree)
        change { navigation.popBackStack() }
        activity.lifecycle.currentState = Lifecycle.State.STARTED
        assertFalse(front.isFree)
    }

    // The server of the link asks on its own threads
    @Test
    fun another_thread_may_ask_while_pages_come_and_go() {
        val front = front()
        activity.lifecycle.currentState = Lifecycle.State.RESUMED
        val asking = scope.async(Dispatchers.Default) { while (isActive) front.isFree }
        repeat(100_000) {
            navigation.navigate(video)
            navigation.popBackStack()
        }
        asking.cancel()
        runBlocking { asking.join() }
        // Not what it may have failed with
        assertTrue(asking.getCompletionExceptionOrNull().toString(), asking.getCompletionExceptionOrNull() is CancellationException)
    }

    @Test
    fun a_video_in_front_can_take_as_long_as_it_wants() {
        val front = front(patience = 1.milliseconds)
        activity.lifecycle.currentState = Lifecycle.State.RESUMED
        change { navigation.navigate(video) }
        val prompt = scope.async { front.awaitPrompt() }
        // Far longer than its patience
        val away = TvFront(navigation, EpisodeLoader(), patience = 1.milliseconds)
        runBlocking { withTimeout(10.seconds) { repeat(20) { away.awaitPrompt() } } }
        assertFalse(prompt.isCompleted)
        change { navigation.popBackStack() }
        assertTrueSoon(prompt)
    }
}
