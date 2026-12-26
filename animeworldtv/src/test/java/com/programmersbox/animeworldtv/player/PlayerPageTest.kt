package com.programmersbox.animeworldtv.player

import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeVideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.episodeload.StreamKey
import com.programmersbox.anime.shared.hold
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvShell
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch

/** The player as a page above another one, opened by the real loader. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class PlayerPageTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** The streams of each episode. */
    private var qualities = listOf("1080p")

    /** While set, a stream is resolved only once this is open, and nothing can cancel that. */
    private var gate: CountDownLatch? = null

    /** What the last loads asked for: the server of the episode before, or a choice. */
    private val sameServer = CopyOnWriteArrayList<Boolean>()

    private val hoshi = object : KmpApiService {
        override suspend fun resolve(storage: KmpStorage) = storage.also { gate?.await() }
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
        override suspend fun chapterInfo(chapterModel: KmpChapterModel) =
            qualities.map { KmpStorage(link = "https://cdn.example/${chapterModel.name}-$it.mp4", quality = it) }
    }

    private val scope = MainScope()
    private val loader = EpisodeLoader(handoffScope = scope)
    private val actions = Navigation3Actions()
    private val holder = StorageHolder()
    private val notifier = DefaultInAppNotifier(scope)
    private val koin = koinApplication { modules(module { single<InAppNotifier> { notifier } }) }

    private val episodes = (1..3).map { KmpChapterModel("Part $it", "https://hoshi.example/lantern/$it", "", "", hoshi) }
    private val show = KmpInfoModel("Lantern Road", "", "https://hoshi.example/lantern", "", episodes.reversed(), emptyList(), emptyList(), hoshi)

    /** One for each page that was opened. */
    private val players = mutableListOf<TestPlayer>()
    private var failure: String? = null
    private val viewModels = mutableListOf<TvPlayerViewModel>()

    /** The episodes that the player wanted to load. */
    private val asked = CopyOnWriteArrayList<String>()

    @Before
    fun loadPreferences() {
        otakuDataStore = object : DataStore<Preferences> {
            override val data = flowOf(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = error("unused")
        }
    }

    @After
    fun stop() = scope.cancel()

    private suspend fun load(episode: KmpChapterModel, preferredStream: StreamKey? = null) =
        loader.load(EpisodeAction.Play, episode, show, onResolved = {
            withContext(Dispatchers.Main) {
                holder.hold(it, episode, show)
                if (actions.backStack.last() is VideoScreen) actions.popBackStack()
                actions.navigate(episodeVideoScreen(it, episode, show, null))
            }
        }, preferredStream = preferredStream)

    private val pages = entryProvider<NavKey> {
        entry<Screen.RecentScreen> {
            val memory = rememberTvFocusMemory()
            TvButton("Play", onClick = { scope.launch { load(episodes[0]) } }, modifier = Modifier.focusMemory(memory, "play"))
            RestoreFocus(memory, listOf("play"), "play")
        }
        entry<VideoScreen>(metadata = FullScreenMetadata) { key ->
            val context = compose.activity.applicationContext
            val viewModel = viewModel {
                TvPlayerViewModel(
                    key, context, holder, InMemorySubtitleSettingsRepository(), idleReadMarker(context), testFavorites(context),
                    testContinueWatchingLog(context),
                ) {
                    TestPlayer().also { it.failure = failure }.also { players += it }.asExoPlayer()
                }.also { viewModels += it }
            }
            PlayerScreen(key, viewModel, loader, loadEpisode = { episode, _, fromSameServer ->
                asked += episode.name
                sameServer += fromSameServer
                load(episode, if (fromSameServer) loader.playedStream else null)
            })
        }
    }

    private var onScreen by mutableStateOf(true)

    private fun show() {
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNavActions provides actions) {
                    TvTheme { if (onScreen) TvShell(actions, loader, pages) }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun open() {
        show()
        compose.onNodeWithText("Play").assertIsFocused()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasContentDescription("Pause"))
    }

    private fun waitFor(matcher: SemanticsMatcher) =
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    /** For while the clock is stopped. Nothing else tells Compose about changes then. */
    private fun frame() {
        compose.runOnUiThread { Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeByFrame()
    }

    private fun saved(episode: Int = 1) = compose.activity.streamPositions().getLong(episodes[episode - 1].url, -1)

    private fun assertBackOnTheFirstPage() {
        compose.waitForIdle()
        assertEquals(listOf<NavKey>(Screen.RecentScreen), actions.backStack.toList())
        compose.onNode(isFocused() and hasText("Play")).assertExists()
        compose.onNodeWithContentDescription("Video").assertDoesNotExist()
    }

    @Test
    fun the_loader_is_free_once_the_player_is_drawn() {
        open()

        assertNull(loader.state)
        compose.onNodeWithText("Lantern Road").assertExists()
    }

    @Test
    fun the_loader_is_free_when_the_player_closes_before_it_was_drawn() {
        show()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { scope.launch { load(episodes[0]) } }
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            loader.state?.step == EpisodeLoadStep.OpeningPlayer && actions.backStack.last() is VideoScreen
        }
        // Only one, because the second one after this ends the hand-off
        frame()
        assertEquals(1, viewModels.size)
        assertEquals(EpisodeLoadStep.OpeningPlayer, loader.state?.step)

        onScreen = false
        frame()

        assertNull(loader.state)
    }

    @Test
    fun back_twice_fast_doesnt_wait_for_the_player_to_fade_out() {
        open()
        compose.pressBack()
        compose.mainClock.autoAdvance = false
        compose.pressBack()
        repeat(3) { frame() }
        compose.onNodeWithContentDescription("Video").assertExists()

        compose.pressBack()
        compose.mainClock.autoAdvance = true

        // The first page's own Back
        compose.waitForIdle()
        compose.onNode(isFocused() and hasText("Browse")).assertExists()
    }

    @Test
    fun back_saves_and_returns_to_the_page_below() {
        open()
        players[0].positionMs = 90_000
        compose.pressBack()
        assertEquals(2, actions.backStack.size)

        compose.pressBack()

        assertBackOnTheFirstPage()
        assertEquals(90_000L, saved())
        assertEquals(1, players[0].calls.count { it == "release" })
        assertNull(holder.storageModel)
    }

    @Test
    fun the_end_goes_back_and_starts_over_next_time() {
        open()
        players[0].positionMs = 600_000

        compose.runOnIdle { players[0].changeTo(Player.STATE_ENDED) }

        assertBackOnTheFirstPage()
        assertEquals(0L, saved())
        assertEquals(1, players[0].calls.count { it == "release" })
    }

    /** The end comes while the key is down. */
    private fun holdPastTheEnd(key: Key) {
        compose.onNode(isRoot()).performKeyInput {
            keyDown(key)
            advanceEventTime(1_000)
        }
        compose.runOnUiThread { players[0].changeTo(Player.STATE_ENDED) }
        compose.waitForIdle()
    }

    // Its repeats would go on in the page below
    @Test
    fun the_end_waits_until_a_held_key_is_released() {
        open()
        holdPastTheEnd(Key.DirectionRight)
        compose.onNode(isRoot()).performKeyInput { advanceEventTime(3_000) }
        compose.waitForIdle()
        assertEquals(2, actions.backStack.size)

        compose.onNode(isRoot()).performKeyInput { keyUp(Key.DirectionRight) }

        assertBackOnTheFirstPage()
        assertEquals(0L, saved())
    }

    // Another window has the remote by then
    @Test
    fun the_end_doesnt_wait_forever_for_a_key_up_that_never_comes() {
        open()
        holdPastTheEnd(Key.DirectionRight)
        assertEquals(2, actions.backStack.size)

        compose.mainClock.advanceTimeBy(1_100)

        assertBackOnTheFirstPage()
        assertEquals(1, players[0].calls.count { it == "release" })
    }

    @Test
    fun stop_in_a_panel_goes_back() {
        open()
        compose.press(Key.DirectionRight, times = 5)
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        compose.onNode(isFocused() and hasText("1×")).assertExists()

        compose.press(Key.MediaStop)

        assertBackOnTheFirstPage()
    }

    // The panel may get the key-up instead
    @Test
    fun the_key_that_opened_a_panel_doesnt_delay_the_end() {
        open()
        compose.pressBack()
        compose.onNode(isRoot()).performKeyInput { keyDown(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithText("Playing").assertExists()

        compose.runOnUiThread { players[0].changeTo(Player.STATE_ENDED) }

        assertBackOnTheFirstPage()
    }

    @Test
    fun an_error_says_so_and_goes_back() {
        open()
        players[0].positionMs = 90_000

        compose.runOnIdle { players[0].fail("no route to host") }

        assertBackOnTheFirstPage()
        assertEquals(listOf("Playback failed" to "no route to host"), notifier.banners.value.map { it.title to it.subtitle })
        assertEquals(90_000L, saved())
    }

    @Test
    fun an_error_before_the_page_listens_is_not_missed() {
        failure = "bad link"
        show()
        compose.press(Key.DirectionCenter)
        compose.waitUntil(5_000) { notifier.banners.value.isNotEmpty() }

        assertBackOnTheFirstPage()
        assertEquals(listOf<String?>("bad link"), notifier.banners.value.map { it.subtitle })
    }

    @Test
    fun home_pauses_and_saves_and_coming_back_stays_paused() {
        open()
        players[0].positionMs = 90_000
        // This one waits when Home is pressed
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 2)

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)

        assertEquals(false, players[0].playWhenReady)
        assertEquals(110_000L, saved())
        assertEquals(0, players[0].calls.count { it == "release" })

        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertEquals(false, players[0].playWhenReady)
        compose.press(Key.MediaPlay)
        assertEquals(true, players[0].playWhenReady)
    }

    @Test
    fun leaving_saves_the_target_of_a_jump_that_waits() {
        open()
        players[0].positionMs = 90_000
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 2)

        compose.press(Key.MediaStop)

        assertBackOnTheFirstPage()
        assertEquals(110_000L, saved())
    }

    @Test
    fun a_switch_saves_the_target_of_a_jump_that_waits() {
        open()
        players[0].positionMs = 90_000
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 2)
        assertEquals(listOf(100_000L), players[0].seeks)

        compose.runOnUiThread { viewModels[0].prepareToSwitch() }

        assertEquals(110_000L, saved())
        // Cancelled: it goes on from there
        compose.press(Key.MediaPlay)
        assertEquals(true, players[0].isPlaying)
        assertEquals(110_000L, players[0].positionMs)
    }

    @Test
    fun the_end_wins_over_a_jump_that_waits() {
        open()
        players[0].positionMs = 90_000
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 2)

        compose.runOnUiThread { players[0].changeTo(Player.STATE_ENDED) }

        assertBackOnTheFirstPage()
        assertEquals(0L, saved())
    }

    @Test
    fun the_next_episode_takes_the_place_of_this_one() {
        open()
        players[0].positionMs = 90_000

        compose.runOnUiThread {
            viewModels[0].prepareToSwitch()
            scope.launch { load(episodes[1]) }
        }
        waitFor(hasText("Part 2"))
        compose.waitUntil(5_000) { "release" in players[0].calls }
        compose.waitForIdle()

        assertEquals(2, actions.backStack.size)
        assertEquals(90_000L, saved(1))
        assertEquals(1, players[0].calls.count { it == "release" })
        assertEquals(true, players[1].isPlaying)
        assertSame(episodes[1], holder.nowPlaying?.episode)
        assertNull(loader.state)
        compose.onNodeWithContentDescription("Pause").assertIsFocused()
    }

    /** Opens the panel with the servers of the episode that plays. */
    private fun openServers() {
        qualities = listOf("1080p", "720p")
        compose.press(Key.DirectionRight, times = 5)
        compose.onNodeWithContentDescription("Picture and speed").assertIsFocused()
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown, times = 2)
        compose.onNode(isFocused() and hasText("Server")).assertExists()
        compose.press(Key.DirectionCenter)
        // The row that was just pressed names the stream too
        waitFor(isFocused() and hasText("1080p") and !hasText("Server"))
    }

    @Test
    fun another_server_goes_on_where_this_one_was() {
        open()
        players[0].positionMs = 90_000
        openServers()
        assertEquals(false, players[0].playWhenReady)
        assertEquals(90_000L, saved())

        // The panel ignores a quick second OK
        compose.mainClock.advanceTimeBy(500)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        compose.waitUntil(5_000) {
            // Tells Compose about the new page
            compose.waitForIdle()
            "release" in players[0].calls
        }
        waitFor(isFocused() and hasContentDescription("Pause"))

        assertEquals(2, actions.backStack.size)
        assertEquals("https://cdn.example/Part 1-720p.mp4", (actions.backStack.last() as VideoScreen).showPath)
        assertEquals(90_000L, players[1].positionMs)
        assertNull(loader.state)
    }

    @Test
    fun a_cancelled_switch_leaves_the_player_ready_to_go_on() {
        open()
        players[0].positionMs = 90_000
        openServers()

        compose.pressBack()
        compose.waitUntil(5_000) { loader.state == null }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Picture and speed").assertIsFocused()
        assertEquals(2, actions.backStack.size)
        compose.press(Key.DirectionLeft, times = 5)
        compose.onNodeWithContentDescription("Play").assertIsFocused()
        compose.press(Key.DirectionCenter)
        assertEquals(true, players[0].isPlaying)
        assertEquals(90_000L, players[0].positionMs)
    }

    // The loader refuses it, and says so in a banner
    @Test
    fun an_episode_that_cannot_load_yet_doesnt_stop_this_one() {
        open()
        val answer = CountDownLatch(1).also { gate = it }
        try {
            compose.pressBack()
            repeat(2) { attempt ->
                compose.press(Key.DirectionDown)
                compose.press(Key.DirectionUp)
                compose.onNode(isFocused() and hasText("Part 2")).assertExists()
                compose.press(Key.DirectionCenter)
                compose.waitUntil(5_000) { asked.size == attempt + 1 }
                if (attempt == 0) {
                    waitFor(isFocused() and hasText("Cancel"))
                    compose.waitUntil(5_000) { loader.state?.step is EpisodeLoadStep.Resolving }
                    compose.pressBack()
                    assertNotNull(loader.state)
                    compose.press(Key.MediaPlay)
                    compose.pressBack()
                }
                compose.waitForIdle()
            }

            assertEquals(true, players[0].isPlaying)
            assertEquals(1, players[0].calls.count { it == "stop" })
            compose.onNodeWithContentDescription("Video").assertIsFocused()
        } finally {
            answer.countDown()
        }
    }

    // Nothing was focused but the video, so there is no button to go back to
    @Test
    fun a_failed_switch_that_began_without_the_bars_ends_on_play() {
        open()
        players[0].positionMs = 90_000
        compose.pressBack()
        qualities = emptyList()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionUp)
        compose.onNode(isFocused() and hasText("Part 2")).assertExists()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Try again"))

        compose.pressBack()
        compose.waitUntil(5_000) { loader.state == null }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Play").assertIsFocused()
        compose.press(Key.DirectionCenter)
        assertEquals(true, players[0].isPlaying)
        assertEquals(90_000L, players[0].positionMs)
    }

    /** Waits for the page of episode [number] and until its keys work. */
    private fun waitForPage(number: Int) {
        compose.waitUntil(5_000) {
            // Tells Compose about the new page
            compose.waitForIdle()
            (actions.backStack.last() as? VideoScreen)?.episodeName == "Part $number" && loader.state == null
        }
        waitFor(isFocused() and hasContentDescription("Pause"))
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    private fun assertPlays(number: Int) {
        waitForPage(number)
        assertEquals(2, actions.backStack.size)
        assertEquals(true, players.last().isPlaying)
    }

    /** Opens the player and waits until its keys work. */
    private fun openReady() {
        open()
        waitForPage(1)
    }

    @Test
    fun next_and_previous_play_the_neighbors() {
        openReady()
        players[0].positionMs = 90_000
        compose.press(Key.MediaNext)
        assertPlays(2)
        assertEquals(90_000L, saved(1))
        assertEquals(1, players[0].calls.count { it == "stop" })

        compose.press(Key.DirectionLeft, times = 2)
        compose.onNodeWithContentDescription("Previous episode").assertIsFocused()
        compose.press(Key.DirectionCenter)
        assertPlays(1)

        assertEquals(listOf("Part 2", "Part 1"), asked)
        assertEquals(listOf(true, true), sameServer)
    }

    @Test
    fun the_first_and_last_episode_have_one_neighbor() {
        openReady()
        compose.onNodeWithContentDescription("Previous episode").assertDoesNotExist()
        compose.press(Key.MediaPrevious)
        assertEquals(true, players[0].isPlaying)

        compose.press(Key.MediaNext)
        assertPlays(2)
        compose.press(Key.MediaNext)
        assertPlays(3)
        compose.onNodeWithContentDescription("Next episode").assertDoesNotExist()
        compose.press(Key.MediaNext)
        assertEquals(true, players[2].isPlaying)

        assertEquals(listOf("Part 2", "Part 3"), asked)
    }

    @Test
    fun next_keeps_the_server_that_was_chosen() {
        openReady()
        openServers()
        compose.mainClock.advanceTimeBy(500)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            players.size == 2
        }
        waitForPage(1)
        assertEquals(listOf(false), sameServer)

        compose.press(Key.MediaNext)

        assertPlays(2)
        assertEquals("https://cdn.example/Part 2-720p.mp4", (actions.backStack.last() as VideoScreen).showPath)
    }

    /** Presses [key] twice before the UI gets a turn. */
    private fun pressTwiceAtOnce(key: Int) {
        compose.runOnUiThread {
            repeat(2) {
                compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            }
        }
    }

    @Test
    fun two_quick_presses_of_next_load_one_episode() {
        openReady()
        pressTwiceAtOnce(KeyEvent.KEYCODE_MEDIA_NEXT)
        assertPlays(2)

        compose.press(Key.DirectionRight, times = 3)
        compose.onNodeWithContentDescription("Next episode").assertIsFocused()
        pressTwiceAtOnce(KeyEvent.KEYCODE_DPAD_CENTER)
        assertPlays(3)

        assertEquals(listOf("Part 2", "Part 3"), asked)
    }

    @Test
    fun a_cancelled_next_returns_to_its_button_and_can_be_pressed_again() {
        openReady()
        qualities = listOf("720p", "480p")
        compose.press(Key.DirectionRight, times = 3)
        repeat(2) {
            compose.onNodeWithContentDescription("Next episode").assertIsFocused()
            compose.press(Key.DirectionCenter)
            waitFor(isFocused() and hasText("720p"))
            compose.pressBack()
            compose.waitUntil(5_000) { loader.state == null }
            compose.waitForIdle()
        }

        compose.onNodeWithContentDescription("Next episode").assertIsFocused()
        assertEquals(listOf("Part 2", "Part 2"), asked)
        assertEquals(2, actions.backStack.size)
    }

    @Test
    fun next_works_in_a_panel() {
        openReady()
        compose.press(Key.DirectionRight, times = 5)
        compose.press(Key.DirectionCenter)
        compose.onNode(isFocused() and hasText("Picture size")).assertExists()

        compose.press(Key.MediaNext)

        assertPlays(2)
        compose.onNodeWithText("Picture size").assertDoesNotExist()
    }

    // The loader refuses it, and says so in a banner
    @Test
    fun next_while_a_cancelled_load_still_blocks_leaves_the_video_playing() {
        openReady()
        val answer = CountDownLatch(1).also { gate = it }
        try {
            compose.press(Key.MediaNext)
            waitFor(isFocused() and hasText("Cancel"))
            compose.waitUntil(5_000) { loader.state?.step is EpisodeLoadStep.Resolving }
            compose.pressBack()
            assertNotNull(loader.state)
            compose.press(Key.MediaPlay)

            compose.press(Key.MediaNext)
            compose.waitUntil(5_000) { asked.size == 2 }
            compose.waitForIdle()

            assertEquals(true, players[0].isPlaying)
            assertEquals(1, players[0].calls.count { it == "stop" })
        } finally {
            answer.countDown()
        }
    }
}
