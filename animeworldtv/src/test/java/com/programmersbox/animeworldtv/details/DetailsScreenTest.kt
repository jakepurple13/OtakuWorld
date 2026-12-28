package com.programmersbox.animeworldtv.details

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.link.readQrCode
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.titles.TestLists
import com.programmersbox.animeworldtv.titles.noListFit
import com.programmersbox.animeworldtv.ui.TvColors
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.contrast
import com.programmersbox.animeworldtv.ui.everyLook
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.domain.aitext.AiEngineInfo
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.presentation.details.OtherSourceRow
import com.programmersbox.kmpuiviews.presentation.details.OtherSourceStatus
import com.programmersbox.kmpuiviews.presentation.components.QrCodeInfo
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class DetailsScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private object Hoshi : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
        override val displayName = "Hoshi Stream"
    }

    private val item = KmpItemModel("Lantern Road", "", "https://hoshi.example/lantern", "", Hoshi)

    /** The show with [count] episodes, the newest first, as a source lists them. */
    private fun show(count: Int) = info((count downTo 1).map { episode(it) })

    private fun episode(n: Int, name: String = "Part $n") = KmpChapterModel(name, url(n), "$n Dec", "", Hoshi)
    private fun url(n: Int) = "https://hoshi.example/lantern/$n"
    private fun watched(episodes: IntRange) = episodes.mapTo(mutableSetOf(), ::url)

    private fun info(episodes: List<KmpChapterModel>) = KmpInfoModel(
        title = item.title,
        description = "",
        url = item.url,
        imageUrl = "",
        chapters = episodes,
        genres = listOf("Drama", "Mystery"),
        alternativeNames = emptyList(),
        source = Hoshi,
    )

    private var ui by mutableStateOf(DetailsUi(item))
    private var onScreen by mutableStateOf(true)

    /** Every action, in order. */
    private val calls = mutableListOf<String>()

    private val actions = DetailsActions(
        play = { calls += "play ${it.name}" },
        toggleFavorite = { calls += "favorite" },
        markAs = { episode, watched -> calls += "mark ${episode.name} $watched" },
        markAllWatched = { episodes -> calls += "mark all ${episodes.joinToString { it.name }}" },
        refresh = { calls += "refresh" },
        searchOtherSources = { calls += "search" },
        open = { calls += "open ${it.title}" },
        findInOtherSources = { calls += "find" },
        translate = { calls += "translate" },
        saveNote = { text ->
            calls += "note $text"
            ui = ui.copy(note = text.ifEmpty { null })
        },
        setBookmark = { episode, bookmarked ->
            calls += "bookmark ${episode.name} $bookmarked"
            ui = ui.copy(bookmarks = if (bookmarked) ui.bookmarks + episode.url else ui.bookmarks - episode.url)
        },
        setUpdatesOff = { off ->
            calls += "updates off $off"
            ui = ui.copy(updatesOff = off)
        },
        toggleMood = { mood -> ui = ui.copy(moods = if (mood in ui.moods) ui.moods - mood else ui.moods + mood) },
        createMood = { mood -> ui = ui.copy(moods = ui.moods + mood, ownMoods = ui.ownMoods + mood) },
        download = { calls += "download ${it.name}" },
        cancelDownload = { calls += "cancel ${it.name}" },
        playDownload = { calls += "play file ${it.name}" },
        deleteDownload = { calls += "delete file ${it.name}" },
        setIncognito = { on ->
            calls += "incognito $on"
            ui = ui.copy(incognito = if (on) TitleIncognito.Title else TitleIncognito.No)
        },
        summarize = {
            calls += "summarize"
            ui = ui.copy(summary = AiTextState.Loading)
        },
        stopSummary = {
            calls += "stop summary"
            ui = ui.copy(summary = AiTextState.Idle)
        },
        suggestMoods = {
            calls += "suggest moods"
            ui = ui.copy(canSuggestMoods = false, suggestingMoods = true)
        },
        stopMoods = { calls += "stop moods" },
    )

    private var colors by mutableStateOf(TvColors)
    private val lists by lazy { TestLists(compose.activity) }

    private fun start(state: DetailsUi) {
        ui = state
        val koin = koinApplication { modules(module { single { lists.repository }; single { noListFit() } }) }
        compose.setContent {
            KoinIsolatedContext(koin) {
                val pages = rememberSaveableStateHolder()
                TvTheme(colors) { if (onScreen) pages.SaveableStateProvider("details") { DetailsContent(ui, actions) } }
            }
        }
    }

    private fun update(state: DetailsUi) {
        ui = state
        compose.waitForIdle()
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = control(text).assertIsFocused()
    private fun icon(description: String) = compose.onNode(hasContentDescription(description) and hasClickAction())
    private fun assertMoreFocused() = icon("More").assertIsFocused()

    /** From Play, over Favorite. */
    private fun goToTheEpisodes() = compose.press(Key.DirectionRight, times = 2)

    /** From Play, over the round buttons below it. */
    private fun goToIcon(description: String) {
        compose.press(Key.DirectionDown)
        repeat(5) {
            if (compose.onAllNodes(isFocused() and hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty()) return
            compose.press(Key.DirectionRight)
        }
        icon(description).assertIsFocused()
    }

    /** Goes down in the open panel. */
    private fun goDownTo(text: String) {
        repeat(40) {
            if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()) return
            compose.press(Key.DirectionDown)
        }
        assertFocused(text)
    }

    /** Types it in the open text panel and presses its button. */
    private fun write(text: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(text)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
    }

    private val rows = SemanticsMatcher("is an episode") { node ->
        SemanticsActions.OnClick in node.config &&
            node.config.getOrNull(SemanticsProperties.Text)?.first()?.text?.startsWith("Part ") == true
    }

    @Test
    fun play_button_is_focused_and_names_the_episode() {
        start(DetailsUi(item, show(3)))
        assertFocused("Play episode 1")

        update(ui.copy(watched = watched(1..1), positions = mapOf(url(3) to 90_000)))
        assertFocused("Resume episode 3")
        compose.press(Key.DirectionCenter)

        assertEquals(listOf("play Part 3"), calls)
    }

    @Test
    fun something_has_focus_before_the_details_load() {
        start(DetailsUi(item))
        assertFocused("Loading episodes")
        compose.onNodeWithText("Lantern Road").assertExists()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        assertEquals(emptyList<String>(), calls)

        update(ui.copy(info = show(3)))

        assertFocused("Play episode 1")
    }

    @Test
    fun the_list_follows_the_episode_to_resume() {
        start(DetailsUi(item, show(50)))
        control("1–24").assertIsSelected()

        update(ui.copy(watched = watched(1..30)))
        control("25–48").assertIsSelected()
        control("Part 31").assertIsDisplayed()

        goToTheEpisodes()
        assertFocused("Part 31")
        compose.press(Key.DirectionDown)

        // Also when the user has been in the list
        update(ui.copy(watched = watched(1..48)))
        assertFocused("Play episode 49")
        control("49–50").assertIsSelected()
        goToTheEpisodes()
        assertFocused("Part 49")
    }

    @Test
    fun right_goes_to_the_episode_to_resume() {
        start(DetailsUi(item, show(24), watched = watched(1..11)))
        compose.press(Key.DirectionRight)
        assertFocused("Favorite")

        compose.press(Key.DirectionRight)
        assertFocused("Part 12")
        compose.press(Key.DirectionLeft)
        assertFocused("Favorite")
        goToIcon("More")
        compose.press(Key.DirectionRight)
        assertFocused("Part 12")
        compose.press(Key.DirectionLeft)
        assertFocused("Favorite")

        // Far away from it, in both directions
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionDown, times = 11)
        assertFocused("Part 1")
        control("Part 12").assertDoesNotExist()
        compose.press(Key.DirectionLeft)
        assertMoreFocused()
        compose.press(Key.DirectionRight)
        assertFocused("Part 12")
        control("Part 12").assertIsDisplayed()

        compose.press(Key.DirectionUp, times = 12)
        assertFocused("Part 24")
        compose.press(Key.DirectionLeft)
        assertMoreFocused()
        compose.press(Key.DirectionRight)
        assertFocused("Part 12")
        control("Part 12").assertIsDisplayed()
    }

    @Test
    fun a_chosen_range_stays_until_the_episode_to_resume_changes() {
        start(DetailsUi(item, show(50), watched = watched(1..30)))
        goToTheEpisodes()
        compose.press(Key.DirectionUp, times = 18)
        assertFocused("25–48")
        compose.press(Key.DirectionRight)
        assertFocused("1–24")

        compose.press(Key.DirectionCenter)
        assertFocused("1–24")
        control("1–24").assertIsSelected()
        control("25–48").assertIsNotSelected()
        compose.press(Key.DirectionDown)
        assertFocused("Part 24")
        compose.press(Key.DirectionDown, times = 9)
        compose.press(Key.DirectionLeft)
        assertMoreFocused()
        comeBack()
        assertMoreFocused()
        control("1–24").assertIsSelected()
        compose.press(Key.DirectionRight)
        assertFocused("Part 24")
        compose.press(Key.DirectionLeft)

        comeBack(ui.copy(watched = watched(1..31)))
        control("25–48").assertIsSelected()
        control("Part 32").assertIsDisplayed()
        compose.press(Key.DirectionRight)
        assertFocused("Part 32")
    }

    @Test
    fun left_from_the_first_range_goes_back_to_the_button() {
        start(DetailsUi(item, show(50), watched = watched(1..47)))
        goToTheEpisodes()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionLeft)
        assertFocused("49–50")
        compose.press(Key.DirectionLeft)

        assertMoreFocused()
    }

    @Test
    fun up_and_down_stay_in_their_column() {
        start(DetailsUi(item, show(2)))
        compose.press(Key.DirectionUp)
        assertFocused("Play episode 1")
        compose.press(Key.DirectionDown, times = 2)
        icon("Add to list").assertIsFocused()
        compose.press(Key.DirectionUp)
        assertFocused("Play episode 1")

        goToTheEpisodes()
        assertFocused("Part 1")
        compose.press(Key.DirectionDown)
        assertFocused("Part 1")
    }

    @Test
    fun opens_on_the_range_that_holds_the_resume_target() {
        start(DetailsUi(item, show(50), watched = watched(1..30)))

        control("25–48").assertIsSelected()
        control("49–50").assertIsNotSelected()
        control("Part 31").assertIsDisplayed()
    }

    @Test
    fun a_short_show_has_one_range() {
        start(DetailsUi(item, show(12)))

        control("All 12").assertIsSelected()
        compose.onNodeWithText("Hoshi Stream, 12 episodes").assertExists()
        compose.onNodeWithText("Drama, Mystery").assertExists()
    }

    @Test
    fun the_order_can_be_reversed() {
        start(DetailsUi(item, show(3)))
        fun order() = (1..3).sortedBy { control("Part $it").getBoundsInRoot().top }
        assertEquals(listOf(3, 2, 1), order())
        goToTheEpisodes()
        compose.press(Key.DirectionUp, times = 3)
        compose.press(Key.DirectionRight)
        assertFocused("Newest")

        compose.press(Key.DirectionCenter)

        assertFocused("Oldest")
        assertEquals(listOf(1, 2, 3), order())
    }

    @Test
    fun duplicate_episode_urls_do_not_crash() {
        start(DetailsUi(item, info(listOf(episode(2), episode(1, "Part 1 again"), episode(1)))))
        goToTheEpisodes()
        assertFocused("Part 1")
        compose.press(Key.DirectionUp)
        assertFocused("Part 1 again")

        compose.press(Key.DirectionCenter)

        assertEquals(listOf("play Part 1 again"), calls)
    }

    @Test
    fun a_thousand_episodes_show_only_one_range() {
        start(DetailsUi(item, show(1_000), watched = watched(1..500)))
        control("505–528").assertDoesNotExist()
        control("481–504").assertIsSelected()
        assertTrue(compose.onAllNodes(rows).fetchSemanticsNodes().size <= 24)
        goToTheEpisodes()
        assertFocused("Part 501")
        compose.press(Key.DirectionUp, times = 4)
        assertFocused("481–504")

        // Choosing a range doesn't move the chips
        compose.press(Key.DirectionRight, times = 5)
        fun chosen() = control("361–384").getBoundsInRoot().left
        val before = chosen()
        compose.press(Key.DirectionCenter)
        control("361–384").assertIsSelected()
        assertEquals(before, chosen())
        compose.press(Key.DirectionRight, times = 15)

        assertFocused("1–24")
        control("1–24").assertIsDisplayed()
        control("481–504").assertDoesNotExist()
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown, times = 40)
        assertFocused("Part 1")
        compose.onAllNodes(hasText("Part 25")).assertCountEquals(0)
    }

    @Test
    fun rows_show_what_was_watched() {
        start(DetailsUi(item, show(3), watched = watched(1..1), positions = mapOf(url(2) to 725_000)))

        control("Watched, 1 Dec").assertExists()
        control("Stopped at 12:05, 2 Dec").assertExists()
        control("3 Dec").assertExists()
    }

    @Test
    fun hold_ok_on_an_episode() {
        start(DetailsUi(item, show(3), watched = watched(1..1)))
        goToTheEpisodes()
        compose.hold(Key.DirectionCenter)
        assertFocused("Play")
        compose.press(Key.DirectionDown)
        assertFocused("Mark as watched")
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Mark all before as watched")
        compose.press(Key.DirectionCenter)
        assertFocused("Part 2")

        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("mark all Part 1", "mark Part 2 true", "play Part 2"), calls)

        // Nothing is before the first episode
        compose.press(Key.DirectionDown)
        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionDown, times = 4)
        assertFocused("Download")
        compose.press(Key.DirectionUp)
        assertFocused("Bookmark")
        compose.press(Key.DirectionUp)
        assertFocused("Mark as not watched")
        compose.press(Key.DirectionCenter)
        assertEquals("mark Part 1 false", calls.last())
    }

    @Test
    fun favorite_says_what_it_is() {
        start(DetailsUi(item, show(3)))
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("favorite"), calls)

        update(ui.copy(favorite = true))

        assertFocused("In favorites")
    }

    @Test
    fun error_shows_other_sources() {
        start(DetailsUi(item))
        update(ui.copy(failed = true))
        compose.onNodeWithText("Couldn't load from Hoshi Stream").assertExists()
        assertFocused("Try again")
        compose.press(Key.DirectionRight)
        assertFocused("Search other sources")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("search"), calls)

        val found = OtherSourceRow("kitsune", "Kitsune TV", OtherSourceStatus.Found, listOf(item.copy(title = "Lantern Road (TV)")))
        val searching = OtherSourceRow("tanuki", "Tanuki", OtherSourceStatus.Searching)
        update(ui.copy(otherSources = listOf(searching)))
        assertFocused("Try again")
        compose.onNodeWithText("Searching other sources…").assertExists()
        update(ui.copy(otherSources = listOf(found, searching.copy(status = OtherSourceStatus.NoMatch))))
        compose.onNodeWithText("Found on other sources").assertExists()

        compose.press(Key.DirectionRight)
        compose.onNode(isFocused() and hasText("Kitsune TV") and hasText("Lantern Road (TV)")).assertExists()
        compose.press(Key.DirectionLeft)
        assertFocused("Try again")
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("search", "open Lantern Road (TV)"), calls)
    }

    @Test
    fun other_sources_without_the_title_say_so() {
        val row = OtherSourceRow("tanuki", "Tanuki", OtherSourceStatus.NoMatch)
        start(DetailsUi(item, failed = true, otherSources = listOf(row)))

        compose.onNodeWithText("No other source has this title").assertExists()
        compose.press(Key.DirectionRight)
        assertFocused("Try again")
    }

    @Test
    fun trying_again_ends_on_play() {
        start(DetailsUi(item, failed = true))
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("refresh"), calls)
        update(ui.copy(refreshing = true))
        assertFocused("Trying again…")

        update(DetailsUi(item, show(3)))

        assertFocused("Play episode 1")
    }

    @Test
    fun a_show_without_episodes_offers_a_refresh() {
        start(DetailsUi(item))
        update(ui.copy(info = show(0)))
        compose.onNodeWithText("No episodes yet").assertExists()
        assertFocused("Refresh from source")
        compose.press(Key.DirectionLeft)
        assertMoreFocused()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)

        assertEquals(listOf("refresh"), calls)
    }

    private val longText = (1..60).joinToString("\n") { "Sentence number $it of the story." }

    @Test
    fun more_shows_the_full_description() {
        start(DetailsUi(item, show(3), description = longText))
        val shown = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(longText).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(shown)
        assertEquals(4, shown.single().lineCount)
        assertTrue(shown.single().hasVisualOverflow)

        goToIcon("More")
        compose.press(Key.DirectionCenter)
        assertFocused("Read description")
        compose.press(Key.DirectionCenter)
        val text = compose.onNode(hasText(longText) and isFocused())
        fun scrolled() = text.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(scrolled().maxValue() > 0)
        compose.press(Key.DirectionDown, times = 30)
        assertEquals(scrolled().maxValue(), scrolled().value())
        compose.press(Key.DirectionUp, times = 30)
        assertEquals(0f, scrolled().value())

        compose.pressBack()
        assertMoreFocused()
    }

    @Test
    fun more_refreshes_and_marks_everything() {
        start(DetailsUi(item, show(2)))
        goToIcon("More")
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        assertFocused("Refresh from source")
        compose.press(Key.DirectionCenter)
        update(ui.copy(refreshing = true))
        compose.onNodeWithText("Refreshing from Hoshi Stream…").assertExists()
        assertMoreFocused()

        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown, times = 3)
        assertFocused("Mark all as watched")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("refresh", "mark all Part 1, Part 2"), calls)
    }

    /** Leaves the page as opening the player does, and returns to it once [state] is what is known. */
    private fun comeBack(state: DetailsUi = ui) {
        onScreen = false
        compose.waitForIdle()
        ui = state
        onScreen = true
        compose.waitForIdle()
    }

    @Test
    fun coming_back_with_nothing_changed_keeps_the_row_and_the_scroll_position() {
        start(DetailsUi(item, show(50), watched = watched(1..45)))
        goToTheEpisodes()
        compose.press(Key.DirectionDown, times = 16)
        // Away from the edge, or focus itself would scroll
        compose.press(Key.DirectionUp, times = 2)
        assertFocused("Part 32")
        val before = control("Part 32").getBoundsInRoot()

        comeBack()

        assertFocused("Part 32")
        assertEquals(before, control("Part 32").getBoundsInRoot())
    }

    @Test
    fun coming_back_shows_the_next_episode_in_the_next_range() {
        start(DetailsUi(item, show(50), watched = watched(1..23)))
        assertFocused("Play episode 24")

        comeBack(ui.copy(watched = watched(1..24)))

        assertFocused("Play episode 25")
        control("25–48").assertIsSelected()
        control("Part 25").assertIsDisplayed()
        goToTheEpisodes()
        assertFocused("Part 25")
    }

    @Test
    fun coming_back_from_the_last_row_of_a_range_shows_the_next_range() {
        start(DetailsUi(item, show(50), watched = watched(1..23)))
        goToTheEpisodes()
        assertFocused("Part 24")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("play Part 24"), calls)

        comeBack(ui.copy(watched = watched(1..24)))

        // The row that opened the player isn't in this range
        assertFocused("Play episode 25")
        control("25–48").assertIsSelected()
        control("Part 25").assertIsDisplayed()
    }

    @Test
    fun coming_back_shows_the_next_episode_in_the_same_range() {
        start(DetailsUi(item, show(50), watched = watched(1..9)))
        // Scrolls the episode to resume away
        goToTheEpisodes()
        compose.press(Key.DirectionUp, times = 14)
        compose.press(Key.DirectionLeft, times = 2)
        control("Part 10").assertDoesNotExist()

        comeBack(ui.copy(watched = watched(1..10)))

        control("Part 11").assertIsDisplayed()
    }

    @Test
    fun coming_back_to_a_played_row_shows_the_next_one_too() {
        start(DetailsUi(item, show(50), watched = watched(1..9)))
        goToTheEpisodes()
        assertFocused("Part 10")
        comeBack(ui.copy(watched = watched(1..10)))
        assertFocused("Part 10")
        control("Part 11").assertIsDisplayed()

        // With the oldest first, the next one is below
        compose.press(Key.DirectionUp, times = 15)
        assertFocused("1–24")
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        assertFocused("Oldest")
        compose.press(Key.DirectionLeft, times = 4)
        assertMoreFocused()
        compose.press(Key.DirectionRight)
        assertFocused("Part 11")
        comeBack(ui.copy(watched = watched(1..11)))
        assertFocused("Part 11")
        control("Part 12").assertIsDisplayed()
    }

    @Test
    fun marking_a_row_as_watched_does_not_move_the_list() {
        start(DetailsUi(item, show(50), watched = watched(1..9)))
        goToTheEpisodes()
        compose.press(Key.DirectionUp, times = 5)
        assertFocused("Part 15")
        val before = control("Part 15").getBoundsInRoot()
        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("mark Part 15 true"), calls)

        update(ui.copy(watched = ui.watched + url(15)))

        assertFocused("Part 15")
        assertEquals(before, control("Part 15").getBoundsInRoot())
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionRight)
        assertFocused("Part 16")
    }

    @Test
    fun the_page_stays_inside_the_safe_area() {
        start(DetailsUi(item, show(50), description = longText, note = longText, canTranslate = true))

        val more = compose.onNode(hasContentDescription("More")).getBoundsInRoot()
        assertTrue("$more", more.right <= TvSizes.SafeX + 440.dp && more.bottom <= 540.dp - TvSizes.SafeY)
        val order = control("Newest").getBoundsInRoot()
        assertTrue("$order", order.top >= TvSizes.SafeY && order.right <= 960.dp - TvSizes.SafeX)
        assertEquals(960.dp - TvSizes.SafeX, control("Part 1").getBoundsInRoot().right)
        // It is wider while it has focus
        compose.press(Key.DirectionRight)
        control("Play episode 1").assertLeftPositionInRootIsEqualTo(TvSizes.SafeX)
    }

    @Test
    fun details_buttons() {
        start(DetailsUi(item, show(3), canTranslate = true))
        val below = control("Play episode 1").getBoundsInRoot().bottom
        val descriptions = listOf("Add to list", "Find in other sources", "Notes", "Translate", "More")
        compose.press(Key.DirectionDown)
        descriptions.forEach {
            icon(it).assertIsFocused()
            assertTrue(icon(it).getBoundsInRoot().top > below)
            compose.press(Key.DirectionRight)
        }
        assertFocused("Part 1")

        compose.press(Key.DirectionLeft, times = 2)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("translate"), calls)
        update(ui.copy(translating = true))
        icon("Translating…").assertIsFocused()

        update(ui.copy(translating = false, canTranslate = false))
        icon("Translate").assertDoesNotExist()
        compose.onNode(isFocused() and hasClickAction()).assertExists()
    }

    @Test
    fun a_title_goes_on_a_list() {
        lists.put("Rainy days")
        start(DetailsUi(item, show(3)))
        goToIcon("Add to list")
        compose.press(Key.DirectionCenter)
        assertFocused("Rainy days")
        compose.press(Key.DirectionCenter)
        compose.runUntil { lists.urls("Rainy days") == listOf(item.url) }

        compose.pressBack()
        icon("Add to list").assertIsFocused()
    }

    @Test
    fun a_note_is_written_here() {
        start(DetailsUi(item, show(3)))
        goToIcon("Notes")
        compose.press(Key.DirectionCenter)
        // Without a note there is nothing to read
        write("Watch the first part again\nbefore the last one")
        assertEquals(listOf("note Watch the first part again\nbefore the last one"), calls)
        icon("Notes").assertIsFocused()
        val line = compose.onNodeWithText("Watch the first part again before the last one")
        line.assertIsDisplayed()

        compose.press(Key.DirectionCenter)
        compose.onNodeWithText("Watch the first part again\nbefore the last one").assertIsDisplayed()
        assertFocused("Edit")
        compose.press(Key.DirectionCenter)
        write("   ")
        assertEquals("note ", calls.last())
        line.assertDoesNotExist()
        icon("Notes").assertIsFocused()
    }

    @Test
    fun a_long_note_scrolls_and_goes_on_to_edit() {
        start(DetailsUi(item, show(3), note = longText))
        goToIcon("Notes")
        compose.press(Key.DirectionCenter)
        compose.onNode(isFocused() and hasText(longText)).assertExists()
        control("Edit").assertIsDisplayed()
        goDownTo("Edit")
        compose.press(Key.DirectionUp)
        compose.onNode(isFocused() and hasText(longText)).assertExists()
    }

    /** The text of a button is always readable, but the main one has to stand out too. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_main_button_stands_out_on_every_cover() {
        start(DetailsUi(item, show(3)))
        compose.press(Key.DirectionRight)
        // The two that leave the brightest page, and none
        listOf(0xFFFFFF00, 0xFF8888FF, null).forEach { cover ->
            val image = cover?.let { Bitmap.createBitmap(32, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(it.toInt()) }.asImageBitmap() }
            everyLook().filterKeys { "amoled=false" in it }.forEach { (name, look) ->
                colors = look
                update(ui.copy(cover = image, coverColors = image != null))
                val button = control("Play episode 1").getBoundsInRoot()
                val y = (button.top + button.bottom) / 2
                fun around(): Pair<Color, Color> {
                    val picture = compose.onRoot().captureToImage().toPixelMap()
                    return compose.density.run {
                        picture[(button.left - 4.dp).roundToPx(), y.roundToPx()] to picture[(button.left + 6.dp).roundToPx(), y.roundToPx()]
                    }
                }
                // The colors are found on another thread
                compose.runUntil { (around().first == look.background) == (image == null) }
                val (page, shape) = around()
                assertEquals(name, look.primary, shape)
                assertTrue("$cover, $name: ${contrast(shape, page)}", contrast(shape, page) >= 3f)
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun a_title_opens_on_the_phone() {
        start(DetailsUi(item, show(3)))
        goToIcon("More")
        compose.press(Key.DirectionCenter)
        goDownTo("Open on phone")
        compose.press(Key.DirectionCenter)
        assertFocused("Done")
        val inApp = Json.decodeFromString<QrCodeInfo>(compose.readQrCode())
        assertEquals(QrCodeInfo("Lantern Road", item.url, "", "hoshi"), inApp)
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight)
        assertEquals(item.url, compose.readQrCode())
        compose.pressBack()
        assertMoreFocused()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun a_note_opens_on_the_phone() {
        start(DetailsUi(item, show(3), note = "第三話 again\nbefore the last one"))
        goToIcon("Notes")
        compose.press(Key.DirectionCenter)
        goDownTo("Open on phone")
        compose.press(Key.DirectionCenter)
        assertFocused("Done")
        compose.onNodeWithText("Scan with any camera").assertIsDisplayed()
        assertEquals("第三話 again\nbefore the last one", compose.readQrCode())
        compose.press(Key.DirectionCenter)
        icon("Notes").assertIsFocused()
    }

    // Another device can delete it
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_code_of_a_note_that_is_deleted_stays() {
        start(DetailsUi(item, show(3), note = "First"))
        goToIcon("Notes")
        compose.press(Key.DirectionCenter)
        goDownTo("Open on phone")
        compose.press(Key.DirectionCenter)
        update(ui.copy(note = null))
        assertEquals("First", compose.readQrCode())
        assertFocused("Done")
        compose.press(Key.DirectionCenter)
        icon("Notes").assertIsFocused()
    }

    @Test
    fun a_long_note_says_that_the_phone_only_gets_its_start() {
        start(DetailsUi(item, show(3), note = longText))
        goToIcon("Notes")
        compose.press(Key.DirectionCenter)
        goDownTo("Open on phone")
        compose.press(Key.DirectionCenter)
        compose.onNodeWithText("Scan with any camera. The end is cut off.").assertIsDisplayed()
    }

    @Test
    fun moods() {
        start(DetailsUi(item, show(3)))
        goToIcon("More")
        compose.press(Key.DirectionCenter)
        control("Moods").assertDoesNotExist()
        control("Hide from updates").assertDoesNotExist()
        compose.pressBack()

        update(ui.copy(favorite = true, updatesOff = false, moods = listOf("funny"), ownMoods = listOf("rainy")))
        compose.press(Key.DirectionCenter)
        goDownTo("Moods")
        compose.press(Key.DirectionCenter)
        control("cozy").assertIsFocused().assertIsOff()
        compose.press(Key.DirectionCenter)
        control("cozy").assertIsFocused().assertIsOn()
        goDownTo("funny")
        control("funny").assertIsOn()
        compose.press(Key.DirectionCenter)
        control("funny").assertIsOff()
        goDownTo("rainy")
        control("rainy").assertIsOff()

        goDownTo("New mood")
        compose.press(Key.DirectionCenter)
        write(" ; ")
        compose.onNodeWithText("Type a name first.").assertIsDisplayed()
        write("snow day")
        assertEquals(listOf("cozy", "snow day"), ui.moods)
        assertFocused("New mood")
        compose.press(Key.DirectionUp)
        control("snow day").assertIsFocused().assertIsOn()

        // Nothing else has it, so it is no longer one of the user's
        compose.press(Key.DirectionCenter)
        update(ui.copy(ownMoods = listOf("rainy")))
        control("snow day").assertIsFocused().assertIsOff()
    }

    @Test
    fun hide_from_updates() {
        start(DetailsUi(item, show(3), favorite = true, updatesOff = false))
        goToIcon("More")
        compose.press(Key.DirectionCenter)
        goDownTo("Hide from updates")
        compose.press(Key.DirectionCenter)
        assertFocused("Show in updates")
        compose.press(Key.DirectionCenter)
        assertFocused("Hide from updates")
        assertEquals(listOf("updates off true", "updates off false"), calls)
    }

    @Test
    fun a_title_can_be_incognito() {
        start(DetailsUi(item, show(3)))
        val says = hasText("Hoshi Stream, 3 episodes · Incognito")
        compose.onNode(says).assertDoesNotExist()
        goToIcon("More")
        compose.press(Key.DirectionCenter)
        goDownTo("Make incognito")
        compose.press(Key.DirectionCenter)
        compose.onNode(says).assertExists()
        assertMoreFocused()

        compose.press(Key.DirectionCenter)
        goDownTo("Turn off incognito")
        compose.press(Key.DirectionCenter)
        compose.onNode(says).assertDoesNotExist()
        assertEquals(listOf("incognito true", "incognito false"), calls)
    }

    // The title alone can't be taken out of it
    @Test
    fun a_title_of_an_incognito_source() {
        start(DetailsUi(item, show(3), incognito = TitleIncognito.Source))
        compose.onNodeWithText("Hoshi Stream, 3 episodes · Incognito source").assertExists()
        goToIcon("More")
        compose.press(Key.DirectionCenter)
        goDownTo("Mark all as watched")
        listOf("Make incognito", "Turn off incognito").forEach { control(it).assertDoesNotExist() }
    }

    @Test
    fun bookmark_an_episode() {
        val isBookmarked = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Bookmarked")
        start(DetailsUi(item, show(3)))
        goToTheEpisodes()
        compose.onNode(isBookmarked).assertDoesNotExist()
        compose.hold(Key.DirectionCenter)
        goDownTo("Bookmark")
        compose.press(Key.DirectionCenter)
        compose.onNode(isBookmarked).assert(isFocused() and hasText("Part 1"))

        compose.hold(Key.DirectionCenter)
        goDownTo("Remove bookmark")
        compose.press(Key.DirectionCenter)
        compose.onNode(isBookmarked).assertDoesNotExist()
        assertEquals(listOf("bookmark Part 1 true", "bookmark Part 1 false"), calls)
    }

    /** Holds OK on the focused episode and chooses [text]. */
    private fun choose(text: String) {
        compose.hold(Key.DirectionCenter)
        goDownTo(text)
        compose.press(Key.DirectionCenter)
    }

    @Test
    fun details_shows_downloads() {
        val downloads = mutableStateMapOf<String, ChapterDownloadUiState>()
        start(DetailsUi(item, show(3), downloads = downloads))
        goToTheEpisodes()
        assertFocused("Part 1")
        choose("Download")
        assertEquals("download Part 1", calls.last())

        downloads[url(1)] = ChapterDownloadUiState.Queued
        compose.waitForIdle()
        control("Part 1").assert(hasText("Waiting"))
        downloads[url(1)] = ChapterDownloadUiState.Downloading(.456f)
        compose.waitForIdle()
        control("Part 1").assert(hasText("46%"))
        // Its length isn't known
        downloads[url(1)] = ChapterDownloadUiState.Downloading(-1f)
        compose.waitForIdle()
        control("Part 1").assert(hasText("Downloading"))
        compose.hold(Key.DirectionCenter)
        listOf("Download", "Play the download", "Delete the download").forEach { control(it).assertDoesNotExist() }
        goDownTo("Cancel download")

        // It is done just before OK
        downloads[url(1)] = ChapterDownloadUiState.Downloaded
        compose.waitForIdle()
        assertFocused("Play the download")
        control("Cancel download").assertDoesNotExist()
        compose.press(Key.DirectionCenter)
        assertEquals("play file Part 1", calls.last())
        compose.onNode(hasContentDescription("Downloaded") and hasText("Part 1")).assertIsFocused()

        val before = calls.size
        choose("Delete the download")
        assertFocused("Cancel")
        compose.press(Key.DirectionCenter)
        assertFocused("Part 1")
        assertEquals(before, calls.size)
        choose("Delete the download")
        compose.press(Key.DirectionDown)
        assertFocused("Delete")
        compose.press(Key.DirectionCenter)
        assertEquals("delete file Part 1", calls.last())
        assertFocused("Part 1")
    }

    @Test
    fun a_running_download_can_be_cancelled() {
        start(DetailsUi(item, show(3), downloads = mapOf(url(1) to ChapterDownloadUiState.Downloading(.1f))))
        goToTheEpisodes()
        choose("Cancel download")
        assertEquals(listOf("cancel Part 1"), calls)
        assertFocused("Part 1")
    }

    @Test
    fun opens_on_one_episode() {
        start(DetailsUi(item, startEpisode = url(5)))
        assertFocused("Loading episodes")
        update(ui.copy(info = show(50)))
        control("Part 5").assertIsFocused().assertIsDisplayed()
        control("1–24").assertIsSelected()

        // What was watched is known a moment later
        update(ui.copy(watched = watched(1..30)))
        control("Part 5").assertIsFocused().assertIsDisplayed()
        control("1–24").assertIsSelected()

        // The user goes on from there as usual
        compose.press(Key.DirectionLeft)
        assertFocused("Favorite")
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionUp, times = 25)
        assertFocused("1–24")
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionCenter)
        control("25–48").assertIsFocused().assertIsSelected()
    }

    @Test
    fun an_episode_to_open_on_that_is_gone() {
        start(DetailsUi(item, startEpisode = "https://hoshi.example/lantern/gone"))
        update(ui.copy(info = show(50), watched = watched(1..30)))
        assertFocused("Play episode 31")
        control("25–48").assertIsSelected()
    }

    private val model = AiEngineInfo("Model", onDevice = true, destination = null)

    private fun openMore() {
        goToIcon("More")
        compose.press(Key.DirectionCenter)
        assertFocused("Read description")
    }

    @Test
    fun a_short_summary() {
        start(DetailsUi(item, show(3), description = "A long story", canSummarize = true))
        openMore()
        goDownTo("Short summary")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("summarize"), calls)
        compose.onNodeWithText("Writing…").assertIsDisplayed()
        compose.onNode(announced and hasText("Writing…")).assertExists()
        update(ui.copy(summary = AiTextState.Streaming("- A road", model)))
        // Not the text, which would be read again with each word
        compose.onNode(announced).assert(hasText("Written by AI on this TV"))
        compose.onNode(announced and hasText("- A road")).assertDoesNotExist()
        compose.onNodeWithText("- A road").assertIsDisplayed()
        compose.onNodeWithText("Written by AI on this TV").assertIsDisplayed()

        update(ui.copy(summary = AiTextState.Error("no memory")))
        compose.onNodeWithText("no memory").assertDoesNotExist()
        compose.onNode(announced).assert(hasText("That didn't work this time."))
        compose.press(Key.DirectionDown)
        assertFocused("Try again")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("summarize", "summarize"), calls)
        update(ui.copy(summary = AiTextState.Done("- A road\n- A lantern", model)))
        compose.onNodeWithText("- A road\n- A lantern").assertIsDisplayed()

        compose.pressBack()
        assertMoreFocused()
        assertEquals("stop summary", calls.last())
    }

    @Test
    fun leaving_the_page_stops_its_summary() {
        start(DetailsUi(item, show(3), canSummarize = true))
        openMore()
        goDownTo("Short summary")
        compose.press(Key.DirectionCenter)
        onScreen = false
        compose.waitForIdle()
        assertEquals(listOf("summarize", "stop summary"), calls)
    }

    // While the engine is gone, the shared code does nothing and says nothing
    @Test
    fun a_summary_that_never_begins() {
        start(DetailsUi(item, show(3), canSummarize = true))
        openMore()
        goDownTo("Short summary")
        compose.press(Key.DirectionCenter)
        update(ui.copy(summary = AiTextState.Idle))
        compose.onNodeWithText("Writing…").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(11_000)
        compose.press(Key.DirectionDown)
        assertFocused("Try again")
    }

    @Test
    fun moods_from_a_model() {
        start(DetailsUi(item, show(3), favorite = true, updatesOff = false, canSuggestMoods = true))
        openMore()
        goDownTo("Moods")
        compose.press(Key.DirectionCenter)
        goDownTo("Suggest moods")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("suggest moods"), calls)
        assertFocused("Choosing moods…")
        compose.press(Key.DirectionCenter)
        assertEquals(1, calls.size)
        update(ui.copy(moods = listOf("cozy", "dark"), suggestingMoods = false))
        // It says what was chosen, and stays where it is
        assertFocused("Added: cozy, dark")
        compose.press(Key.DirectionCenter)
        assertEquals(1, calls.size)

        compose.pressBack()
        assertMoreFocused()
        assertEquals(listOf("suggest moods", "stop moods"), calls)
        openMore()
        goDownTo("Moods")
        compose.press(Key.DirectionCenter)
        goDownTo("New mood")
        compose.press(Key.DirectionDown)
        assertFocused("New mood")
    }

    // Only what the model chose is its work
    @Test
    fun a_mood_by_hand_is_not_the_models() {
        start(DetailsUi(item, show(3), favorite = true, updatesOff = false, canSuggestMoods = true))
        openMore()
        goDownTo("Moods")
        compose.press(Key.DirectionCenter)
        goDownTo("Suggest moods")
        compose.press(Key.DirectionCenter)
        goUpTo("cozy")
        compose.press(Key.DirectionCenter)
        update(ui.copy(moods = listOf("cozy", "dark"), suggestingMoods = false))
        assertFocused("cozy")
        // Neither is one that comes later
        update(ui.copy(moods = listOf("cozy", "dark", "rainy")))
        goDownTo("Added: dark")
        control("Added: dark").assert(hasText("rainy", substring = true).not())
    }

    @Test
    fun a_new_mood_is_not_the_models_either() {
        start(DetailsUi(item, show(3), favorite = true, updatesOff = false, canSuggestMoods = true))
        openMore()
        goDownTo("Moods")
        compose.press(Key.DirectionCenter)
        goDownTo("Suggest moods")
        compose.press(Key.DirectionCenter)
        goUpTo("New mood")
        compose.press(Key.DirectionCenter)
        write("Snow day")
        update(ui.copy(moods = ui.moods + "dark", suggestingMoods = false))
        goDownTo("Added: dark")
        control("Added: dark").assert(hasText("snow", substring = true, ignoreCase = true).not())
    }

    @Test
    fun a_chosen_mood_leaves_the_suggestion_where_it_is() {
        start(DetailsUi(item, show(3), favorite = true, updatesOff = false, canSuggestMoods = true))
        openMore()
        goDownTo("Moods")
        compose.press(Key.DirectionCenter)
        update(ui.copy(moods = listOf("cozy"), canSuggestMoods = false))
        goDownTo("Suggest moods")
        control("Suggest moods").assert(hasText("Only while no mood is chosen"))
        compose.press(Key.DirectionCenter)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun without_a_model_there_is_nothing_of_it() {
        start(DetailsUi(item, show(3), description = "A long story", favorite = true, updatesOff = false))
        openMore()
        compose.press(Key.DirectionDown, times = 12)
        control("Short summary").assertDoesNotExist()
        goDownToFromTop("Moods")
        compose.press(Key.DirectionCenter)
        goDownTo("New mood")
        compose.press(Key.DirectionDown)
        assertFocused("New mood")
        control("Suggest moods").assertDoesNotExist()
    }

    private val announced = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    private fun goUpTo(text: String) {
        repeat(40) {
            if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()) return
            compose.press(Key.DirectionUp)
        }
        assertFocused(text)
    }

    private fun goDownToFromTop(text: String) {
        compose.press(Key.DirectionUp, times = 12)
        goDownTo(text)
    }
}
