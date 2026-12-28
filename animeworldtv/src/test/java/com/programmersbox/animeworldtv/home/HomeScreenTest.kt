package com.programmersbox.animeworldtv.home

import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.size
import androidx.compose.ui.unit.width
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.animeworldtv.details.DetailsContent
import com.programmersbox.animeworldtv.details.DetailsUi
import com.programmersbox.animeworldtv.details.IdleDetailsActions
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.TvShell
import com.programmersbox.animeworldtv.titles.ResumeState
import com.programmersbox.animeworldtv.titles.TestLists
import com.programmersbox.animeworldtv.titles.TitleActions
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.noListFit
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.MainScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
import org.robolectric.annotation.GraphicsMode

/** Home in the real shell, with Details as the only other page. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class HomeScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private object Hoshi : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
        override val displayName = "Hoshi Stream"
    }

    private fun card(row: String, title: String, source: KmpApiService? = Hoshi) =
        TitleCard("$row:$title", title, "About $title", "https://hoshi.example/$title", "", "hoshi", source)

    private fun watching(n: Int, source: KmpApiService? = Hoshi) = card("continue", "Watching $n", source).copy(
        description = "",
        resume = ContinueWatching("https://hoshi.example/$n", "hoshi", "Watching $n", "", "episode $n", "Part $n", 60_000, 600_000, 0),
    )

    private fun watchingRow(count: Int = 5) = HomeRow("continue", "Continue watching", List(count) { watching(it) })
    private fun row(name: String, count: Int = 12) = HomeRow(name, "Row $name", List(count) { card(name, "$name $it") })

    private val home = HomeUi(source = Hoshi, sourcesLoaded = true, hasSources = true)
    private var ui by mutableStateOf(home.copy(rows = listOf(watchingRow(), row("New"), row("Recent"), row("List"))))

    private var cardSize by mutableStateOf(TvCardSize.Normal)
    private var fontScale by mutableStateOf(1f)

    /** Every action, in order. */
    private val calls = mutableListOf<String>()
    private val navigation = Navigation3Actions(TvHome)
    private val lists by lazy { TestLists(compose.activity) }

    private val actions = HomeActions(
        titles = TitleActions(
            open = {
                calls += "open ${it.title}"
                ui = ui.copy(resuming = null)
                navigation.details(KmpItemModel(it.title, "", it.url, "", Hoshi))
            },
            resume = { calls += "resume ${it.title}" },
            cancel = {
                calls += "cancel"
                ui = ui.copy(resuming = null)
            },
            setFavorite = { card, favorite -> calls += "favorite ${card.title} $favorite" },
            getExtensions = { calls += "extensions" },
        ),
        remove = { calls += "remove ${it.title}" },
        retry = { calls += "retry" },
        openList = {
            calls += "list $it"
            navigation.navigate(Screen.CustomListScreen.CustomListItem(it))
        },
        openUpdate = { calls += "update" },
    )

    private val pages = entryProvider<NavKey> {
        entry<TvHome> { HomeContent(ui, actions) }
        entry<Screen.CustomListScreen.CustomListItem> { TvButton("List page", onClick = {}) }
        entry<Screen.DetailsScreen.Details>(metadata = FullScreenMetadata) {
            val item = KmpItemModel(it.title, "", "https://hoshi.example/${it.title}", "", Hoshi)
            DetailsContent(DetailsUi(item), IdleDetailsActions)
        }
    }

    /** A TV keeps the focused card further from the edge than other devices do. */
    @Before
    fun scrollLikeATv() =
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)

    private fun show(state: HomeUi = ui) {
        ui = state
        val koin = koinApplication { modules(module {
            single<InAppNotifier> { DefaultInAppNotifier(MainScope()) }
            single { SharedCoverBitmaps() }
            single { lists.repository }
            single { noListFit() }
        }) }
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(
                    LocalNavActions provides navigation,
                    LocalNav3Actions provides navigation,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                ) {
                    TvTheme(cardSize = cardSize) { TvShell(navigation, EpisodeLoader(), pages) }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun update(state: HomeUi) {
        ui = state
        compose.waitForIdle()
    }

    private fun updateRows(vararg rows: HomeRow) = update(ui.copy(rows = rows.toList()))

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = control(text).assertIsFocused()

    /** The title in the Spotlight. Those of the cards belong to something that can be pressed. */
    private fun spotlight(title: String) = compose.onNode(hasText(title) and !hasClickAction())

    private fun bounds(node: SemanticsNodeInteraction): DpRect = node.getBoundsInRoot()

    private val rowsTop = TvSizes.SafeY + SpotlightHeight

    @Test
    fun first_card_has_focus() {
        show(home)

        updateRows(watchingRow(), row("New"))

        assertFocused("Watching 0")
        spotlight("Watching 0").assertIsDisplayed()
    }

    @Test
    fun an_update_is_the_last_of_what_asks_for_attention() {
        fun keys(vararg rows: String) = rows.map { row(it, 1) }.withUpdate("34.1.0").map { it.key }
        assertEquals(listOf("continue", "updates", UPDATE_ROW, "recent", "list"), keys("continue", "updates", "recent", "list"))
        assertEquals(listOf("updates", UPDATE_ROW, "recent"), keys("updates", "recent"))
        // Never the first, which gets focus
        assertEquals(listOf("recent", UPDATE_ROW, "list"), keys("recent", "list"))
        assertEquals(emptyList<String>(), keys())
    }

    @Test
    fun an_update_that_comes_and_goes_does_not_move_focus() {
        val rows = listOf(watchingRow(), row("New"))
        show(home.copy(rows = rows))
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)
        assertFocused("New 1")
        updateRows(*rows.withUpdate("34.1.0").toTypedArray())
        assertFocused("New 1")
        compose.press(Key.DirectionUp)
        assertFocused("Update")
        spotlight("AnimeWorldTV 34.1.0").assertIsDisplayed()
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("update"), calls)
        // It has no title to do something with
        compose.hold(Key.DirectionCenter)
        assertFocused("Update")

        updateRows(*rows.toTypedArray())
        assertFocused("New 1")
    }

    @Test
    fun rows_that_load_late_do_not_take_focus_from_the_menu() {
        show(home)
        compose.press(Key.DirectionLeft)

        updateRows(watchingRow())
        compose.onNode(isFocused() and hasText("Home")).assertExists()

        compose.press(Key.DirectionRight)
        assertFocused("Watching 0")
    }

    @Test
    fun rows_remember_their_place() {
        show()
        compose.press(Key.DirectionRight, times = 2)
        assertFocused("Watching 2")

        compose.press(Key.DirectionDown)
        assertFocused("New 0")
        compose.press(Key.DirectionRight, times = 9)
        assertFocused("New 9")
        compose.press(Key.DirectionUp)
        assertFocused("Watching 2")

        // Also after both rows were off the screen
        compose.press(Key.DirectionDown, times = 3)
        assertFocused("List 0")
        compose.press(Key.DirectionUp, times = 2)
        assertFocused("New 9")
        control("New 9").assertIsDisplayed()
        compose.press(Key.DirectionUp)
        assertFocused("Watching 2")
    }

    @Test
    fun fast_presses_go_one_row_each() {
        show(ui.copy(rows = List(12) { row("R$it") }))

        compose.mainClock.autoAdvance = false
        compose.onRoot().performKeyInput {
            repeat(9) {
                keyDown(Key.DirectionDown)
                keyUp(Key.DirectionDown)
            }
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        assertFocused("R9 0")
        assertEquals(rowsTop, bounds(compose.onNodeWithText("Row R9")).top)
    }

    @Test
    fun a_press_past_the_end_of_a_row_or_of_the_page_changes_nothing() {
        show(ui.copy(rows = listOf(row("A", 2), row("B"))))
        compose.press(Key.DirectionUp)
        assertFocused("A 0")
        compose.press(Key.DirectionRight, times = 3)
        assertFocused("A 1")
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("B 0")
    }

    @Test
    fun left_from_the_first_card_opens_the_menu_beside_a_row_that_was_scrolled() {
        show(ui.copy(rows = listOf(row("A"), row("B"))))
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 6)
        compose.press(Key.DirectionUp)
        assertFocused("A 0")

        compose.press(Key.DirectionLeft)

        compose.onNode(isFocused() and hasText("Home")).assertExists()
        compose.press(Key.DirectionRight)
        assertFocused("A 0")
    }

    @Test
    fun back_returns_to_the_card() {
        show()
        compose.press(Key.DirectionDown, times = 2)
        compose.press(Key.DirectionRight, times = 8)
        val before = bounds(control("Recent 8"))
        compose.press(Key.DirectionCenter)
        control("Loading episodes").assertIsFocused()
        control("Recent 8").assertDoesNotExist()

        compose.pressBack()

        assertFocused("Recent 8")
        assertEquals(before, bounds(control("Recent 8")))
        spotlight("Recent 8").assertIsDisplayed()
        compose.press(Key.DirectionUp)
        assertFocused("New 0")
    }

    @Test
    fun back_returns_to_a_card_that_moved_while_it_was_away() {
        val cards = List(12) { watching(it) }
        show(ui.copy(rows = listOf(HomeRow("continue", "Continue watching", cards), row("New"))))
        compose.press(Key.DirectionRight, times = 8)
        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("open Watching 8"), calls)

        updateRows(row("First"), HomeRow("continue", "Continue watching", listOf(cards[8]) + (cards - cards[8])), row("New"))
        compose.pressBack()

        assertFocused("Watching 8")
        control("Watching 8").assertIsDisplayed()
        assertEquals(TvSizes.ContentStart, bounds(control("Watching 8")).left)
        assertEquals(rowsTop, bounds(compose.onNodeWithText("Continue watching")).top)
    }

    /** Presses OK, and says where the cover was before and where it is halfway into Details. */
    private fun openHalfway(): Pair<DpRect, Offset> {
        val start = bounds(compose.onNode(isFocused()))
        compose.mainClock.autoAdvance = false
        compose.press(Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(48)
        val density = compose.density.density
        // Its size tells it from the covers here
        val isIt = SemanticsMatcher("is the cover of Details") {
            it.layoutInfo.width == (120 * density).toInt() && it.layoutInfo.height == (178 * density).toInt()
        }
        val flying = compose.onAllNodes(isIt, useUnmergedTree = true).fetchSemanticsNodes().first().positionInRoot / density
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        return start to flying
    }

    @Test
    fun the_cover_flies_into_details_from_the_card_with_focus() {
        // One title in both rows
        val twice = card("New", "Recent 3").copy(key = "New:twice")
        show(ui.copy(rows = listOf(HomeRow("New", "Row New", listOf(twice)), row("Recent"))))

        val (above, fromAbove) = openHalfway()
        assertTrue("$above, $fromAbove", fromAbove.x > 48 && fromAbove.x < above.left.value)
        assertTrue("$above, $fromAbove", fromAbove.y > 28 + 30 && fromAbove.y < above.top.value)

        compose.pressBack()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 3)
        val (below, fromBelow) = openHalfway()
        assertTrue("$below, $fromBelow", fromBelow.x > above.left.value && fromBelow.x < below.left.value)
    }

    @Test
    fun spotlight_waits_150_ms() {
        show()
        compose.press(Key.DirectionDown)
        spotlight("New 0").assertIsDisplayed()

        compose.mainClock.autoAdvance = false
        repeat(5) { index ->
            // Takes 50 ms
            compose.press(Key.DirectionRight)
            assertFocused("New ${index + 1}")
            spotlight("New 0").assertExists()
            (1..5).forEach { spotlight("New $it").assertDoesNotExist() }
        }
        compose.mainClock.advanceTimeBy(64)
        spotlight("New 5").assertDoesNotExist()

        compose.mainClock.advanceTimeBy(150)
        spotlight("New 5").assertExists()
        (1..4).forEach { spotlight("New $it").assertDoesNotExist() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        spotlight("New 0").assertDoesNotExist()
        spotlight("About New 5").assertIsDisplayed()
        spotlight("Hoshi Stream").assertIsDisplayed()
    }

    @Test
    fun a_title_that_is_gone_leaves_the_spotlight_while_the_menu_is_open() {
        show(ui.copy(rows = listOf(row("Secret", 1), row("New"))))
        compose.press(Key.DirectionLeft)

        compose.mainClock.autoAdvance = false
        ui = ui.copy(rows = listOf(row("New")))
        // The old title fades out for 120 ms, and there are no 150 ms before that
        compose.passTime(240)

        spotlight("Secret 0").assertDoesNotExist()
        spotlight("New 0").assertIsDisplayed()
    }

    @Test
    fun a_title_that_is_gone_closes_its_menu() {
        show(ui.copy(rows = listOf(row("Secret", 1), row("New"))))
        compose.hold(Key.DirectionCenter)
        assertFocused("Details")

        updateRows(row("New"))

        control("Details").assertDoesNotExist()
        assertFocused("New 0")

        // It doesn't open by itself when the title is back
        updateRows(row("Secret", 1), row("New"))
        control("Details").assertDoesNotExist()
        assertFocused("New 0")
    }

    // Such as when its list was locked
    @Test
    fun a_title_that_is_gone_closes_its_code() {
        listOf(listOf(row("New")), emptyList()).forEachIndexed { index, others ->
            val all = (listOf(row("Secret", 1)) + others).toTypedArray()
            if (index == 0) show(ui.copy(rows = all.toList())) else updateRows(*all)
            compose.press(Key.DirectionUp)
            assertFocused("Secret 0")
            compose.hold(Key.DirectionCenter)
            control("Open on phone").requestFocus()
            compose.press(Key.DirectionCenter)
            assertFocused("Done")

            updateRows(*others.toTypedArray())
            control("Done").assertDoesNotExist()
            compose.onNodeWithText("Open on phone").assertDoesNotExist()
            assertFocused(if (others.isEmpty()) "Try again" else "New 0")

            // It doesn't open by itself when the title is back
            updateRows(*all)
            control("Done").assertDoesNotExist()
        }
    }

    @Test
    fun a_menu_slides_away_with_the_last_row() {
        show(ui.copy(rows = listOf(row("New", 1))))
        compose.hold(Key.DirectionCenter)
        val open = bounds(control("Details")).left

        compose.mainClock.autoAdvance = false
        ui = ui.copy(rows = emptyList())
        compose.passTime(96)
        val sliding = bounds(control("Details")).left
        assertTrue("$sliding, $open", sliding > open)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        control("Details").assertDoesNotExist()
    }

    @Test
    fun a_menu_stays_closed_after_every_title_was_gone() {
        show(ui.copy(rows = listOf(row("New", 1))))
        compose.hold(Key.DirectionCenter)
        assertFocused("Details")

        updateRows()
        updateRows(row("New", 1))

        control("Details").assertDoesNotExist()
        assertFocused("New 0")
    }

    @Test
    fun a_focused_row_moves_to_the_top() {
        show()
        listOf("Continue watching" to "Watching 0", "Row New" to "New 0", "Row Recent" to "Recent 0", "Row List" to "List 0")
            .forEachIndexed { index, (heading, first) ->
                if (index > 0) compose.press(Key.DirectionDown)
                assertFocused(first)
                assertEquals(heading, rowsTop, bounds(compose.onNodeWithText(heading)).top)
                val card = bounds(control(first))
                assertEquals(TvSizes.ContentStart, card.left)
                assertTrue("$heading ends at ${card.bottom}", card.bottom <= 540.dp - TvSizes.SafeY)
            }
        compose.onNodeWithText("Row Recent").assertIsNotDisplayed()
    }

    // Only then text has its real size
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun every_size_of_cards_fits_with_big_letters() {
        fontScale = 1.3f
        show()
        TvCardSize.entries.forEach { size ->
            cardSize = size
            compose.waitForIdle()
            assertFocused("Watching 0")
            val wide = bounds(control("Watching 0"))
            assertEquals(size.wide, wide.size)
            // The text and the bar of what was watched are all inside
            val bar = compose.onNode(
                hasText("Part 0, 9 min left") and hasAnyAncestor(isFocused()),
                useUnmergedTree = true,
            ).getBoundsInRoot()
            assertTrue("$size: $bar in $wide", bar.bottom <= wide.bottom - 12.dp - 4.dp)

            compose.press(Key.DirectionDown)
            assertFocused("New 0")
            val card = bounds(control("New 0"))
            assertEquals(size.cover.width, card.width)
            assertTrue("$size ends at ${card.bottom}", card.bottom <= 540.dp - TvSizes.SafeY)
            compose.press(Key.DirectionUp)
        }
    }

    @Test
    fun another_size_of_cards_keeps_the_title() {
        show(ui.copy(rows = listOf(watchingRow(), row("New", 40), row("Recent"), row("List"))))
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 26)
        fun check() {
            assertFocused("New 26")
            val card = bounds(control("New 26"))
            assertEquals(cardSize.cover.width, card.width)
            assertTrue("$cardSize: $card", card.left >= TvSizes.ContentStart && card.right <= 960.dp - TvSizes.SafeX)
            assertEquals(rowsTop, bounds(compose.onNodeWithText("Row New")).top)
        }
        listOf(TvCardSize.Large, TvCardSize.Small, TvCardSize.Normal, TvCardSize.Small).forEach {
            cardSize = it
            compose.waitForIdle()
            check()
        }
        // As in the app, where the size changes on another page
        listOf(TvCardSize.Large, TvCardSize.Small, TvCardSize.Large).forEach {
            compose.press(Key.DirectionCenter)
            cardSize = it
            compose.waitForIdle()
            compose.pressBack()
            check()
        }
    }

    @Test
    fun larger_cards_keep_the_last_title_of_a_row() {
        cardSize = TvCardSize.Small
        show()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 11)
        assertFocused("New 11")
        compose.press(Key.DirectionCenter)
        cardSize = TvCardSize.Large
        compose.waitForIdle()
        compose.pressBack()
        assertFocused("New 11")
        val card = bounds(control("New 11"))
        assertTrue("$card", card.left >= TvSizes.ContentStart && card.right <= 960.dp - TvSizes.SafeX)
    }

    @Test
    fun a_row_that_arrives_late_moves_nothing() {
        // Above the row with focus, right below the first one, and below
        listOf(0, 1, 2).forEach { position ->
            val saved = listOf(row("A$position"), row("B$position"))
            if (position == 0) show(ui.copy(rows = saved)) else update(ui.copy(rows = saved))
            compose.onNode(isFocused()).assertExists()
            compose.press(Key.DirectionDown)
            compose.press(Key.DirectionRight, times = 2)
            assertFocused("B$position 2")
            val before = bounds(control("B$position 2"))

            update(ui.copy(rows = saved.toMutableList().apply { add(position, row("Late$position")) }))

            assertFocused("B$position 2")
            assertEquals(before, bounds(control("B$position 2")))
        }
    }

    @Test
    fun a_row_that_arrives_above_the_first_one_moves_nothing() {
        show(ui.copy(rows = listOf(row("List"))))
        val before = bounds(control("List 0"))

        updateRows(row("Recent"), row("List"))

        assertFocused("List 0")
        assertEquals(before, bounds(control("List 0")))
        compose.press(Key.DirectionUp)
        assertFocused("Recent 0")
    }

    @Test
    fun continue_card_plays_and_the_rest_open_details() {
        show()
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)

        assertEquals(listOf("resume Watching 0", "open New 0"), calls)
    }

    @Test
    fun a_continue_card_shows_how_much_is_left() {
        show()
        control("Watching 0").assertExists()
        compose.onNode(hasText("Watching 1") and hasText("Part 1, 9 min left")).assertIsDisplayed()
        spotlight("Part 0, 9 min left").assertIsDisplayed()

        val unknown = watching(0).let { it.copy(resume = it.resume!!.copy(durationMs = 0)) }
        updateRows(HomeRow("continue", "Continue watching", listOf(unknown)))
        spotlight("Part 0").assertIsDisplayed()
    }

    @Test
    fun hold_menus() {
        show(ui.copy(favorites = setOf(watching(1).url)))
        fun menu(vararg items: String) {
            compose.hold(Key.DirectionCenter)
            items.forEachIndexed { index, item ->
                if (index > 0) compose.press(Key.DirectionDown)
                assertFocused(item)
            }
        }
        menu("Resume episode", "Details", "Add to favorites", "Add to list", "Open on phone", "Remove from Continue watching")
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionRight)
        menu("Resume episode", "Details", "Remove from favorites")
        compose.press(Key.DirectionCenter)
        menu("Resume episode")
        compose.press(Key.DirectionCenter)

        compose.press(Key.DirectionDown)
        menu("Details", "Add to favorites", "Add to list", "Open on phone")
        compose.press(Key.DirectionDown)
        assertFocused("Open on phone")
        compose.press(Key.DirectionUp, times = 2)
        compose.press(Key.DirectionCenter)
        assertFocused("New 0")
        menu("Details")
        compose.press(Key.DirectionCenter)

        assertEquals(
            listOf("remove Watching 0", "favorite Watching 1 false", "resume Watching 1", "favorite New 0 true", "open New 0"),
            calls,
        )
    }

    @Test
    fun every_cover_has_add_to_list() {
        lists.put("Rainy days")
        show()
        fun add(card: String) {
            compose.hold(Key.DirectionCenter)
            control("Add to list").requestFocus()
            compose.press(Key.DirectionCenter)
            assertFocused("Rainy days")
            compose.press(Key.DirectionCenter)
            compose.pressBack()
            assertFocused(card)
        }
        add("Watching 0")
        compose.press(Key.DirectionDown)
        add("New 0")

        assertEquals(listOf("Watching 0", "New 0").map { "https://hoshi.example/$it" }, lists.urls("Rainy days"))
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun every_cover_opens_on_the_phone() {
        show()
        fun open(card: String) {
            compose.hold(Key.DirectionCenter)
            control("Open on phone").requestFocus()
            compose.press(Key.DirectionCenter)
            assertFocused("Done")
            compose.onNodeWithText("Scan with AnimeWorld").assertIsDisplayed()
            compose.press(Key.DirectionCenter)
            assertFocused(card)
        }
        open("Watching 0")
        compose.press(Key.DirectionDown)
        open("New 0")
        assertEquals(emptyList<String>(), calls)
    }

    // Its row on Home is the list
    @Test
    fun taking_a_title_off_the_list_it_was_held_in_keeps_the_panel_open() {
        lists.put("Rainy days", "https://hoshi.example/List 0")
        show(ui.copy(rows = listOf(row("List", 1), row("New"))))
        compose.hold(Key.DirectionCenter)
        control("Add to list").requestFocus()
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionCenter)
        assertEquals(emptyList<String>(), lists.urls("Rainy days"))
        updateRows(row("New"))

        assertFocused("Rainy days")
        compose.pressBack()
        assertFocused("New 0")
    }

    @Test
    fun a_list_that_is_locked_closes_the_panel_of_its_title() {
        lists.put("Rainy days", "https://hoshi.example/List 0")
        show(ui.copy(rows = listOf(row("List", 1), row("New"))))
        compose.hold(Key.DirectionCenter)
        control("Add to list").requestFocus()
        compose.press(Key.DirectionCenter)
        assertFocused("Rainy days")

        lists.lock("Rainy days")
        updateRows(row("New"))

        compose.onNodeWithText("List 0").assertDoesNotExist()
        assertFocused("New 0")
    }

    @Test
    fun home_rows_lead_to_the_list() {
        val showAll = ShowAll("rainy", card("List", "Rainy days", source = null).copy(description = "25 titles"))
        val list = row("List", 20).copy(showAll = showAll)
        show(ui.copy(rows = listOf(row("New"), list)))
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 19)
        assertFocused("List 19")

        compose.press(Key.DirectionRight)
        assertFocused("Show all")
        control("Show all").assertIsDisplayed()
        spotlight("Rainy days").assertIsDisplayed()
        spotlight("25 titles").assertIsDisplayed()
        compose.press(Key.DirectionRight)
        assertFocused("Show all")
        compose.press(Key.DirectionUp)
        assertFocused("New 0")
        compose.press(Key.DirectionDown)
        assertFocused("Show all")

        compose.press(Key.DirectionCenter)
        assertEquals(listOf("list rainy"), calls)
        control("List page").assertExists()
        compose.pressBack()
        assertFocused("Show all")

        // The list got shorter
        updateRows(row("New"), row("List", 20))
        assertFocused("List 19")
        // It got locked
        updateRows(row("New"))
        assertFocused("New 0")
    }

    @Test
    fun removing_the_focused_card_keeps_focus() {
        show(ui.copy(rows = listOf(watchingRow(3), row("New"), row("List"))))
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 9)
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight)

        updateRows(HomeRow("continue", "Continue watching", listOf(watching(0), watching(2))), row("New"), row("List"))
        assertFocused("Watching 2")

        // The last one of the row
        updateRows(watchingRow(1), row("New"), row("List"))
        assertFocused("Watching 0")

        // The only one, and the next row was left at its tenth card
        updateRows(row("New"), row("List"))
        assertFocused("New 9")
        control("New 9").assertIsDisplayed()
        assertEquals(rowsTop, bounds(compose.onNodeWithText("Row New")).top)

        // Rows that come later don't take focus back to where it was
        updateRows(watchingRow(3), row("New"), row("List"))
        assertFocused("New 9")
    }

    @Test
    fun removing_a_card_of_a_row_that_was_scrolled_keeps_the_next_one_in_view() {
        val cards = List(12) { watching(it) }
        show(ui.copy(rows = listOf(HomeRow("continue", "Continue watching", cards))))
        compose.press(Key.DirectionRight, times = 6)

        updateRows(HomeRow("continue", "Continue watching", cards - cards[6]))

        assertFocused("Watching 7")
        val card = bounds(control("Watching 7"))
        assertEquals("$card", 236.dp, card.width)
        assertTrue("$card", card.left >= TvSizes.ContentStart && card.right <= 960.dp - TvSizes.SafeX)
    }

    /** Twelve cards to go on with, focus on the one numbered [focused], and then the cards as [change] leaves them. */
    private fun reorder(focused: Int, change: (List<TitleCard>) -> List<TitleCard>): Pair<DpRect, DpRect> {
        val cards = List(12) { watching(it) }
        show(ui.copy(rows = listOf(HomeRow("continue", "Continue watching", cards), row("New"))))
        compose.press(Key.DirectionRight, times = focused)
        val before = bounds(control("Watching $focused"))

        updateRows(HomeRow("continue", "Continue watching", change(cards)), row("New"))

        assertFocused("Watching $focused")
        val after = bounds(control("Watching $focused"))
        assertEquals("$after", 236.dp, after.width)
        assertTrue("$after", after.left >= TvSizes.ContentStart && after.right <= 960.dp - TvSizes.SafeX)
        return before to after
    }

    @Test
    fun a_focused_card_that_moves_to_the_front_stays_in_view() {
        reorder(focused = 8) { listOf(it[8]) + (it - it[8]) }
        compose.press(Key.DirectionRight)
        assertFocused("Watching 0")

        // Back finds it at its new place too
        compose.press(Key.DirectionLeft)
        compose.runOnIdle { navigation.details(KmpItemModel("Other", "", "https://hoshi.example/other", "", Hoshi)) }
        compose.pressBack()
        assertFocused("Watching 8")
        control("Watching 8").assertIsDisplayed()
    }

    @Test
    fun a_card_that_gets_focus_while_the_row_is_still_moving_ends_up_in_view() {
        val cards = List(12) { watching(it) }
        show(ui.copy(rows = listOf(HomeRow("continue", "Continue watching", cards), row("New"))))
        compose.press(Key.DirectionRight, times = 8)

        compose.mainClock.autoAdvance = false
        ui = ui.copy(rows = listOf(HomeRow("continue", "Continue watching", listOf(cards[8]) + (cards - cards[8])), row("New")))
        compose.passTime(80)
        compose.press(Key.DirectionRight, times = 2)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        assertFocused("Watching 1")
        val card = bounds(control("Watching 1"))
        assertEquals("$card", 236.dp, card.width)
        assertTrue("$card", card.left >= TvSizes.ContentStart && card.right <= 960.dp - TvSizes.SafeX)
    }

    @Test
    fun a_focused_card_that_moves_to_the_end_stays_in_view() {
        reorder(focused = 2) { (it - it[2]) + it[2] }
        compose.press(Key.DirectionLeft)
        assertFocused("Watching 11")
    }

    @Test
    fun a_focused_card_stays_in_place_when_the_first_one_in_view_moves() {
        val (before, after) = reorder(focused = 8) { listOf(it[7]) + (it - it[7]) }
        assertEquals(before, after)
    }

    @Test
    fun a_focused_card_stays_in_place_when_a_new_one_comes_first() {
        val (before, after) = reorder(focused = 8) { listOf(watching(20)) + it }
        assertEquals(before, after)
    }

    @Test
    fun focus_goes_to_the_next_row_when_that_changes_again_behind_the_menu() {
        show(ui.copy(rows = listOf(row("A"), row("B"), row("C"))))
        compose.press(Key.DirectionDown, times = 2)
        compose.press(Key.DirectionRight)
        compose.pressBack()
        control("Home").assertIsFocused()

        updateRows(row("A"), row("B"))
        updateRows(row("A"), HomeRow("B", "Row B", row("B").cards.drop(1)))
        compose.press(Key.DirectionRight)

        assertFocused("B 1")
    }

    @Test
    fun removing_the_last_row_goes_to_the_one_above() {
        show()
        compose.press(Key.DirectionDown, times = 3)
        updateRows(watchingRow(), row("New"), row("Recent"))
        assertFocused("Recent 0")
        assertEquals(rowsTop, bounds(compose.onNodeWithText("Row Recent")).top)
    }

    @Test
    fun no_source_offers_extensions() {
        val none = home.copy(source = null, hasSources = false)
        show(none.copy(rows = listOf(row("List"))))
        assertFocused("List 0")
        compose.onNodeWithText("Get extensions").assertDoesNotExist()

        update(none.copy(rows = emptyList()))
        assertFocused("Get extensions")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("extensions"), calls)
    }

    @Test
    fun a_missing_source_is_not_reported_while_sources_load() {
        show(home.copy(rows = emptyList(), source = null, sourcesLoaded = false, hasSources = false))
        compose.onNodeWithText("Get extensions").assertDoesNotExist()
        compose.onNodeWithContentDescription("Loading").assertExists()
    }

    // Such as for the extensions
    @Test
    fun a_long_wait_for_what_is_saved_looks_like_one() {
        compose.mainClock.autoAdvance = false
        show(home)
        compose.onNodeWithContentDescription("Loading").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription("Loading").assertExists()

        compose.mainClock.autoAdvance = true
        updateRows(row("List"))
        compose.onNodeWithContentDescription("Loading").assertDoesNotExist()
        assertFocused("List 0")
    }

    @Test
    fun a_failed_source_does_not_hide_the_rest() {
        show(home.copy(rows = listOf(row("List")), failed = true))
        assertFocused("List 0")
        compose.onNodeWithText("Try again").assertDoesNotExist()

        update(home.copy(rows = emptyList(), failed = true))
        compose.onNodeWithText("Couldn't load Hoshi Stream").assertIsDisplayed()
        assertFocused("Try again")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("retry"), calls)

        update(home.copy(rows = emptyList(), loading = true))
        updateRows(row("Recent"))
        assertFocused("Recent 0")
    }

    @Test
    fun a_removed_extension_is_explained() {
        val card = card("New", "Old", source = null)
        show(ui.copy(rows = listOf(watchingRow(), HomeRow("New", "Row New", listOf(card)))))
        compose.press(Key.DirectionDown)
        update(ui.copy(resuming = ResumeState.NotInstalled(card)))

        compose.onNodeWithText("The extension for Old isn't installed").assertIsDisplayed()
        // The page fills the screen
        control("Browse").assertDoesNotExist()
        assertFocused("Get extensions")
        compose.press(Key.DirectionRight)
        assertFocused("Go back")
        press(Key.DirectionCenter)
        assertFocused("Old")
        control("Browse").assertExists()

        update(ui.copy(resuming = ResumeState.NotInstalled(card)))
        press(Key.DirectionCenter)
        assertEquals(listOf("cancel", "cancel", "extensions"), calls)
    }

    /** OK, once the page listens to it. */
    private fun press(key: Key) {
        compose.mainClock.advanceTimeBy(500)
        compose.press(key)
    }

    @Test
    fun resume_errors() {
        show()
        compose.press(Key.DirectionRight)
        val failed = ui.copy(resuming = ResumeState.Failed(watching(1)))

        update(failed)
        compose.onNodeWithText("Couldn't load Watching 1").assertIsDisplayed()
        assertFocused("Try again")
        press(Key.DirectionCenter)
        compose.press(Key.DirectionRight, times = 2)
        assertFocused("Go back")
        compose.press(Key.DirectionRight)
        assertFocused("Go back")
        press(Key.DirectionCenter)
        assertFocused("Watching 1")
        assertEquals(listOf("resume Watching 1", "cancel"), calls)

        update(failed)
        compose.pressBack()
        assertFocused("Watching 1")
        compose.onNodeWithText("Couldn't load Watching 1").assertDoesNotExist()

        update(failed)
        compose.press(Key.DirectionRight)
        press(Key.DirectionCenter)
        control("Loading episodes").assertIsFocused()
        compose.pressBack()
        assertFocused("Watching 1")

        calls.clear()
        update(ui.copy(resuming = ResumeState.EpisodeGone(watching(1))))
        assertEquals(listOf("open Watching 1"), calls)
        control("Loading episodes").assertIsFocused()
        compose.pressBack()
        assertFocused("Watching 1")
    }

    @Test
    fun a_loading_page_that_fails_moves_focus_to_its_first_button() {
        show()
        update(ui.copy(resuming = ResumeState.Loading(watching(0))))
        assertFocused("Cancel")
        val title = compose.onNodeWithText("Part 0").fetchSemanticsNode().id

        update(ui.copy(resuming = ResumeState.Failed(watching(0))))
        assertFocused("Try again")
        control("Cancel").assertDoesNotExist()
        // The same node, so the poster beside it wasn't built again either
        assertEquals(title, compose.onNodeWithText("Couldn't load Watching 0").fetchSemanticsNode().id)

        update(ui.copy(resuming = ResumeState.Loading(watching(0))))
        assertFocused("Cancel")

        update(ui.copy(resuming = ResumeState.NotInstalled(watching(0))))
        assertFocused("Get extensions")
        control("Cancel").assertDoesNotExist()
    }

    @Test
    fun back_and_cancel_end_the_loading_of_an_episode() {
        show()
        repeat(2) { round ->
            compose.mainClock.autoAdvance = false
            ui = ui.copy(resuming = ResumeState.Loading(watching(0)))
            compose.passTime(160)
            assertFocused("Cancel")
            // A quick second OK
            compose.press(Key.DirectionCenter)
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            // Moves that would leave the page
            listOf(Key.DirectionLeft, Key.DirectionDown).forEach { compose.press(it) }
            assertFocused("Cancel")
            assertEquals(round, calls.size)

            if (round == 0) compose.pressBack() else press(Key.DirectionCenter)

            assertFocused("Watching 0")
            compose.onNodeWithText("Cancel").assertDoesNotExist()
        }
        assertEquals(listOf("cancel", "cancel"), calls)
    }

    @Test
    fun moving_along_a_row_recomposes_no_other_card() {
        var reads = 0
        // Composing a cover asks whether it is a favorite
        show(ui.copy(rows = listOf(row("A", 6), row("B", 6)), favorites = object : AbstractSet<String>() {
            override val size get() = 0
            override fun iterator() = emptyList<String>().iterator()
            override fun contains(element: String) = false.also { reads++ }
        }))
        val before = reads
        assertTrue(before >= 12)

        compose.press(Key.DirectionRight, times = 3)
        compose.press(Key.DirectionDown)

        assertFocused("B 0")
        assertEquals(before, reads)
    }

    @Test
    fun the_page_keeps_to_the_layout() {
        show()
        assertEquals(TvSizes.SafeY, bounds(spotlight("Watching 0")).top)
        assertEquals(TvSizes.ContentStart, bounds(spotlight("Watching 0")).left)
        val wide = bounds(control("Watching 0"))
        assertEquals(236.dp, wide.width)
        assertEquals(96.dp, wide.height)
        compose.press(Key.DirectionRight, times = 4)
        assertTrue("${bounds(control("Watching 4"))}", bounds(control("Watching 4")).right <= 960.dp - TvSizes.SafeX)
        compose.press(Key.DirectionLeft, times = 5)
        control(TvDestination.Home.label).assertIsFocused()
    }

    @Test
    fun extensions_that_wait_for_the_user_are_not_called_missing() {
        show(home.copy(rows = emptyList(), source = null, hasSources = false, extensionsWait = true))
        compose.onNodeWithText("they don't run until you trust them", substring = true).assertExists()
        compose.onNodeWithText("Extensions connect the app", substring = true).assertDoesNotExist()
        assertFocused("Trust extensions")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("extensions"), calls)
    }
}
