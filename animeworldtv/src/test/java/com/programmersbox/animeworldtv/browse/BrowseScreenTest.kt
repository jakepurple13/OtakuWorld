package com.programmersbox.animeworldtv.browse

import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.titles.TestLists
import com.programmersbox.animeworldtv.titles.noListFit
import com.programmersbox.animeworldtv.ui.CoverColumnGap
import com.programmersbox.animeworldtv.ui.NoCover
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SecondList
import com.programmersbox.kmpuiviews.presentation.recent.BrowseList
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import org.junit.Assert.assertEquals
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
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class BrowseScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Source(
        override val serviceName: String,
        override val displayName: String,
        override val language: String? = null,
        override val secondList: SecondList = SecondList.Popular,
    ) : KmpApiService {
        override val baseUrl = "https://$serviceName.example"
    }

    private val hoshi = Source("hoshi", "Hoshi Stream", language = "en")
    private val kitsune = Source("kitsune", "Kitsune TV", language = "all")

    private fun covers(count: Int) = List(count) { cover(it) }
    private fun cover(n: Int) = KmpItemModel("Show $n", "", "https://hoshi.example/$n", "", hoshi)
    private fun info(source: KmpApiService) = KmpSourceInformation(source, source.serviceName, null, "package")

    private var ui by mutableStateOf(
        BrowseUi(source = hoshi, sources = listOf(info(hoshi), info(kitsune)), sourcesLoaded = true, items = covers(28))
    )

    private var cardSize by mutableStateOf(TvCardSize.Normal)
    private var fontScale by mutableStateOf(1f)
    private var isOpen by mutableStateOf(true)

    /** Every action, in order. */
    private val calls = mutableListOf<String>()

    private val actions = BrowseActions(
        open = { calls += "open ${it.title}" },
        setFavorite = { item, favorite -> calls += "favorite ${item.title} $favorite" },
        chooseSource = { calls += "source ${it.serviceName}" },
        chooseList = { calls += "list $it" },
        loadMore = { calls += "more" },
        search = { calls += "search" },
        reset = { calls += "reset" },
        getExtensions = { calls += "extensions" },
    )

    private val lists by lazy { TestLists(compose.activity) }

    private fun show(state: BrowseUi = ui) {
        ui = state
        val koin = koinApplication { modules(module {
            single { SharedCoverBitmaps() }
            single { lists.repository }
            single { noListFit() }
        }) }
        compose.setContent {
            val pages = rememberSaveableStateHolder()
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    TvTheme(cardSize = cardSize) { if (isOpen) pages.SaveableStateProvider("browse") { BrowseContent(ui, actions) } }
                }
            }
        }
    }

    private fun update(state: BrowseUi) {
        ui = state
        compose.waitForIdle()
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = control(text).assertIsFocused()

    /** Of the covers that are on screen, how many are as high up as the one with focus. */
    private fun columns(): Int {
        val top = compose.onNode(isFocused()).getBoundsInRoot().top
        return ui.items.count { item ->
            compose.onAllNodes(hasText(item.title) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() &&
                control(item.title).getBoundsInRoot().top == top
        }
    }

    @Test
    fun the_size_of_the_cards() {
        show(ui.copy(items = covers(60), canLoadMore = false))
        assertEquals(7, columns())
        compose.press(Key.DirectionDown, times = 4)
        compose.press(Key.DirectionRight, times = 3)
        assertFocused("Show 31")

        fun check(size: TvCardSize, columns: Int) {
            assertFocused("Show 31")
            val focused = control("Show 31").getBoundsInRoot()
            assertEquals(size.cover.width, focused.width)
            assertEquals("$size", columns, columns())
            assertTrue("$focused", focused.top >= 80.dp && focused.bottom <= 540.dp - TvSizes.SafeY)
            compose.press(Key.DirectionDown)
            assertFocused("Show ${31 + columns}")
            compose.press(Key.DirectionUp)
            assertFocused("Show 31")
        }
        listOf(TvCardSize.Large to 6, TvCardSize.Small to 8, TvCardSize.Normal to 7).forEach { (size, columns) ->
            cardSize = size
            compose.waitForIdle()
            check(size, columns)
        }
        // As in the app, where the size changes on another page
        listOf(TvCardSize.Small to 8, TvCardSize.Large to 6).forEach { (size, columns) ->
            isOpen = false
            compose.waitForIdle()
            cardSize = size
            isOpen = true
            compose.waitForIdle()
            check(size, columns)
        }
    }

    /** Where covers start, in a column of the page that has none with focus. */
    private fun coverTops(): List<Int> {
        val picture = compose.onRoot().captureToImage().toPixelMap()
        val x = compose.density.run { (TvSizes.ContentStart + (cardSize.cover.width + CoverColumnGap) * 2 + cardSize.cover.width / 2).roundToPx() }
        val covers = (0 until picture.height).filter { picture[x, it] == NoCover }
        return covers.filter { it - 1 !in covers }
    }

    // Big letters make the titles below the covers taller too
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun covers_come_to_where_their_places_were() {
        show(ui.copy(items = emptyList(), loading = true))
        TvCardSize.entries.forEach { size ->
            listOf(1f, 1.3f).forEach { scale ->
                cardSize = size
                fontScale = scale
                update(ui.copy(items = emptyList(), loading = true))
                val places = coverTops()
                assertTrue("$places", places.size >= 3)
                update(ui.copy(items = covers(28), loading = false))
                assertEquals("$size, $scale", places, coverTops())
            }
        }
    }

    @Test
    fun more_is_loaded_near_the_end_of_large_covers() {
        cardSize = TvCardSize.Large
        show(ui.copy(items = covers(24)))
        compose.press(Key.DirectionDown)
        assertEquals(emptyList<String>(), calls)
        compose.press(Key.DirectionDown)
        assertFocused("Show 12")
        assertEquals(listOf("more"), calls)
    }

    @Test
    fun first_cover_is_focused_once_items_load() {
        show(ui.copy(items = emptyList(), loading = true))
        assertFocused("Hoshi Stream")

        update(ui.copy(items = covers(28), loading = false))

        assertFocused("Show 0")
    }

    @Test
    fun items_that_load_late_do_not_take_focus_from_a_user_who_moved() {
        show(ui.copy(items = emptyList(), loading = true))
        compose.press(Key.DirectionRight)
        assertFocused("Recent")

        update(ui.copy(items = covers(28), loading = false))

        assertFocused("Recent")
    }

    @Test
    fun nearing_the_end_loads_more() {
        show()
        compose.press(Key.DirectionDown)
        assertEquals(emptyList<String>(), calls)

        // The third of four rows
        compose.press(Key.DirectionDown)
        assertFocused("Show 14")
        assertEquals(listOf("more"), calls)

        // Further along, with nothing new loaded
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionDown)
        assertEquals(listOf("more"), calls)

        update(ui.copy(items = covers(42)))
        compose.press(Key.DirectionDown)
        assertEquals(listOf("more", "more"), calls)
    }

    @Test
    fun a_failed_page_is_not_asked_for_again_while_focus_stays_near_the_end() {
        show()
        compose.press(Key.DirectionDown, times = 2)
        assertEquals(listOf("more"), calls)

        update(ui.copy(failed = true))
        compose.press(Key.DirectionRight, times = 3)
        assertFocused("Show 17")
        compose.press(Key.DirectionDown)
        control("Show 17").assertIsNotFocused()

        assertEquals(listOf("more"), calls)
    }

    @Test
    fun a_failed_page_is_asked_for_once_more_when_focus_leaves_the_end_and_comes_back() {
        show()
        compose.press(Key.DirectionDown, times = 2)
        update(ui.copy(failed = true))

        compose.press(Key.DirectionUp)
        assertEquals(listOf("more"), calls)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 2)

        assertFocused("Show 16")
        assertEquals(listOf("more", "more"), calls)
    }

    @Test
    fun a_failed_page_can_be_asked_for_again_when_every_row_is_near_the_end() {
        show(ui.copy(items = covers(14)))
        update(ui.copy(failed = true))
        compose.press(Key.DirectionRight)
        assertEquals(listOf("more"), calls)

        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)

        assertEquals(listOf("more", "more"), calls)
    }

    @Test
    fun nearing_the_end_while_a_page_loads_does_not_lose_the_next_one() {
        show(ui.copy(items = covers(14), loading = true))
        assertEquals(emptyList<String>(), calls)

        update(ui.copy(loading = false))
        compose.press(Key.DirectionRight)

        assertEquals(listOf("more"), calls)
    }

    @Test
    fun a_source_with_one_page_loads_no_more() {
        show(ui.copy(items = covers(14), canLoadMore = false))
        compose.press(Key.DirectionDown)

        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun no_source_offers_extensions() {
        show(BrowseUi(sourcesLoaded = true))
        assertFocused("Get extensions")

        compose.press(Key.DirectionCenter)

        assertEquals(listOf("extensions"), calls)
    }

    @Test
    fun a_missing_source_is_not_reported_while_sources_load() {
        show(BrowseUi(sourcesLoaded = false))

        compose.onNodeWithText("Get extensions").assertDoesNotExist()
        assertFocused("Sources")
    }

    @Test
    fun failed_load_offers_retry() {
        show(ui.copy(items = emptyList(), loading = true))
        update(ui.copy(loading = false, failed = true))
        assertFocused("Try again")

        compose.press(Key.DirectionCenter)
        assertEquals(listOf("reset"), calls)

        update(ui.copy(loading = true, failed = false))
        assertFocused("Hoshi Stream")
        update(ui.copy(items = covers(28), loading = false))
        assertFocused("Show 0")
    }

    @Test
    fun an_empty_list_offers_retry() {
        show(ui.copy(items = emptyList()))

        compose.onNodeWithText("Hoshi Stream has nothing here").assertExists()
        assertFocused("Try again")
    }

    @Test
    fun second_list_names_its_chip() {
        show()
        control("Recent").assertIsSelected()
        control("Popular").assertIsNotSelected()

        update(ui.copy(source = Source("a", "A", secondList = SecondList.All), list = BrowseList.Second))
        control("Popular").assertDoesNotExist()
        control("Recent").assertIsNotSelected()
        control("All").assertIsSelected()

        update(ui.copy(source = Source("b", "B", secondList = SecondList.SameAsRecent), list = BrowseList.Recent))
        listOf("Recent", "Popular", "All").forEach { control(it).assertDoesNotExist() }
    }

    @Test
    fun a_chip_switches_the_list_and_keeps_focus() {
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 2)
        assertFocused("Popular")

        compose.press(Key.DirectionCenter)
        assertEquals(listOf("list Second"), calls)

        update(ui.copy(list = BrowseList.Second, items = emptyList(), loading = true))
        update(ui.copy(items = covers(28), loading = false))
        assertFocused("Popular")
    }

    @Test
    fun the_last_chip_opens_search() {
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 3)
        assertFocused("Search")

        compose.press(Key.DirectionCenter)
        assertEquals(listOf("search"), calls)

        // Also for a source with one list, and focus stays
        update(ui.copy(source = Source("b", "B", secondList = SecondList.SameAsRecent)))
        assertFocused("Search")
        update(ui.copy(items = emptyList(), loading = true))
        update(ui.copy(items = covers(28), loading = false))
        assertFocused("Search")
        compose.press(Key.DirectionLeft)
        assertFocused("B")
    }

    @Test
    fun each_list_loads_more_of_its_own() {
        show(ui.copy(items = covers(14)))
        assertEquals(listOf("more"), calls)
        compose.press(Key.DirectionUp)

        // The same covers, but another list
        update(ui.copy(list = BrowseList.Second, gridState = LazyGridState()))
        compose.press(Key.DirectionDown)

        assertFocused("Show 0")
        assertEquals(listOf("more", "more"), calls)
    }

    /** Presses [key] with no frame in between, then lets the page settle. */
    private fun pressAtOnce(key: Key, times: Int) {
        compose.mainClock.autoAdvance = false
        compose.onRoot().performKeyInput {
            repeat(times) {
                keyDown(key)
                keyUp(key)
            }
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /** Presses [key] every two frames, while the page is still scrolling from the press before. */
    private fun pressWhileScrolling(key: Key, times: Int) {
        compose.mainClock.autoAdvance = false
        repeat(times) {
            compose.onRoot().performKeyInput {
                keyDown(key)
                keyUp(key)
            }
            compose.mainClock.advanceTimeBy(32)
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /** A TV keeps the focused row higher up than other devices do. */
    private fun scrollLikeATv() =
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)

    @Test
    fun fast_presses_keep_the_column() {
        scrollLikeATv()
        show(ui.copy(items = covers(140)))
        compose.press(Key.DirectionRight, times = 3)

        pressAtOnce(Key.DirectionDown, times = 4)
        assertFocused("Show 31")
        pressWhileScrolling(Key.DirectionDown, times = 8)
        assertFocused("Show 87")
        pressWhileScrolling(Key.DirectionUp, times = 6)
        assertFocused("Show 45")
        pressAtOnce(Key.DirectionUp, times = 6)
        assertFocused("Show 3")
    }

    @Test
    fun the_last_column_is_kept_when_the_next_row_was_never_on_screen() {
        show(ui.copy(items = covers(140)))
        compose.press(Key.DirectionRight, times = 6)

        compose.press(Key.DirectionDown, times = 10)
        assertFocused("Show 76")
        compose.press(Key.DirectionUp, times = 10)
        assertFocused("Show 6")
    }

    @Test
    fun holding_down_keeps_the_column_and_the_focused_cover_on_screen() {
        scrollLikeATv()
        show(ui.copy(items = covers(140)))
        compose.press(Key.DirectionRight, times = 3)

        // Repeats every 50 ms
        compose.onRoot().performKeyInput {
            keyDown(Key.DirectionDown)
            advanceEventTime(1_000)
        }
        val focused = compose.onNode(isFocused())
        val number = focused.fetchSemanticsNode().config[SemanticsProperties.Text].single().text.removePrefix("Show ").toInt()
        assertEquals(3, number % 7)
        assertTrue("only got to $number", number > 28)
        focused.assertIsDisplayed()
        compose.onRoot().performKeyInput { keyUp(Key.DirectionDown) }
    }

    @Test
    fun a_short_last_row_does_not_change_the_column() {
        show(ui.copy(items = covers(37)))
        compose.press(Key.DirectionRight, times = 3)

        pressAtOnce(Key.DirectionDown, times = 7)
        assertFocused("Show 36")

        pressAtOnce(Key.DirectionUp, times = 2)
        assertFocused("Show 24")
    }

    @Test
    fun left_and_right_change_the_column() {
        show(ui.copy(items = covers(37)))
        compose.press(Key.DirectionRight, times = 3)
        compose.press(Key.DirectionDown, times = 5)
        assertFocused("Show 36")

        // Also when they end on the cover they started from
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionRight)
        assertFocused("Show 36")
        compose.press(Key.DirectionUp)

        assertFocused("Show 29")
    }

    @Test
    fun ok_opens_a_cover() {
        show()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)

        assertEquals(listOf("open Show 1"), calls)
    }

    @Test
    fun hold_ok_opens_the_cover_menu() {
        show(ui.copy(favorites = setOf(cover(1).url)))

        compose.hold(Key.DirectionCenter)
        assertFocused("Details")
        compose.press(Key.DirectionDown)
        assertFocused("Add to favorites")
        compose.press(Key.DirectionCenter)
        assertFocused("Show 0")

        compose.press(Key.DirectionRight)
        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        assertFocused("Remove from favorites")
        compose.press(Key.DirectionCenter)

        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("favorite Show 0 true", "favorite Show 1 false", "open Show 1"), calls)
    }

    @Test
    fun every_cover_has_add_to_list() {
        lists.put("Rainy days")
        show()
        compose.press(Key.DirectionRight)
        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Add to list")
        compose.press(Key.DirectionCenter)
        assertFocused("Rainy days")
        compose.press(Key.DirectionCenter)
        compose.pressBack()

        assertEquals(listOf(cover(1).url), lists.urls("Rainy days"))
        assertFocused("Show 1")
    }

    @Test
    fun every_cover_opens_on_the_phone() {
        show()
        compose.press(Key.DirectionRight)
        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionDown, times = 3)
        assertFocused("Open on phone")
        compose.press(Key.DirectionCenter)
        assertFocused("Done")
        compose.pressBack()
        assertFocused("Show 1")
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun the_source_panel_marks_the_current_source_and_switches() {
        show(ui.copy(source = kitsune))
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionCenter)
        compose.onNode(isFocused() and hasText("Kitsune TV") and hasText("All languages")).assertIsSelected()

        compose.press(Key.DirectionUp)
        compose.onNode(isFocused() and hasText("Hoshi Stream") and hasText("English")).assert(!isSelected())
        compose.press(Key.DirectionCenter)

        assertEquals(listOf("source hoshi"), calls)
        assertFocused("Kitsune TV")
    }

    @Test
    fun the_source_panel_ends_with_more_extensions() {
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown, times = 5)
        assertFocused("Get more extensions")

        compose.press(Key.DirectionCenter)

        assertEquals(listOf("extensions"), calls)
    }

    @Test
    fun the_same_item_or_source_twice_shows_once() {
        show(ui.copy(items = covers(3) + covers(5), sources = listOf(info(hoshi), info(hoshi))))
        compose.onAllNodesWithText("Show 1").assertCountEquals(1)
        compose.press(Key.DirectionRight, times = 4)
        assertFocused("Show 4")

        compose.press(Key.DirectionUp)
        assertFocused("Search")
        compose.press(Key.DirectionLeft, times = 3)
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        assertFocused("Get more extensions")
    }

    @Test
    fun moving_between_covers_does_not_recompose_the_grid() {
        var reads = 0
        // Composing a cover asks whether it is a favorite
        show(ui.copy(favorites = object : AbstractSet<String>() {
            override val size get() = 1
            override fun iterator() = iterator { yield("https://hoshi.example/2") }
            override fun contains(element: String) = (element == "https://hoshi.example/2").also { reads++ }
        }))
        val before = reads
        assertTrue(before >= 14)

        compose.press(Key.DirectionRight, times = 3)

        assertFocused("Show 3")
        assertEquals(before, reads)
    }

    @Test
    fun the_grid_has_seven_columns_beside_the_menu() {
        show()
        control("Show 0").assertLeftPositionInRootIsEqualTo(TvSizes.ContentStart)
        control("Show 1").assertLeftPositionInRootIsEqualTo(TvSizes.ContentStart + 119.dp)
        control("Show 7").assertLeftPositionInRootIsEqualTo(TvSizes.ContentStart)
        assertEquals(20f, (control("Show 7").getBoundsInRoot().top - control("Show 0").getBoundsInRoot().bottom).value, .5f)
        control("Hoshi Stream").assertTopPositionInRootIsEqualTo(TvSizes.SafeY)
    }

    @Test
    fun extensions_that_wait_for_the_user_are_not_called_missing() {
        show(BrowseUi(sourcesLoaded = true, extensionsWait = true))
        compose.onNodeWithText("they don't run until you trust them", substring = true).assertExists()
        assertFocused("Trust extensions")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("extensions"), calls)
    }
}
