package com.programmersbox.animeworldtv.player

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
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
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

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
        override suspend fun chapterInfo(chapterModel: KmpChapterModel) = sources.receive()
        override suspend fun resolve(storage: KmpStorage) = streams.receive().getOrThrow()
    }

    private val scope = MainScope()
    private val loader = EpisodeLoader(handoffScope = scope)
    private val actions = Navigation3Actions()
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

    private fun stream(quality: String?, server: String? = null) =
        KmpStorage(link = "https://videos.example/$server/$quality", quality = quality, server = server)

    private fun load(episode: KmpChapterModel) = scope.launch {
        loader.load(EpisodeAction.Play, episode, show, onResolved = {
            openPlayer.await()
            opened += it
            actions.navigate(episodeVideoScreen(it, episode, show, null))
        })
    }

    private val pages = entryProvider<NavKey> {
        entry<Screen.RecentScreen> {
            val memory = rememberTvFocusMemory()
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(start = TvSizes.ContentStart, top = 60.dp).width(300.dp),
            ) {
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
            RestoreFocus(memory, episodes.map { it.url }, episodes.first().url)
            val play = TvPanelItem("play", "Play") { load(episodes[1]) }
            TvPanel(held != null, "Episode", null, listOf(play), onDismiss = { held = null })
        }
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
    fun stop() = scope.cancel()

    /** Opens the page and presses OK on the second episode. */
    private fun startLoading() {
        compose.setContent {
            KoinIsolatedContext(koin) { TvTheme { TvShell(actions, loader, pages) } }
        }
        compose.press(Key.DirectionDown)
        assertFocused("Part 2")
        compose.press(Key.DirectionCenter)
        assertFocused("Cancel")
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

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = control(text).assertIsFocused()
    private fun assertGone(text: String) = compose.onNodeWithText(text).assertDoesNotExist()

    private fun chooseServer() {
        answer(subbed, subbedSmall, dubbed)
        waitForFocus("1080p")
    }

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

    private fun assertMenuClosed() = compose.onNode(hasText("Browse") and isFocused()).assertDoesNotExist()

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
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("Part 2", "player"), chosen)

        compose.pressBack()

        assertEquals(listOf<NavKey>(Screen.RecentScreen), actions.backStack.toList())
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
        compose.press(Key.DirectionCenter)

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

        compose.onNode(hasText("Browse") and isFocused()).assertExists()
    }

    @Test
    fun back_while_resolving_cancels() {
        startLoading()
        chooseServer()
        compose.press(Key.DirectionCenter)
        waitForStep { it is EpisodeLoadStep.Resolving }

        compose.pressBack()

        assertBackOnThePage()
        assertEquals(emptyList<KmpStorage>(), opened)
    }

    @Test
    fun the_cancel_button_cancels() {
        startLoading()
        compose.press(Key.DirectionCenter)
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
        compose.press(Key.DirectionCenter)

        waitForFocus("Cancel")
        resolve(subbed)
        waitForFocus("Player")
        assertNothingOverThePage()
    }

    @Test
    fun a_failed_stream_can_be_swapped_for_another_server() {
        startLoading()
        chooseServer()
        compose.press(Key.DirectionCenter)
        fail()
        waitForFocus("Try again")
        compose.press(Key.DirectionRight)
        assertFocused("Other server")
        compose.press(Key.DirectionCenter)

        waitForFocus("1080p")
        compose.onNodeWithText("Choose a stream").assertExists()
        assertGone("Try again")
        compose.press(Key.DirectionDown, times = 2)
        compose.press(Key.DirectionCenter)
        resolve(dubbed)

        waitForFocus("Player")
        assertEquals(listOf(dubbed), opened)
        assertNothingOverThePage()
    }

    @Test
    fun back_after_a_failure_leaves() {
        startLoading()
        chooseServer()
        compose.press(Key.DirectionCenter)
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
        compose.press(Key.DirectionCenter)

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

        compose.press(Key.DirectionCenter)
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
        compose.runOnUiThread { load(episodes[1]) }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(EpisodeLoadStep.FetchingSources, loader.state?.step)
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

        compose.press(Key.DirectionCenter)
        waitForFocus("Cancel")
        assertGone("Episode")
        chooseServer()
        compose.pressBack()

        assertBackOnThePage()
    }

    @Test
    fun a_quick_choice_brings_the_fading_loading_screen_back() {
        startLoading()
        compose.mainClock.autoAdvance = false
        answer(subbed, dubbed)
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            loader.state?.step is EpisodeLoadStep.ChooseSource
        }
        compose.mainClock.advanceTimeBy(112)
        compose.onNodeWithText("Cancel").assertExists()
        assertFocused1080pOfTheFirstServer()

        compose.press(Key.DirectionCenter)
        compose.mainClock.autoAdvance = true

        waitForStep { it == EpisodeLoadStep.Resolving("1080p") }
        assertFocused("Cancel")
        fail()
        waitForFocus("Try again")
        compose.pressBack()
        assertBackOnThePage()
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
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            loader.state == null
        }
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
}
