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
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeVideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoadDecision
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.episodeload.StreamKey
import com.programmersbox.anime.shared.hold
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.link.PlayerRemote
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvShell
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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

/** Longer than a change of focus or the card's way out takes. */
private const val REACTION_MILLIS = 300L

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
    private val actions = Navigation3Actions(TvHome)
    private val holder = StorageHolder()
    private val notifier = DefaultInAppNotifier(scope)
    private val koin = koinApplication { modules(module { single<InAppNotifier> { notifier }; single { DataStoreHandling() } }) }

    private val episodes = (1..3).map { KmpChapterModel("Part $it", "https://hoshi.example/lantern/$it", "", "", hoshi) }
    private val show = KmpInfoModel("Lantern Road", "", "https://hoshi.example/lantern", "", episodes.reversed(), emptyList(), emptyList(), hoshi)

    /** One for each page that was opened. */
    private val players = mutableListOf<TestPlayer>()
    private var failure: String? = null
    private var live = false
    private val viewModels = mutableListOf<TvPlayerViewModel>()

    /** The episodes that the player wanted to load. */
    private val asked = CopyOnWriteArrayList<String>()

    @Before
    fun loadPreferences() {
        otakuDataStore = TestPreferences()
    }

    private fun turnAutoplayOff() = runBlocking { DataStoreHandling().autoplayNextEpisode.set(false) }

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

    /** Runs right before the page of the player is composed for the first time. */
    private var beforePage = {}

    private val pages = entryProvider<NavKey> {
        entry<TvHome> {
            val memory = rememberTvFocusMemory()
            TvButton("Play", onClick = { scope.launch { load(episodes[0]) } }, modifier = Modifier.focusMemory(memory, "play"))
            RestoreFocus(memory, listOf("play"), "play")
        }
        entry<VideoScreen>(metadata = FullScreenMetadata) { key ->
            val context = compose.activity.applicationContext
            val viewModel = viewModel {
                beforePage()
                TvPlayerViewModel(
                    key, context, holder, InMemorySubtitleSettingsRepository(), idleReadMarker(context), testFavorites(context),
                    testContinueWatchingLog(context), PlayerRemote(context), testUpscaling(),
                ) {
                    TestPlayer(live = live).also { it.failure = failure }.also { players += it }.asExoPlayer()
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
        assertEquals(listOf<NavKey>(TvHome), actions.backStack.toList())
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
    fun there_are_no_bars_until_the_style_is_known() {
        runBlocking { videoPlayerStyle.set(PlayerStyle.Floating) }
        val stored = otakuDataStore
        val read = CompletableDeferred<Unit>()
        // Not before, because the loader reads settings too
        beforePage = {
            otakuDataStore = object : DataStore<Preferences> by stored {
                override val data = flow {
                    read.await()
                    emitAll(stored.data)
                }
            }
        }
        show()
        compose.press(Key.DirectionCenter)
        waitFor(hasContentDescription("Video"))
        compose.runUntil { loader.state == null }
        compose.onNodeWithContentDescription("Episodes").assertDoesNotExist()
        compose.onNodeWithText("Lantern Road").assertDoesNotExist()

        read.complete(Unit)
        waitFor(isFocused() and hasContentDescription("Pause"))
        // In a dock
        assertEquals(TvSizes.SafeX + 24.dp, compose.onNodeWithContentDescription("Episodes").getBoundsInRoot().left)
    }

    @Test
    fun another_style_from_sync_or_the_phone_changes_only_the_bars() {
        runBlocking { videoPlayerStyle.set(PlayerStyle.Floating) }
        open()
        players[0].positionMs = 90_000
        fun left() = compose.onNodeWithContentDescription("Episodes").getBoundsInRoot().left
        val floating = left()
        compose.press(Key.DirectionRight)
        val calls = players[0].calls.toList()

        runBlocking { videoPlayerStyle.set(PlayerStyle.Theater) }
        compose.runUntil { left() < floating }

        compose.onNodeWithContentDescription("Forward 10 seconds").assertIsFocused()
        assertEquals(1, players.size)
        assertEquals(90_000L, players[0].positionMs)
        assertEquals(calls, players[0].calls)
        assertEquals(2, actions.backStack.size)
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
        // Only two, because the second one after this ends the hand-off
        frame()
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
        compose.onNode(isFocused() and hasText("Home")).assertExists()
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
        turnAutoplayOff()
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
        turnAutoplayOff()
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
        turnAutoplayOff()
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
        turnAutoplayOff()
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
        compose.runUntil { notifier.banners.value.isNotEmpty() }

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
        turnAutoplayOff()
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
        compose.runUntil { "release" in players[0].calls }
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

    /** Opens the choice of a server while this episode is near its end. */
    private fun openServersNearTheEnd() {
        turnAutoplayOff()
        open()
        players[0].positionMs = 575_000
        openServers()
        assertEquals(575_000L, saved())
    }

    @Test
    fun another_server_goes_on_where_this_one_was_near_the_end_too() {
        openServersNearTheEnd()
        // Home and back while it asks
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertEquals(575_000L, saved())
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()

        compose.mainClock.advanceTimeBy(500)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            "release" in players[0].calls
        }

        assertEquals(575_000L, players[1].positionMs)
        assertEquals(575_000L, saved())
    }

    private fun cancelServers() {
        compose.pressBack()
        compose.runUntil { loader.state == null }
        compose.waitForIdle()
    }

    @Test
    fun back_after_a_cancelled_server_near_the_end_starts_over_next_time() {
        openServersNearTheEnd()
        cancelServers()

        compose.press(Key.MediaStop)

        assertBackOnTheFirstPage()
        assertEquals(0L, saved())
    }

    @Test
    fun home_after_a_cancelled_server_near_the_end_starts_over_next_time() {
        openServersNearTheEnd()
        cancelServers()

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)

        assertEquals(0L, saved())
    }

    @Test
    fun a_cancelled_switch_leaves_the_player_ready_to_go_on() {
        open()
        players[0].positionMs = 90_000
        openServers()

        compose.pressBack()
        compose.runUntil { loader.state == null }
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
                compose.runUntil { asked.size == attempt + 1 }
                if (attempt == 0) {
                    waitFor(isFocused() and hasText("Cancel"))
                    compose.runUntil { loader.state?.step is EpisodeLoadStep.Resolving }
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
        compose.runUntil { loader.state == null }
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
            // The loader ends on its own thread, and the page may be there before
            (actions.backStack.last() as? VideoScreen)?.episodeName == "Part $number" && !loader.isBusy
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

    // Its state is gone, but the loader refuses the next episode until the last one has opened
    @Test
    fun next_does_not_stop_the_video_while_the_loader_is_busy_without_showing_it() {
        openReady()
        val opens = CompletableDeferred<Unit>()
        scope.launch { loader.load(EpisodeAction.Play, episodes[2], show, onResolved = { opens.await() }) }
        compose.runUntil { loader.state?.step == EpisodeLoadStep.OpeningPlayer }
        compose.runOnIdle { loader.decide(EpisodeLoadDecision.Cancel) }
        assertNull(loader.state)

        compose.press(Key.MediaNext)

        compose.runUntil { asked.size == 1 }
        assertEquals(true, players[0].isPlaying)
        assertEquals(0, players[0].calls.count { it == "stop" })
        opens.complete(Unit)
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
            compose.runUntil { loader.state == null }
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
            compose.runUntil { loader.state?.step is EpisodeLoadStep.Resolving }
            compose.pressBack()
            assertNotNull(loader.state)
            compose.press(Key.MediaPlay)

            compose.press(Key.MediaNext)
            compose.runUntil { asked.size == 2 }
            compose.waitForIdle()

            assertEquals(true, players[0].isPlaying)
            assertEquals(1, players[0].calls.count { it == "stop" })
        } finally {
            answer.countDown()
        }
    }

    // Up next

    /** Lets the video of the last page go on to [positionMs], which the player notices within a second. */
    private fun playTo(positionMs: Long) {
        compose.runOnUiThread { players.last().positionMs = positionMs }
        pass(1_000)
    }

    private fun end() {
        compose.runOnUiThread { players.last().changeTo(Player.STATE_ENDED) }
        pass(REACTION_MILLIS)
    }

    /** Lets only this much time pass. Otherwise the test would wait for the countdown, like for every other animation. */
    private fun pass(millis: Long) {
        compose.mainClock.autoAdvance = false
        compose.passTime(millis)
    }

    /** Presses [key] and gives the page time to react. */
    private fun pressInTime(key: Key) {
        compose.press(key)
        pass(REACTION_MILLIS)
    }

    private fun backInTime() {
        compose.pressBack()
        pass(REACTION_MILLIS)
    }

    /** For when nothing counts down anymore. */
    private fun letTimePass() {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun assertCard() = compose.onNode(isFocused() and hasText("Play now")).assertExists()

    private fun assertNoCard() {
        compose.onNodeWithText("Up next").assertDoesNotExist()
        compose.onNodeWithText("Play now").assertDoesNotExist()
    }

    /** Opens the first episode in its last 30 seconds. */
    private fun openWithCard() {
        openReady()
        playTo(570_000)
        assertCard()
    }

    @Test
    fun it_plays_the_next_episode_after_ten_seconds() {
        openReady()
        playTo(569_000)
        assertNoCard()
        playTo(570_000)
        assertCard()
        compose.onNodeWithText("Up next").assertExists()
        compose.onNodeWithText("Part 2").assertExists()
        compose.onNodeWithContentDescription("Pause").assertDoesNotExist()

        pass(8_000)
        assertEquals(emptyList<String>(), asked)
        pass(2_100)

        letTimePass()
        assertPlays(2)
        assertEquals(listOf("Part 2"), asked)
        assertEquals(listOf(true), sameServer)
        assertNoCard()
    }

    @Test
    fun stay_cancels_for_this_episode() {
        openWithCard()
        pressInTime(Key.DirectionRight)
        compose.onNode(isFocused() and hasText("Stay")).assertExists()
        pressInTime(Key.DirectionCenter)
        assertNoCard()
        compose.onNodeWithContentDescription("Video").assertIsFocused()
        assertEquals(true, players[0].isPlaying)

        playTo(300_000)
        playTo(580_000)
        pass(20_000)
        assertNoCard()

        end()
        letTimePass()
        assertBackOnTheFirstPage()
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun back_is_the_same_as_stay() {
        openWithCard()

        backInTime()

        assertNoCard()
        compose.onNodeWithContentDescription("Video").assertIsFocused()
        pass(20_000)
        assertNoCard()
        assertEquals(2, actions.backStack.size)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun stay_at_the_end_goes_back() {
        openReady()
        end()
        pass(1_000)
        assertCard()

        backInTime()

        letTimePass()
        assertBackOnTheFirstPage()
        assertEquals(0L, saved())
    }

    @Test
    fun play_now_does_not_wait() {
        openWithCard()

        pressTwiceAtOnce(KeyEvent.KEYCODE_DPAD_CENTER)

        letTimePass()
        assertPlays(2)
        assertEquals(listOf("Part 2"), asked)
    }

    @Test
    fun seeking_back_starts_over() {
        openWithCard()
        pass(5_000)
        compose.onNodeWithText("10").assertDoesNotExist()

        pressInTime(Key.MediaRewind)
        assertNoCard()
        compose.onNodeWithContentDescription("Video").assertIsFocused()

        playTo(575_000)
        assertCard()
        pass(8_000)
        assertEquals(emptyList<String>(), asked)
        pass(2_100)
        letTimePass()
        assertPlays(2)
    }

    @Test
    fun the_countdown_waits_while_paused() {
        openWithCard()
        pressInTime(Key.MediaPause)
        pass(60_000)
        assertCard()
        assertEquals(emptyList<String>(), asked)

        pressInTime(Key.MediaPlay)
        pass(10_100)
        letTimePass()
        assertPlays(2)
    }

    @Test
    fun the_countdown_waits_in_the_background() {
        openWithCard()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        pass(60_000)
        assertEquals(emptyList<String>(), asked)

        // Coming back stays paused
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        pass(60_000)
        assertEquals(emptyList<String>(), asked)

        pressInTime(Key.MediaPlay)
        pass(10_100)
        letTimePass()
        assertPlays(2)
    }

    @Test
    fun after_the_end_the_countdown_waits_only_in_the_background() {
        openWithCard()
        end()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        pass(60_000)
        assertEquals(emptyList<String>(), asked)

        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        pass(10_100)
        letTimePass()
        assertPlays(2)
    }

    @Test
    fun the_countdown_goes_on_while_it_loads() {
        openWithCard()
        compose.runOnUiThread { players[0].changeTo(Player.STATE_BUFFERING) }
        pass(10_100)
        letTimePass()
        assertPlays(2)
    }

    @Test
    fun the_end_does_not_cut_it_short() {
        openWithCard()
        pass(2_000)
        end()
        pass(6_000)
        assertCard()
        assertEquals(2, actions.backStack.size)
        assertEquals(emptyList<String>(), asked)

        pass(2_100)
        letTimePass()
        assertPlays(2)
        assertEquals(0L, saved(1))
    }

    @Test
    fun a_held_key_does_not_press_it() {
        openReady()
        backInTime()
        players[0].positionMs = 550_000
        compose.onNode(isRoot()).performKeyInput {
            keyDown(Key.DirectionRight)
            advanceEventTime(3_000)
        }
        pass(100)
        assertNoCard()
        compose.onNodeWithContentDescription("Video").assertIsFocused()

        compose.onNode(isRoot()).performKeyInput { keyUp(Key.DirectionRight) }
        // The jump settles first
        pass(400)
        compose.onNodeWithText("Up next").assertExists()

        pressInTime(Key.DirectionCenter)
        assertCard()
        assertEquals(emptyList<String>(), asked)
        pass(500)
        pressInTime(Key.DirectionCenter)
        letTimePass()
        assertPlays(2)
    }

    @Test
    fun a_jump_to_the_end_shows_it_once_it_is_done() {
        openReady()
        players[0].positionMs = 595_000
        compose.mainClock.autoAdvance = false
        compose.press(Key.MediaFastForward)
        assertNoCard()
        assertEquals(emptyList<Long>(), players[0].seeks)

        pass(400)

        assertEquals(listOf(599_000L), players[0].seeks)
        assertCard()
    }

    // It would take the timeline away from the user
    @Test
    fun it_does_not_come_up_while_paused() {
        openReady()
        pressInTime(Key.MediaPause)
        playTo(570_000)
        assertNoCard()

        pressInTime(Key.MediaPlay)
        pass(100)
        assertCard()
    }

    @Test
    fun stay_while_paused_brings_the_bars_back() {
        openWithCard()
        pressInTime(Key.MediaPause)

        backInTime()

        assertNoCard()
        compose.onNodeWithContentDescription("Play").assertIsFocused()
    }

    @Test
    fun no_card_after_the_last_episode() {
        openReady()
        pressInTime(Key.MediaNext)
        letTimePass()
        assertPlays(2)
        pressInTime(Key.MediaNext)
        letTimePass()
        assertPlays(3)
        playTo(580_000)
        assertNoCard()

        end()
        letTimePass()
        assertBackOnTheFirstPage()
    }

    @Test
    fun no_card_in_a_live_stream() {
        live = true
        openReady()
        playTo(580_000)
        assertNoCard()

        end()
        letTimePass()
        assertBackOnTheFirstPage()
    }

    @Test
    fun no_card_with_autoplay_off() {
        turnAutoplayOff()
        openReady()
        playTo(580_000)
        pass(20_000)

        assertNoCard()
        assertEquals(emptyList<String>(), asked)
    }

    // As sync or the Settings page does it, while the player is there
    @Test
    fun autoplay_off_means_off() {
        openWithCard()
        turnAutoplayOff()
        pass(20_000)

        assertNoCard()
        assertEquals(emptyList<String>(), asked)

        end()
        letTimePass()
        assertBackOnTheFirstPage()
    }

    @Test
    fun the_finished_episode_starts_over() {
        openWithCard()
        pressInTime(Key.DirectionCenter)
        letTimePass()
        assertPlays(2)
        compose.runUntil { "release" in players[0].calls }

        assertEquals(0L, saved(1))
    }

    @Test
    fun next_with_the_card_up_starts_this_one_over_too() {
        openWithCard()
        pressInTime(Key.MediaNext)
        letTimePass()
        assertPlays(2)
        compose.runUntil { "release" in players[0].calls }

        assertEquals(0L, saved(1))
    }

    @Test
    fun a_cancelled_load_returns_to_the_stopped_video_without_a_second_countdown() {
        openWithCard()
        qualities = listOf("720p", "480p")
        pass(10_100)
        letTimePass()
        waitFor(isFocused() and hasText("720p"))
        assertEquals(0L, saved())

        backInTime()
        compose.runUntil { loader.state == null }
        pass(60_000)

        assertNoCard()
        compose.onNodeWithContentDescription("Play").assertIsFocused()
        assertEquals(listOf("Part 2"), asked)
        assertEquals(2, actions.backStack.size)

        pressInTime(Key.DirectionCenter)
        assertEquals(true, players[0].isPlaying)
        pass(20_000)
        assertNoCard()
        pressInTime(Key.MediaStop)
        letTimePass()
        assertBackOnTheFirstPage()
        assertEquals(0L, saved())
    }

    /** Leaves the loader busy with a load that was cancelled, with the video playing again. */
    private fun blockTheLoader(): CountDownLatch {
        val answer = CountDownLatch(1).also { gate = it }
        pressInTime(Key.MediaNext)
        letTimePass()
        waitFor(isFocused() and hasText("Cancel"))
        compose.runUntil { loader.state?.step is EpisodeLoadStep.Resolving }
        backInTime()
        assertNotNull(loader.state)
        pressInTime(Key.MediaPlay)
        return answer
    }

    @Test
    fun a_refused_load_is_not_tried_again() {
        openReady()
        val answer = blockTheLoader()
        try {
            playTo(570_000)
            assertCard()
            pass(10_100)
            compose.runUntil { asked.size == 2 }
            pass(60_000)

            assertNoCard()
            assertEquals(2, asked.size)
            assertEquals(true, players[0].isPlaying)
        } finally {
            answer.countDown()
        }
    }

    // As after any load that fails
    @Test
    fun a_refused_load_after_the_end_leaves_the_page_open() {
        openReady()
        val answer = blockTheLoader()
        try {
            end()
            pass(500)
            assertCard()
            pass(10_100)
            compose.runUntil { asked.size == 2 }
            pass(5_000)

            assertNoCard()
            assertEquals(2, actions.backStack.size)
            compose.onNodeWithContentDescription("Play").assertIsFocused()
        } finally {
            answer.countDown()
        }
    }

    /** Cancels the choice of a stream that is open. The card must not have come up under it. */
    private fun cancelLoadWithoutCard() {
        repeat(10) {
            pass(80)
            assertNoCard()
        }
        letTimePass()
        waitFor(isFocused() and hasText("720p"))
        compose.pressBack()
        compose.runUntil { loader.state == null }
        pass(2_000)
        assertNoCard()
        compose.onNode(isFocused()).assertExists()
    }

    /** The load that was cancelled hasn't used up the offer. */
    private fun assertCardOncePlaying() {
        pressInTime(Key.MediaPlay)
        pass(500)
        assertCard()
        assertEquals(1, asked.size)
    }

    @Test
    fun no_card_over_a_load_that_was_chosen_in_a_panel() {
        openReady()
        qualities = listOf("720p", "480p")
        compose.pressBack()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionUp)
        compose.onNode(isFocused() and hasText("Part 2")).assertExists()
        playTo(570_000)

        compose.press(Key.DirectionCenter)

        cancelLoadWithoutCard()
        assertCardOncePlaying()
    }

    @Test
    fun no_card_over_a_load_that_began_after_the_end_in_a_panel() {
        openReady()
        qualities = listOf("720p", "480p")
        compose.pressBack()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionUp)
        playTo(600_000)
        end()

        compose.press(Key.DirectionCenter)

        cancelLoadWithoutCard()
        assertEquals(2, actions.backStack.size)
        pressInTime(Key.MediaStop)
        letTimePass()
        assertBackOnTheFirstPage()
        assertEquals(0L, saved())
    }

    @Test
    fun no_card_over_a_load_that_began_while_a_jump_settled() {
        openReady()
        qualities = listOf("720p", "480p")
        players[0].positionMs = 565_000
        compose.mainClock.autoAdvance = false
        compose.press(Key.MediaFastForward)
        compose.passTime(80)
        assertNoCard()

        compose.press(Key.MediaNext)

        cancelLoadWithoutCard()
        assertCardOncePlaying()
    }
}
