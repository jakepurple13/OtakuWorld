package com.programmersbox.manga.shared.reader.bar

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.datastore.mangasettings.ReaderBarStyle
import com.programmersbox.mangasettings.ReaderBarDevice
import com.programmersbox.mangasettings.defaultReaderBarLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3ExpressiveApi::class)
class ReaderBarUiTest {

    private val state = ReaderBarState(
        chapterNumber = "12", chapterCount = "40", currentPage = 2, pages = 20,
        previousEnabled = true, nextEnabled = true, translateOn = false,
    )

    private fun androidx.compose.ui.test.ComposeUiTest.show(layout: ReaderBarLayout, state: ReaderBarState = this@ReaderBarUiTest.state, actions: ReaderBarActions = ReaderBarActions()) =
        setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                MaterialExpressiveTheme {
                    ReaderBar(layout = layout, state = state, actions = actions, showBlur = false, isAmoledMode = false)
                }
            }
        }

    @Test
    fun showsItemsInOrder() = runComposeUiTest {
        val layout = defaultReaderBarLayout(ReaderBarDevice.Phone, hidePages = false)
        show(layout)
        val xs = layout.items.mapIndexed { i, item ->
            onNodeWithTag(ReaderBarTags.item(item, i)).assertExists().getUnclippedBoundsInRoot().left
        }
        assertEquals(xs.sorted(), xs)
    }

    @Test
    fun hidesLabelsWhenAsked() = runComposeUiTest {
        show(ReaderBarLayout(items = listOf(ReaderBarItem.Previous), moreMenuOff = true, hideLabels = true))
        onNodeWithText("Previous").assertDoesNotExist()
        onNodeWithContentDescription("Previous").assertExists()
    }

    @Test
    fun moreMenuOpensWithItems() = runComposeUiTest {
        var settings = 0
        val layout = ReaderBarLayout(items = listOf(ReaderBarItem.Previous), more = listOf(ReaderBarItem.Bookmark, ReaderBarItem.Settings))
        show(layout, actions = ReaderBarActions(onSettings = { settings++ }))
        onNodeWithTag(ReaderBarTags.More).performClick()
        onNodeWithText("Settings").assertExists().performClick()
        assertEquals(1, settings)
    }

    @Test
    fun moreMenuOffHasNoMore() = runComposeUiTest {
        show(ReaderBarLayout(items = listOf(ReaderBarItem.Previous), moreMenuOff = true))
        onNodeWithTag(ReaderBarTags.More).assertDoesNotExist()
    }

    @Test
    fun hidesItemsPlatformLacks() = runComposeUiTest {
        val layout = ReaderBarLayout(
            items = listOf(ReaderBarItem.EditPage, ReaderBarItem.Compare, ReaderBarItem.Pages), moreMenuOff = true,
        )
        show(layout)
        onNodeWithTag(ReaderBarTags.item(ReaderBarItem.EditPage, 0)).assertDoesNotExist()
        onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Compare, 1)).assertDoesNotExist()
        onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Pages, 2)).assertExists()
    }

    @Test
    fun emptyLayoutDrawsNothing() = runComposeUiTest {
        show(ReaderBarLayout(items = emptyList(), moreMenuOff = true))
        onAllNodesWithTag(ReaderBarTags.Surface).assertCountEquals(0)
    }

    @Test
    fun splitMakesTwoSurfaces() = runComposeUiTest {
        val items = listOf(ReaderBarItem.Previous, ReaderBarItem.Gap, ReaderBarItem.Next)
        show(ReaderBarLayout(items = items, moreMenuOff = true, style = ReaderBarStyle.Split))
        onAllNodesWithTag(ReaderBarTags.Surface).assertCountEquals(2)
    }

    @Test
    fun barMakesOneSurface() = runComposeUiTest {
        val items = listOf(ReaderBarItem.Previous, ReaderBarItem.Gap, ReaderBarItem.Next)
        show(ReaderBarLayout(items = items, moreMenuOff = true, style = ReaderBarStyle.Bar))
        onAllNodesWithTag(ReaderBarTags.Surface).assertCountEquals(1)
    }

    @Test
    fun toolbarShowsItems() = runComposeUiTest {
        show(ReaderBarLayout(items = listOf(ReaderBarItem.Previous, ReaderBarItem.Next), style = ReaderBarStyle.Toolbar))
        onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Next, 1)).assertExists()
        onNodeWithTag(ReaderBarTags.More).assertExists()
    }

    @Test
    fun translateHoldOpensOptions() = runComposeUiTest {
        var options = 0
        show(
            ReaderBarLayout(items = listOf(ReaderBarItem.Translate), moreMenuOff = true),
            actions = ReaderBarActions(onTranslateOptions = { options++ }),
        )
        onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Translate, 0)).performTouchInput { longClick() }
        assertTrue(options >= 1)
    }
}
