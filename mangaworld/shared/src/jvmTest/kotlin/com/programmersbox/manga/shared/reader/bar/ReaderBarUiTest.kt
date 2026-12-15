package com.programmersbox.manga.shared.reader.bar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.mangasettings.ReaderBarAlign
import kotlin.test.assertTrue
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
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
import com.programmersbox.mangasettings.isSeparator
import kotlin.test.Test
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.test.assertEquals
import androidx.compose.ui.unit.Dp
import kotlin.math.abs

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
        onNodeWithTag(ReaderBarTags.More).assertDoesNotExist()
    }

    @Test
    fun defaultLayoutHasNoMore() = runComposeUiTest {
        show(ReaderBarLayout(items = listOf(ReaderBarItem.Previous), more = emptyList(), moreMenuOff = false))
        onNodeWithTag(ReaderBarTags.More).assertDoesNotExist()
    }

    @Test
    fun toolbarHidesLabelsWhenAsked() = runComposeUiTest {
        show(ReaderBarLayout(items = listOf(ReaderBarItem.Previous), style = ReaderBarStyle.Toolbar, hideLabels = true))
        onNodeWithText("Previous").assertDoesNotExist()
        onNodeWithContentDescription("Previous").assertExists()
    }

    @Test
    fun toolbarShowsLabels() = runComposeUiTest {
        show(ReaderBarLayout(items = listOf(ReaderBarItem.Previous), style = ReaderBarStyle.Toolbar))
        onNodeWithText("Previous").assertExists()
    }

    @Test
    fun translateKeepsItsDescription() = runComposeUiTest {
        show(ReaderBarLayout(items = listOf(ReaderBarItem.Translate), moreMenuOff = true))
        onNodeWithContentDescription("Translate page").assertExists()
    }

    @Test
    fun singleSplitIslandFollowsAlign() = runComposeUiTest {
        val layout = ReaderBarLayout(
            items = listOf(ReaderBarItem.Previous, ReaderBarItem.Next), moreMenuOff = true,
            style = ReaderBarStyle.Split, align = ReaderBarAlign.End,
        )
        show(layout)
        val bounds = onNodeWithTag(ReaderBarTags.Surface).getUnclippedBoundsInRoot()
        val root = onRoot().getUnclippedBoundsInRoot()
        assertEquals(root.right, bounds.right)
    }

    @Test
    fun splitPresetFitsPhoneWidth() = runComposeUiTest {
        val layout = ReaderBarLayout(
            items = listOf(ReaderBarItem.Previous, ReaderBarItem.Chapters, ReaderBarItem.Gap, ReaderBarItem.Pages, ReaderBarItem.Next),
            more = listOf(ReaderBarItem.Settings), style = ReaderBarStyle.Split,
        )
        setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                MaterialExpressiveTheme {
                    Box(Modifier.width(360.dp)) {
                        ReaderBar(layout = layout, state = state, actions = ReaderBarActions(), showBlur = false, isAmoledMode = false)
                    }
                }
            }
        }
        val root = onRoot().getUnclippedBoundsInRoot()
        val islands = onAllNodesWithTag(ReaderBarTags.Surface)
        islands.assertCountEquals(2)
        (0..1).forEach {
            val b = islands[it].getUnclippedBoundsInRoot()
            assertTrue(b.left >= root.left && b.right <= root.right, "island $it $b outside $root")
        }
        // Chapters text fits inside its item
        val text = onNodeWithText("#12/40", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val item = onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Chapters, 1)).getUnclippedBoundsInRoot()
        assertTrue(text.left >= item.left && text.right <= item.right, "text $text item $item")
    }

    /** Six counted items plus ⋯ on a 360dp phone: every item and ⋯ sits inside a bar surface and takes a click. */
    private fun androidx.compose.ui.test.ComposeUiTest.assertFullBarFits(layout: ReaderBarLayout) {
        val clicks = mutableListOf<String>()
        val actions = ReaderBarActions(
            onPrevious = { clicks += "Previous" },
            onNext = { clicks += "Next" },
            onChapters = { clicks += "Chapters" },
            onPages = { clicks += "Pages" },
            onBookmark = { clicks += "Bookmark" },
            onSettings = { clicks += "Settings" },
        )
        setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                MaterialExpressiveTheme {
                    Box(Modifier.width(360.dp).testTag("phone")) {
                        ReaderBar(layout = layout, state = state, actions = actions, showBlur = false, isAmoledMode = false)
                    }
                }
            }
        }
        val root = onNodeWithTag("phone").getUnclippedBoundsInRoot()
        val surfaces = onAllNodesWithTag(ReaderBarTags.Surface).fetchSemanticsNodes().map { it.boundsInRoot }
        val tags = layout.items.mapIndexedNotNull { i, item -> if (item.isSeparator) null else ReaderBarTags.item(item, i) } +
            ReaderBarTags.More
        tags.forEach { tag ->
            val b = onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue(b.left >= root.left && b.right <= root.right, "$tag $b outside root $root")
            val inSurface = surfaces.any { s ->
                b.left.value >= s.left / density.density - 0.5f && b.right.value <= s.right / density.density + 0.5f
            }
            assertTrue(inSurface, "$tag $b outside every surface $surfaces")
            assertTrue(b.right - b.left >= 36.dp, "$tag $b squeezed below 36dp")
        }
        layout.items.forEachIndexed { i, item ->
            if (!item.isSeparator) onNodeWithTag(ReaderBarTags.item(item, i)).performClick()
        }
        assertEquals(layout.items.filterNot { it.isSeparator }.map { it.name }, clicks)
        onNodeWithTag(ReaderBarTags.More).performClick()
        onNodeWithText("Reload").assertExists()
    }

    @Test
    fun fullToolbarFitsPhoneWidth() = runComposeUiTest {
        assertFullBarFits(
            ReaderBarLayout(
                items = listOf(
                    ReaderBarItem.Previous, ReaderBarItem.Chapters, ReaderBarItem.Pages,
                    ReaderBarItem.Next, ReaderBarItem.Bookmark, ReaderBarItem.Settings,
                ),
                more = listOf(ReaderBarItem.Reload), style = ReaderBarStyle.Toolbar,
            )
        )
    }

    @Test
    fun fullBarFitsPhoneWidth() = runComposeUiTest {
        assertFullBarFits(
            ReaderBarLayout(
                items = listOf(
                    ReaderBarItem.Previous, ReaderBarItem.Chapters, ReaderBarItem.Pages,
                    ReaderBarItem.Next, ReaderBarItem.Bookmark, ReaderBarItem.Settings,
                ),
                more = listOf(ReaderBarItem.Reload), style = ReaderBarStyle.Bar,
            )
        )
    }

    @Test
    fun fullSplitFitsPhoneWidth() = runComposeUiTest {
        assertFullBarFits(
            ReaderBarLayout(
                items = listOf(
                    ReaderBarItem.Previous, ReaderBarItem.Chapters, ReaderBarItem.Bookmark, ReaderBarItem.Gap,
                    ReaderBarItem.Pages, ReaderBarItem.Settings, ReaderBarItem.Next,
                ),
                more = listOf(ReaderBarItem.Reload), style = ReaderBarStyle.Split,
            )
        )
    }

    @Test
    fun translateHoldOpensOptions() = runComposeUiTest {
        var options = 0
        show(
            ReaderBarLayout(items = listOf(ReaderBarItem.Translate), moreMenuOff = true),
            actions = ReaderBarActions(onTranslateOptions = { options++ }),
        )
        onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Translate, 0)).performTouchInput { longClick() }
        assertEquals(1, options)
    }

    @Test
    fun translateInMoreOffersOptionsAnchoredOnMore() = runComposeUiTest {
        var open by mutableStateOf(false)
        val layout = ReaderBarLayout(items = listOf(ReaderBarItem.Previous), more = listOf(ReaderBarItem.Translate))
        show(
            layout,
            actions = ReaderBarActions(
                onTranslateOptions = { open = true },
                translateOptions = { if (open) Text("options-popover") },
            ),
        )
        onNodeWithTag(ReaderBarTags.More).performClick()
        onNodeWithText("Translate").assertExists()
        onNodeWithText("Translation options").assertExists().performClick()
        waitForIdle()
        onNodeWithText("options-popover", useUnmergedTree = true).assertExists()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.width(tag: String): Dp =
        onNodeWithTag(tag).getUnclippedBoundsInRoot().let { it.right - it.left }

    @Test
    fun splitIslandMakesRoomForAWideDivider() = runComposeUiTest {
        val layout = ReaderBarLayout(
            items = listOf(ReaderBarItem.Previous, ReaderBarItem.Divider, ReaderBarItem.Next, ReaderBarItem.Gap, ReaderBarItem.Pages),
            moreMenuOff = true, style = ReaderBarStyle.Split,
        )
        setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                MaterialExpressiveTheme {
                    Box(Modifier.width(800.dp)) {
                        ReaderBar(
                            layout = layout, state = state, actions = ReaderBarActions(), showBlur = false, isAmoledMode = false,
                            dividerWidth = 24.dp,
                        )
                    }
                }
            }
        }
        // The left island holds the 24dp divider, yet its items are as wide as the right island's.
        val pages = width(ReaderBarTags.item(ReaderBarItem.Pages, 4))
        listOf(ReaderBarTags.item(ReaderBarItem.Previous, 0), ReaderBarTags.item(ReaderBarItem.Next, 2)).forEach { tag ->
            val w = width(tag)
            assertTrue(abs((w - pages).value) < 1f, "$tag is $w, Pages is $pages")
        }
    }

    @Test
    fun splitIslandGrowsWithTheOpeningSlot() = runComposeUiTest {
        val layout = ReaderBarLayout(
            items = listOf(ReaderBarItem.Previous, ReaderBarItem.Next, ReaderBarItem.Gap, ReaderBarItem.Pages),
            moreMenuOff = true, style = ReaderBarStyle.Split,
        )
        var open by mutableStateOf<Int?>(null)
        setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                MaterialExpressiveTheme {
                    Box(Modifier.width(800.dp)) {
                        ReaderBar(
                            layout = layout, state = state, actions = ReaderBarActions(), showBlur = false, isAmoledMode = false,
                            openSlotAt = open,
                        )
                    }
                }
            }
        }
        fun left() = onAllNodesWithTag(ReaderBarTags.Surface)[0].getUnclippedBoundsInRoot().let { it.right - it.left }
        val closed = left()
        mainClock.autoAdvance = false
        open = 1
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        val early = left()
        mainClock.autoAdvance = true
        waitForIdle()
        val opened = left()
        assertTrue(opened - closed > 50.dp, "closed $closed opened $opened")
        // Two frames in, the island has only started to grow rather than jumping to its full width.
        assertTrue(early - closed < (opened - closed) / 2, "closed $closed early $early opened $opened")
    }

    @Test
    fun splitIslandShrinksAtOnceWhenTheSlotCloses() = runComposeUiTest {
        val layout = ReaderBarLayout(
            items = listOf(ReaderBarItem.Previous, ReaderBarItem.Next, ReaderBarItem.Gap, ReaderBarItem.Pages),
            moreMenuOff = true, style = ReaderBarStyle.Split,
        )
        var open by mutableStateOf<Int?>(null)
        setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                MaterialExpressiveTheme {
                    Box(Modifier.width(800.dp)) {
                        ReaderBar(
                            layout = layout, state = state, actions = ReaderBarActions(), showBlur = false, isAmoledMode = false,
                            openSlotAt = open,
                        )
                    }
                }
            }
        }
        fun left() = onAllNodesWithTag(ReaderBarTags.Surface)[0].getUnclippedBoundsInRoot().let { it.right - it.left }
        val closed = left()
        open = 1
        waitForIdle()
        mainClock.autoAdvance = false
        open = null
        mainClock.advanceTimeByFrame()
        // The very first frame without the slot already drops its share.
        assertEquals(closed, left())
        mainClock.autoAdvance = true
    }
}
