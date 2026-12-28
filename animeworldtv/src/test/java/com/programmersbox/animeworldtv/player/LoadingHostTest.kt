package com.programmersbox.animeworldtv.player

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeVideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvShell
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The real loader over a page of episodes with the side menu beside it, which is where Back and Left would open the menu.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class LoadingHostTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Answers when the test says so. */
    private object Hoshi : KmpApiService {
        var sources = Channel<List<KmpStorage>>(Channel.UNLIMITED)
        var streams = Channel<Result<KmpStorage>>(Channel.UNLIMITED)

        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
        /** Holds the thread of whatever is asked for, as a synchronous HTTP call does. Cancelling doesn't reach it. */
        @Volatile
        var blocked: CountDownLatch? = null

        /** Complete once [blocked] holds a thread. */
        @Volatile
        var holds = CountDownLatch(1)

        fun block() {
            holds = CountDownLatch(1)
            blocked = CountDownLatch(1)
        }

        private fun holdThread() {
            val latch = blocked ?: return
            holds.countDown()
            latch.await()
        }

        override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> {
            val answer = sources.receive()
            holdThread()
            return answer
        }

        override suspend fun resolve(storage: KmpStorage): KmpStorage {
            val answer = streams.receive()
            holdThread()
            return answer.getOrThrow()
        }
    }

    private val scope = MainScope()
    private val loader = EpisodeLoader(handoffScope = scope)
    private val actions = Navigation3Actions(TvHome)
    private val koin = koinApplication { modules(module { single<InAppNotifier> { DefaultInAppNotifier(scope) } }) }

    private val episodes = (1..3).map { KmpChapterModel("Part $it", "https://hoshi.example/lantern/$it", "", "", Hoshi) }
    private val show = KmpInfoModel("Lantern Road", "", "https://hoshi.example/lantern", "", episodes, emptyList(), emptyList(), Hoshi)

    private val subbed = stream("1080p", "Subbed")
    private val subbedSmall = stream("480p", "Subbed")
    private val dubbed = stream("1080p", "Dubbed")

    /** Every press of OK that reached the page. */
    private val chosen = mutableListOf<String>()
    private val opened = mutableListOf<KmpStorage>()

    /** The page's own panel is open for it. */
    private var held by mutableStateOf<KmpChapterModel?>(null)

    /** Holds the player back after the stream is ready. */
    private var openPlayer = CompletableDeferred(Unit)

    /** Holds the loader's thread at the step after the stream. */
    private var handOver = CountDownLatch(0)

    private var lastLoad: Job? = null

    private fun stream(quality: String?, server: String? = null) =
        KmpStorage(link = "https://videos.example/$server/$quality", quality = quality, server = server)

    // On IO, as Details does
    private fun load(episode: KmpChapterModel) = scope.launch(Dispatchers.IO) {
        loader.load(EpisodeAction.Play, episode, show, onResolved = {
            handOver.await()
            withContext(Dispatchers.Main) {
                openPlayer.await()
                opened += it
                actions.navigate(episodeVideoScreen(it, episode, show, null))
            }
        })
    }.also { lastLoad = it }

    /** Every failure that a download reported. */
    private val failures = mutableListOf<String?>()

    private fun download(episode: KmpChapterModel) = scope.launch(Dispatchers.IO) {
        loader.load(
            EpisodeAction.Download, episode, show,
            onResolved = { withContext(Dispatchers.Main) { opened += it } },
            onDownloadFailed = { _, error -> withContext(Dispatchers.Main) { failures += error?.message } },
        )
    }.also { lastLoad = it }

    @Composable
    private fun EpisodesPage() {
        val memory = rememberTvFocusMemory()
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = TvSizes.ContentStart, top = 60.dp).width(300.dp),
        ) {
            TvButton("All 3", onClick = { chosen += "All 3" }, modifier = Modifier.focusMemory(memory, "all"))
            episodes.forEach { episode ->
                TvRow(
                    title = episode.name,
                    onClick = {
                        chosen += episode.name
                        load(episode)
                    },
                    onHold = { held = episode },
                    modifier = Modifier.focusMemory(memory, episode.url),
                )
            }
        }
        RestoreFocus(memory, listOf("all") + episodes.map { it.url }, episodes.first().url)
        val play = TvPanelItem("play", "Play") { load(episodes[1]) }
        TvPanel(held != null, "Episode", null, listOf(play), onDismiss = { held = null })
    }

    private val pages = entryProvider<NavKey> {
        entry<TvHome> { EpisodesPage() }
        // As Details, without the side menu
        entry<Screen.AboutScreen>(metadata = FullScreenMetadata) { EpisodesPage() }
        entry<VideoScreen> {
            val memory = rememberTvFocusMemory()
            TvButton("Player", onClick = { chosen += "player" }, modifier = Modifier.focusMemory(memory, "player"))
            RestoreFocus(memory, listOf("player"), "player")
        }
    }

    init {
        Hoshi.sources = Channel(Channel.UNLIMITED)
        Hoshi.streams = Channel(Channel.UNLIMITED)
    }

    @After
    fun stop() {
        Hoshi.blocked?.countDown()
        Hoshi.blocked = null
        handOver.countDown()
        scope.cancel()
    }

    /** Opens the page and presses OK on the second episode. */
    private fun startLoading() {
        compose.setContent {
            KoinIsolatedContext(koin) { TvTheme { TvShell(actions, loader, pages) } }
        }
        compose.press(Key.DirectionDown)
        assertFocused("Part 2")
        compose.press(Key.DirectionCenter)
        waitForFocus("Cancel")
    }

    private fun answer(vararg sources: KmpStorage) {
        Hoshi.sources.trySend(sources.toList())
    }

    private fun resolve(stream: KmpStorage) {
        Hoshi.streams.trySend(Result.success(stream))
    }

    private fun fail(message: String = "HTTP 503") {
        Hoshi.streams.trySend(Result.failure(IllegalStateException(message)))
    }

    /** OK, once the loading screen or the panel listens to it. */
    private fun pressOk() {
        compose.mainClock.advanceTimeBy(500)
        compose.press(Key.DirectionCenter)
    }

    /** Sources answer on another thread. */
    private fun waitFor(matcher: SemanticsMatcher) =
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForFocus(text: String) = waitFor(isFocused() and hasText(text))
    private fun waitForStep(step: (EpisodeLoadStep?) -> Boolean) {
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            step(loader.state?.step)
        }
        compose.waitForIdle()
    }

    private fun waitForStepWithoutDrawing(step: (EpisodeLoadStep?) -> Boolean) = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        step(loader.state?.step)
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = control(text).assertIsFocused()
    private fun assertGone(text: String) = compose.onNodeWithText(text).assertDoesNotExist()

    private fun chooseServer() {
        answer(subbed, subbedSmall, dubbed)
        waitForFocus("1080p")
    }

    /** Until then a cancelled load ends at once, and nothing is blocked. */
    private fun waitUntilBlocked() = assertTrue(Hoshi.holds.await(5, TimeUnit.SECONDS))

    /** The page is back as it was, with nothing over it, and the remote works on it. */
    private fun assertBackOnThePage() {
        waitForStep { it == null }
        assertNothingOverThePage()
        assertFocused("Part 2")
        assertMenuClosed()
        assertEquals(listOf("Part 2"), chosen)
        compose.press(Key.DirectionDown)
        assertFocused("Part 3")
        compose.press(Key.DirectionUp)
    }

    private fun assertNothingOverThePage() {
        listOf("Cancel", "Back", "Try again", "Choose a stream").forEach(::assertGone)
    }

    private fun assertMenuClosed() = compose.onNode(hasText("Home") and isFocused()).assertDoesNotExist()

    @Test
    fun one_stream_goes_to_the_player_without_a_choice() {
        startLoading()
        answer(subbed)
        waitForStep { it is EpisodeLoadStep.Resolving }
        assertFocused("Cancel")
        assertGone("Choose a stream")
        compose.onAllNodes(hasText("Part 2")).assertCountEquals(2)

        resolve(subbed)
        waitForFocus("Player")

        assertEquals(listOf(subbed), opened)
        assertNothingOverThePage()
    }

    @Test
    fun the_loading_screen_stays_away_after_the_player_opened() {
        startLoading()
        answer(subbed)
        resolve(subbed)
        waitForFocus("Player")
        // Nobody called finishHandoff
        assertEquals(EpisodeLoadStep.OpeningPlayer, loader.state?.step)
        pressOk()
        assertEquals(listOf("Part 2", "player"), chosen)

        compose.pressBack()

        assertEquals(listOf<NavKey>(TvHome), actions.backStack.toList())
        assertEquals(EpisodeLoadStep.OpeningPlayer, loader.state?.step)
        assertNothingOverThePage()
        assertFocused("Part 2")
        compose.press(Key.DirectionDown)
        assertFocused("Part 3")
    }

    @Test
    fun the_loading_screen_stays_until_the_player_is_there() {
        openPlayer = CompletableDeferred()
        startLoading()
        answer(subbed)
        resolve(subbed)
        waitForStep { it == EpisodeLoadStep.OpeningPlayer }
        assertFocused("Cancel")
        pressArrows()
        assertFocused("Cancel")

        openPlayer.complete(Unit)

        waitForFocus("Player")
        assertNothingOverThePage()
    }

    @Test
    fun two_streams_ask_with_the_first_focused() {
        startLoading()
        chooseServer()

        compose.onNodeWithText("Play Part 2").assertExists()
        compose.onNodeWithText("Choose a stream").assertExists()
        compose.onNodeWithText("Subbed").assertExists()
        compose.onNodeWithText("Dubbed").assertExists()
        assertGone("Cancel")
        compose.press(Key.DirectionDown)
        assertFocused("480p")
        pressOk()

        waitForStep { it == EpisodeLoadStep.Resolving("480p") }
        assertGone("Choose a stream")
        assertFocused("Cancel")
        resolve(subbedSmall)
        waitForFocus("Player")
        assertNothingOverThePage()
    }

    @Test
    fun streams_without_a_quality_still_have_a_name() {
        startLoading()
        answer(stream(null).copy(subtitles = listOf(KmpSubtitle("https://videos.example/en.vtt", "English"))), stream(" "))
        waitForFocus("Stream 1")

        compose.onNodeWithText("With subtitles").assertExists()
        compose.onNodeWithText("Stream 2").assertExists()
    }

    @Test
    fun back_in_the_panel_cancels() {
        startLoading()
        chooseServer()

        compose.pressBack()

        assertBackOnThePage()
    }

    @Test
    fun back_while_loading_cancels_and_only_the_next_one_opens_the_menu() {
        startLoading()
        compose.pressBack()
        assertBackOnThePage()

        compose.pressBack()

        compose.onNode(hasText("Home") and isFocused()).assertExists()
    }

    @Test
    fun back_while_resolving_cancels() {
        startLoading()
        chooseServer()
        pressOk()
        waitForStep { it is EpisodeLoadStep.Resolving }

        compose.pressBack()

        assertBackOnThePage()
        assertEquals(emptyList<KmpStorage>(), opened)
    }

    @Test
    fun the_cancel_button_cancels() {
        startLoading()
        pressOk()
        assertBackOnThePage()
    }

    @Test
    fun a_failed_stream_can_be_tried_again() {
        startLoading()
        answer(subbed)
        fail()
        waitForFocus("Try again")

        compose.onNodeWithText("Couldn't load Part 2").assertExists()
        compose.onNodeWithText("HTTP 503").assertExists()
        assertGone("Other server")
        assertGone("Cancel")
        pressOk()

        waitForFocus("Cancel")
        resolve(subbed)
        waitForFocus("Player")
        assertNothingOverThePage()
    }

    @Test
    fun a_failed_stream_can_be_swapped_for_another_server() {
        startLoading()
        chooseServer()
        pressOk()
        fail()
        waitForFocus("Try again")
        compose.press(Key.DirectionRight)
        assertFocused("Other server")
        pressOk()

        waitForFocus("1080p")
        compose.onNodeWithText("Choose a stream").assertExists()
        assertGone("Try again")
        compose.press(Key.DirectionDown, times = 2)
        pressOk()
        resolve(dubbed)

        waitForFocus("Player")
        assertEquals(listOf(dubbed), opened)
        assertNothingOverThePage()
    }

    @Test
    fun back_after_a_failure_leaves() {
        startLoading()
        chooseServer()
        pressOk()
        fail()
        waitForFocus("Try again")

        compose.pressBack()

        assertBackOnThePage()
    }

    @Test
    fun an_episode_without_streams_says_so() {
        startLoading()
        answer()
        waitForFocus("Try again")

        compose.onNodeWithText("No sources found for Part 2").assertExists()
        assertGone("Other server")
        compose.press(Key.DirectionRight)
        assertFocused("Back")
        pressOk()

        assertBackOnThePage()
    }

    /** Would leave the page's row, or open the menu, if any got through. */
    private fun pressArrows() =
        listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight).forEach { compose.press(it) }

    @Test
    fun the_remote_never_reaches_the_page_underneath() {
        startLoading()
        pressArrows()
        assertFocused("Cancel")

        chooseServer()
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionUp)
        assertFocused1080pOfTheFirstServer()

        pressOk()
        waitForStep { it is EpisodeLoadStep.Resolving }
        pressArrows()
        assertFocused("Cancel")

        fail()
        waitForFocus("Try again")
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionLeft)
        assertFocused("Try again")

        compose.pressBack()
        assertBackOnThePage()
    }

    private fun assertFocused1080pOfTheFirstServer() {
        val focused = compose.onNode(isFocused() and hasText("1080p")).fetchSemanticsNode().boundsInRoot
        val other = compose.onNodeWithText("Dubbed").fetchSemanticsNode().boundsInRoot
        assert(focused.bottom < other.top)
    }

    @Test
    fun the_page_is_deaf_before_the_loading_screen_has_focus() {
        compose.setContent {
            KoinIsolatedContext(koin) { TvTheme { TvShell(actions, loader, pages) } }
        }
        compose.press(Key.DirectionDown)
        compose.mainClock.autoAdvance = false
        load(episodes[1])
        waitForStepWithoutDrawing { it == EpisodeLoadStep.FetchingSources }
        assertGone("Cancel")

        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown)

        compose.mainClock.autoAdvance = true
        waitForFocus("Cancel")
        assertEquals(emptyList<String>(), chosen)
        compose.pressBack()
        waitForStep { it == null }
        assertFocused("Part 2")
    }

    @Test
    fun a_load_from_a_panel_of_the_page_returns_to_the_row_that_opened_it() {
        startLoading()
        compose.pressBack()
        assertBackOnThePage()
        compose.hold(Key.DirectionCenter)
        assertFocused("Play")

        pressOk()
        waitForFocus("Cancel")
        assertGone("Episode")
        chooseServer()
        compose.pressBack()

        assertBackOnThePage()
    }

    /** Back while the source holds its thread. The page works at once, and nothing comes of the answer. */
    private fun assertCancelsWhileBlocked() {
        waitUntilBlocked()
        compose.pressBack()

        assertTrue(loader.state != null)
        assertNothingOverThePage()
        assertFocused("Part 2")
        compose.press(Key.DirectionDown)
        assertFocused("Part 3")
        compose.press(Key.DirectionUp)
        compose.pressBack()
        compose.onNode(hasText("Home") and isFocused()).assertExists()
        compose.press(Key.DirectionRight)
        assertFocused("Part 2")

        var shown = false
        compose.mainClock.autoAdvance = false
        Hoshi.blocked?.countDown()
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idle()
            shown = shown || compose.onAllNodes(hasText("Cancel") or hasText("Choose a stream")).fetchSemanticsNodes().isNotEmpty()
            loader.state == null
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertFalse(shown)
        assertNothingOverThePage()
        assertFocused("Part 2")
        assertEquals(emptyList<KmpStorage>(), opened)
        assertEquals(listOf<NavKey>(TvHome), actions.backStack.toList())

        Hoshi.blocked = null
        load(episodes[2])
        waitForFocus("Cancel")
        chooseServer()
        compose.pressBack()
        assertBackOnThePage()
    }

    @Test
    fun back_works_at_once_while_a_source_blocks_on_its_streams() {
        Hoshi.block()
        startLoading()
        answer(subbed, dubbed)
        assertCancelsWhileBlocked()
    }

    @Test
    fun back_works_at_once_while_a_source_blocks_on_the_stream() {
        startLoading()
        answer(subbed)
        waitForStep { it is EpisodeLoadStep.Resolving }
        Hoshi.block()
        resolve(subbed)
        assertCancelsWhileBlocked()
    }

    /** Cancels a load that its source holds, lets it end, and gets the next one to a step, all before the UI runs again. */
    private fun replaceBlockedLoad(next: () -> Unit, step: (EpisodeLoadStep?) -> Boolean) {
        Hoshi.block()
        startLoading()
        answer(subbed, dubbed)
        waitUntilBlocked()
        compose.pressBack()
        assertTrue(loader.state != null)
        assertNothingOverThePage()

        // Blocks the main thread, so nothing sees that there was no load in between
        Hoshi.blocked?.countDown()
        runBlocking { withTimeout(5_000) { lastLoad?.join() } }
        Hoshi.blocked = null
        load(episodes[2])
        next()
        runBlocking { withTimeout(5_000) { while (!step(loader.state?.step)) delay(5) } }
    }

    @Test
    fun a_server_choice_is_shown_when_it_comes_before_the_ui_saw_the_cancelled_load_end() {
        replaceBlockedLoad({ answer(subbed, dubbed) }) { it is EpisodeLoadStep.ChooseSource }

        waitForFocus("1080p")
        compose.onNodeWithText("Play Part 3").assertExists()
        compose.pressBack()
        assertBackOnThePage()
    }

    @Test
    fun a_failure_is_shown_when_it_comes_before_the_ui_saw_the_cancelled_load_end() {
        replaceBlockedLoad({ answer() }) { it is EpisodeLoadStep.Failed }

        waitForFocus("Try again")
        compose.pressBack()
        assertBackOnThePage()
    }

    @Test
    fun every_step_of_the_next_load_is_shown_after_a_cancel_that_took_effect_at_once() {
        openPlayer = CompletableDeferred()
        startLoading()
        answer(subbed)
        resolve(subbed)
        waitForStep { it == EpisodeLoadStep.OpeningPlayer }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitForStep { it == null }
        // Too late to stop this one
        openPlayer.complete(Unit)
        waitForFocus("Player")

        load(episodes[2])
        chooseServer()
        pressOk()
        fail()
        waitForFocus("Try again")
    }

    @Test
    fun a_later_step_of_a_cancelled_load_is_not_shown() {
        startLoading()
        answer(subbed)
        waitForStep { it is EpisodeLoadStep.Resolving }
        Hoshi.block()
        handOver = CountDownLatch(1)
        resolve(subbed)
        waitUntilBlocked()
        compose.pressBack()

        Hoshi.blocked?.countDown()
        waitForStep { it == EpisodeLoadStep.OpeningPlayer }
        assertNothingOverThePage()
        assertFocused("Part 2")

        handOver.countDown()
        waitForStep { it == null }
        assertEquals(emptyList<KmpStorage>(), opened)
        assertBackOnThePage()
    }

    /** Draws just enough for [text] to have focus, so that the 500 ms have only begun. */
    private fun drawUntilFocused(text: String) {
        compose.mainClock.autoAdvance = false
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun startLoadingAndStopAtTheFirstFrames() {
        compose.setContent {
            KoinIsolatedContext(koin) { TvTheme { TvShell(actions, loader, pages) } }
        }
        compose.press(Key.DirectionDown)
        compose.mainClock.autoAdvance = false
        compose.press(Key.DirectionCenter)
        drawUntilFocused("Cancel")
    }

    @Test
    fun a_double_ok_on_an_episode_keeps_loading() {
        startLoadingAndStopAtTheFirstFrames()
        compose.press(Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(300)
        assertEquals(EpisodeLoadStep.FetchingSources, loader.state?.step)
        assertFocused("Cancel")

        compose.mainClock.autoAdvance = true
        pressOk()
        assertBackOnThePage()
    }

    @Test
    fun a_held_second_ok_does_not_cancel() {
        startLoadingAndStopAtTheFirstFrames()
        // Repeats past the 500 ms
        compose.hold(Key.DirectionCenter)
        assertEquals(EpisodeLoadStep.FetchingSources, loader.state?.step)

        compose.mainClock.autoAdvance = true
        pressOk()
        assertBackOnThePage()
    }

    @Test
    fun back_cancels_at_once() {
        startLoadingAndStopAtTheFirstFrames()
        compose.pressBack()
        compose.mainClock.autoAdvance = true
        assertBackOnThePage()
    }

    @Test
    fun a_double_ok_does_not_choose_a_stream() {
        startLoading()
        answer(subbed, dubbed)
        drawUntilFocused("1080p")
        compose.press(Key.DirectionCenter)
        assertTrue(loader.state?.step is EpisodeLoadStep.ChooseSource)

        // The clock stays stopped: closing the panel takes longer than the time that the next screen ignores OK
        pressOk()
        waitForStepWithoutDrawing { it == EpisodeLoadStep.Resolving("1080p") }

        // Nor does the second press of that cancel what was chosen
        drawUntilFocused("Cancel")
        compose.press(Key.DirectionCenter)
        assertEquals(EpisodeLoadStep.Resolving("1080p"), loader.state?.step)
    }

    @Test
    fun ok_on_cancel_as_a_failure_appears_does_not_try_again() {
        startLoading()
        answer(subbed)
        fail()
        drawUntilFocused("Try again")
        compose.press(Key.DirectionCenter)
        assertTrue(loader.state?.step is EpisodeLoadStep.Failed)

        compose.mainClock.autoAdvance = true
        pressOk()
        waitForFocus("Cancel")
    }

    @Test
    fun a_load_that_replaces_a_cancelled_one_is_shown_and_goes_away() {
        startLoading()
        chooseServer()
        compose.pressBack()
        waitForStep { it == null }

        load(episodes[2])
        waitForFocus("Cancel")
        // On the page and on the loading screen
        compose.onAllNodes(hasText("Part 3")).assertCountEquals(2)
        assertGone("Choose a stream")

        compose.pressBack()
        assertBackOnThePage()
    }

    @Test
    fun a_load_that_starts_while_the_last_one_fades_out_gets_focus() {
        startLoading()
        compose.mainClock.autoAdvance = false
        compose.pressBack()
        waitForStepWithoutDrawing { it == null }
        compose.mainClock.advanceTimeBy(64)
        assertFocused("Part 2")
        compose.onNodeWithText("Cancel").assertExists()

        load(episodes[2])
        compose.mainClock.autoAdvance = true

        waitForFocus("Cancel")
        compose.pressBack()
        assertBackOnThePage()
    }

    @Test
    fun a_load_after_the_player_opened_is_shown_and_goes_away() {
        startLoading()
        answer(subbed)
        resolve(subbed)
        waitForFocus("Player")

        // As the player does
        compose.runOnIdle { loader.finishHandoff() }
        assertNull(loader.state)
        assertFocused("Player")
        load(episodes[2])
        waitForFocus("Cancel")

        answer(dubbed)
        resolve(dubbed)
        waitForStep { it == EpisodeLoadStep.OpeningPlayer }
        waitForFocus("Player")
        assertNothingOverThePage()
        assertEquals("https://hoshi.example/lantern/3", (actions.backStack.last() as VideoScreen).episodeUrl)
    }

    @Test
    fun the_saved_position_is_shown() {
        compose.activity.streamPositions().edit().putLong(episodes[1].url, 622_000).commit()
        startLoading()
        compose.onNodeWithText("Lantern Road").assertExists()
        compose.onNodeWithText("Resuming at 10:22").assertExists()
        compose.pressBack()
        waitForStep { it == null }

        load(episodes[2])
        waitForFocus("Cancel")

        compose.onNode(hasText("Resuming", substring = true)).assertDoesNotExist()
    }

    /** Opens the page and downloads the second episode, with the focus on the row of it. */
    private fun startDownload() {
        compose.setContent {
            KoinIsolatedContext(koin) { TvTheme { TvShell(actions, loader, pages) } }
        }
        compose.press(Key.DirectionDown)
        download(episodes[1])
        waitForStep { it == EpisodeLoadStep.FetchingSources }
    }

    // The loader forgets a download before it hands it over
    private fun waitForDownloadEnd() {
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            lastLoad?.isCompleted == true
        }
        compose.waitForIdle()
    }

    /** Focus was on [row], and the remote works there. */
    private fun assertPageIsUsable(row: String = "Part 2", next: String = "Part 3") {
        assertNothingOverThePage()
        assertFocused(row)
        compose.press(Key.DirectionDown)
        assertFocused(next)
        compose.press(Key.DirectionUp)
        assertFocused(row)
    }

    @Test
    fun a_download_with_one_stream_leaves_the_page_alone() {
        startDownload()
        assertPageIsUsable()

        answer(subbed)
        waitForStep { it is EpisodeLoadStep.Resolving }
        assertPageIsUsable()
        // Back is the page's too
        compose.pressBack()
        compose.onNode(hasText("Home") and isFocused()).assertExists()
        compose.press(Key.DirectionRight)

        resolve(subbed)
        waitForDownloadEnd()
        assertEquals(listOf(subbed), opened)
        assertPageIsUsable()
        assertEquals(listOf<NavKey>(TvHome), actions.backStack.toList())
    }

    @Test
    fun a_download_with_two_streams_asks_for_the_server() {
        startDownload()
        chooseServer()

        compose.onNodeWithText("Download Part 2").assertExists()
        compose.onNodeWithText("Choose a stream").assertExists()
        compose.press(Key.DirectionLeft)
        assertFocused1080pOfTheFirstServer()
        compose.press(Key.DirectionDown)
        assertFocused("480p")
        pressOk()

        waitForStep { it == EpisodeLoadStep.Resolving("480p") }
        assertPageIsUsable()
        resolve(subbedSmall)
        waitForDownloadEnd()
        assertEquals(listOf(subbedSmall), opened)
        assertEquals(emptyList<String>(), chosen)
        assertPageIsUsable()
    }

    // The page stays usable while the source answers, so a panel may be open on it by then
    @Test
    fun the_server_of_a_download_is_asked_over_a_panel_of_the_page() {
        startDownload()
        compose.hold(Key.DirectionCenter)
        assertFocused("Play")

        chooseServer()
        pressOk()
        waitForStep { it is EpisodeLoadStep.Resolving }
        assertFocused("Play")
        assertEquals(emptyList<String>(), chosen)

        compose.pressBack()
        assertPageIsUsable()
        resolve(subbed)
        waitForDownloadEnd()
        assertEquals(listOf(subbed), opened)
    }

    @Test
    fun back_in_the_panel_of_a_download_cancels_it() {
        startDownload()
        chooseServer()

        compose.pressBack()

        waitForDownloadEnd()
        assertPageIsUsable()
        assertMenuClosed()
        assertEquals(emptyList<KmpStorage>(), opened)
    }

    @Test
    fun a_download_that_fails_shows_no_loading_screen() {
        startDownload()
        answer(subbed)
        fail()

        waitForDownloadEnd()
        assertEquals(listOf<String?>("HTTP 503"), failures)
        assertPageIsUsable()
    }

    /** When the item with focus goes away, Android focuses the first one on the page by itself. That is "All 3" here. */
    @Test
    fun focus_returns_to_the_episode_on_a_page_without_the_menu() {
        actions.navigate(Screen.AboutScreen)
        startDownload()
        // In touch mode, where tests start, Android leaves the focus alone
        compose.runOnIdle { compose.activity.window.decorView.findFocus().requestFocusFromTouch() }
        chooseServer()
        compose.press(Key.DirectionDown)
        assertFocused("480p")
        compose.pressBack()
        waitForDownloadEnd()
        assertPageIsUsable()

        download(episodes[1])
        chooseServer()
        pressOk()
        waitForStep { it is EpisodeLoadStep.Resolving }
        assertPageIsUsable()
        resolve(subbed)
        waitForDownloadEnd()

        compose.press(Key.DirectionCenter)
        waitForFocus("Cancel")
        chooseServer()
        compose.pressBack()
        waitForStep { it == null }
        assertPageIsUsable()
    }
}
