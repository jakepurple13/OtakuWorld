package com.programmersbox.animeworldtv.shell

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.animeworldtv.browse.BrowseActions
import com.programmersbox.animeworldtv.browse.BrowseContent
import com.programmersbox.animeworldtv.browse.BrowseUi
import com.programmersbox.animeworldtv.details.DetailsContent
import com.programmersbox.animeworldtv.details.DetailsUi
import com.programmersbox.animeworldtv.details.IdleDetailsActions
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.titles.TestLists
import com.programmersbox.animeworldtv.titles.noListFit
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import kotlinx.coroutines.MainScope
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

/** The cover flies from Browse into Details and back. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class SharedCoverTest {

    /** The device's animation speed setting. */
    private val speed = object : MotionDurationScale {
        override var scaleFactor = 1f
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(ComposeUiTestConfig(effectContext = speed))

    private class Source(override val serviceName: String) : KmpApiService {
        override val baseUrl = "https://$serviceName.example"
    }

    private val hoshi = Source("hoshi")
    private val covers = List(140) { cover(it, hoshi) }
    private val actions = Navigation3Actions()

    private fun cover(n: Int, source: KmpApiService) = KmpItemModel("Show $n", "", "https://covers.example/$n", "", source)

    private fun details(item: KmpItemModel) = KmpInfoModel(
        item.title, "", item.url, "", listOf(KmpChapterModel("Part 1", "part", "", "", item.source)),
        emptyList(), emptyList(), item.source,
    )

    private fun show() {
        val gridState = LazyGridState()
        val browse = BrowseActions(
            open = { actions.details(it) },
            setFavorite = { _, _ -> },
            chooseSource = {},
            chooseList = {},
            loadMore = {},
            search = {},
            reset = {},
            getExtensions = {},
        )
        val pages = entryProvider<NavKey> {
            entry<Screen.RecentScreen> {
                BrowseContent(BrowseUi(source = hoshi, sourcesLoaded = true, items = covers, gridState = gridState), browse)
            }
            entry<Screen.DetailsScreen.Details>(metadata = FullScreenMetadata) { key ->
                val number = key.title.removePrefix("Show ").toInt()
                val item = if (key.source == "hoshi") covers[number] else cover(number, Source(key.source))
                DetailsContent(DetailsUi(item, details(item)), IdleDetailsActions)
            }
        }
        val koin = koinApplication { modules(module {
            single<InAppNotifier> { DefaultInAppNotifier(MainScope()) }
            single { SharedCoverBitmaps() }
            single { TestLists(compose.activity).repository }
            single { noListFit() }
        }) }
        compose.setContent { KoinIsolatedContext(koin) { TvTheme { TvShell(actions, EpisodeLoader(), pages) } } }
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())

    /** Where a cover of Details is now. Its size tells it from the ones in Browse. */
    private fun detailsCover(): Rect {
        val density = compose.density.density
        val isIt = SemanticsMatcher("is the cover of Details") {
            it.layoutInfo.width == (120 * density).toInt() && it.layoutInfo.height == (178 * density).toInt()
        }
        val node = compose.onAllNodes(isIt, useUnmergedTree = true).fetchSemanticsNodes().first()
        return Rect(node.positionInRoot / density, node.boundsInRoot.size / density)
    }

    private fun halfway() {
        compose.mainClock.autoAdvance = false
        compose.press(Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(48)
    }

    private fun finish() {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test
    fun the_cover_flies_from_its_place_in_the_grid() {
        show()
        compose.press(Key.DirectionRight, times = 5)
        val start = control("Show 5").fetchSemanticsNode().positionInRoot / compose.density.density

        halfway()
        val flying = detailsCover()
        finish()
        val end = detailsCover()

        assertEquals(48f, end.left, 1f)
        assertTrue("$start, $flying, $end", flying.left > end.left + 20 && flying.left < start.x)
        assertTrue("$start, $flying, $end", flying.width < end.width)
    }

    @Test
    fun back_returns_to_a_cover_that_was_scrolled_to() {
        show()
        compose.press(Key.DirectionRight, times = 3)
        compose.press(Key.DirectionDown, times = 9)
        compose.press(Key.DirectionCenter)
        control("Play episode 1").assertIsFocused()
        control("Show 66").assertDoesNotExist()

        compose.pressBack()

        control("Show 66").assertIsFocused()
        control("Show 66").assertIsDisplayed()
        control("Play episode 1").assertDoesNotExist()
    }

    @Test
    fun the_flying_cover_ignores_the_remote() {
        show()
        halfway()
        control("Show 0").assertExists()

        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionLeft)
        finish()

        assertEquals(2, actions.backStack.size)
        control("Show 0").assertDoesNotExist()
        control("Play episode 1").assertIsFocused()
    }

    @Test
    fun back_while_the_cover_flies_returns_to_it() {
        show()
        compose.press(Key.DirectionRight)
        halfway()

        compose.pressBack()
        finish()

        control("Show 1").assertIsFocused()
        control("Play episode 1").assertDoesNotExist()
    }

    @Test
    fun a_title_without_its_cover_on_screen_opens_in_place() {
        show()
        // Not on screen, and one with the same address from another source
        listOf(covers[139], cover(1, Source("kitsune"))).forEach { item ->
            compose.mainClock.autoAdvance = false
            compose.runOnIdle { actions.details(item) }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(80)
            assertEquals(48f, detailsCover().left, 1f)
            finish()
            control("Play episode 1").assertIsFocused()

            compose.pressBack()
            control("Show 0").assertIsFocused()
        }
    }

    @Test
    fun nothing_hangs_with_animations_turned_off() {
        speed.scaleFactor = 0f
        show()
        compose.press(Key.DirectionRight)

        compose.press(Key.DirectionCenter)
        control("Play episode 1").assertIsFocused()
        control("Show 1").assertDoesNotExist()
        assertEquals(48f, detailsCover().left, 1f)

        compose.pressBack()
        control("Show 1").assertIsFocused()
        control("Play episode 1").assertDoesNotExist()
    }
}
