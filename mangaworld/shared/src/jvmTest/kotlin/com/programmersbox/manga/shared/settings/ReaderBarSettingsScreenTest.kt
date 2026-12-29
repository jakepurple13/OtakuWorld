package com.programmersbox.manga.shared.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.programmersbox.manga.shared.settings.readerbar.BarDragState
import com.programmersbox.manga.shared.settings.readerbar.DragSource
import com.programmersbox.manga.shared.settings.readerbar.DragZone
import com.programmersbox.manga.shared.settings.readerbar.barDraggable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.datastore.mangasettings.ReaderBarStyle
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.manga.shared.reader.bar.ReaderBarTags
import com.programmersbox.manga.shared.settings.readerbar.ReaderBarSettingsContent
import com.programmersbox.manga.shared.settings.readerbar.ReaderBarSettingsTags
import com.programmersbox.mangasettings.ReaderBarDevice
import com.programmersbox.mangasettings.defaultReaderBarLayout
import com.programmersbox.datastore.createProtobuf
import com.programmersbox.mangasettings.MangaNewSettingsHandling
import com.programmersbox.mangasettings.MangaNewSettingsSerializer
import com.programmersbox.manga.shared.settings.readerbar.ReaderBarSettingsHost
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import androidx.compose.ui.test.onRoot
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(
    ExperimentalTestApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3WindowSizeClassApi::class,
)
class ReaderBarSettingsScreenTest {
    private val phoneDefault = defaultReaderBarLayout(ReaderBarDevice.Phone, hidePages = false)

    /** Six counted items: the default plus Bookmark. */
    private val sixItems = phoneDefault.copy(items = phoneDefault.items + ReaderBarItem.Bookmark)

    /** [layout] is what the screen shows; [stored] is the saved value edits apply to. */
    private class Screen {
        var layout by mutableStateOf(ReaderBarLayout())
        var stored = ReaderBarLayout()
        val messages = mutableListOf<String>()
    }

    /** [live] false keeps the shown layout stale, as before the store emits. */
    private fun ComposeUiTest.show(
        initial: ReaderBarLayout = phoneDefault,
        devices: List<ReaderBarDevice> = listOf(ReaderBarDevice.Phone, ReaderBarDevice.Tablet),
        hidePages: Boolean = false,
        live: Boolean = true,
        bottomInset: Dp = 0.dp,
    ): Screen {
        val screen = Screen().apply { layout = initial; stored = initial }
        setContent {
            MaterialExpressiveTheme {
                CompositionLocalProvider(
                    LocalReducedMotionOverride provides true,
                    LocalNavHostPadding provides PaddingValues(0.dp),
                    LocalWindowSizeClass provides WindowSizeClass.calculateFromSize(DpSize(400.dp, 900.dp)),
                ) {
                    ReaderBarSettingsContent(
                        device = devices.first(),
                        devices = devices,
                        layout = screen.layout,
                        onDeviceChange = {},
                        onEdit = { edit ->
                            edit(screen.stored).also {
                                screen.stored = it.layout
                                if (live) screen.layout = it.layout
                            }
                        },
                        onMessage = { screen.messages += it },
                        editPageSupported = false,
                        translateToolsSupported = false,
                        hidePages = hidePages,
                        bottomInsets = WindowInsets(bottom = bottomInset),
                    )
                }
            }
        }
        return screen
    }

    private fun ComposeUiTest.customAction(node: SemanticsNodeInteraction, label: String) {
        val actions = node.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        val action = actions.firstOrNull { it.label == label }
            ?: error("No \"$label\" action; has ${actions.map { it.label }}")
        runOnIdle { action.action() }
        waitForIdle()
    }

    private fun ComposeUiTest.chip(item: ReaderBarItem) =
        onNodeWithTag(ReaderBarSettingsTags.chip(item)).performScrollTo()

    private fun ComposeUiTest.center(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot.center

    /** Mouse drag from [node] to [to] (root coordinates). */
    private fun ComposeUiTest.mouseDrag(node: SemanticsNodeInteraction, to: Offset) {
        val topLeft = node.fetchSemanticsNode().boundsInRoot.topLeft
        node.performMouseInput {
            moveTo(center)
            press()
            moveTo(center + Offset(30f, 0f))
            moveTo(to - topLeft)
            moveTo(to - topLeft + Offset(1f, 0f))
            release()
        }
        waitForIdle()
    }

    /** Touch drag: long-press to pick up, then move to [to] (root coordinates). */
    private fun ComposeUiTest.touchDrag(node: SemanticsNodeInteraction, to: Offset) {
        val topLeft = node.fetchSemanticsNode().boundsInRoot.topLeft
        node.performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveTo(to - topLeft)
            moveTo(to - topLeft + Offset(1f, 0f))
            up()
        }
        waitForIdle()
    }

    private fun ComposeUiTest.barItem(item: ReaderBarItem, index: Int) = onNodeWithTag(ReaderBarTags.item(item, index))

    @Test
    fun touchLongPressReordersBar() = runComposeUiTest {
        val screen = show()
        val chapters = center(barItem(ReaderBarItem.Chapters, 2))
        val pages = center(barItem(ReaderBarItem.Pages, 3))
        touchDrag(barItem(ReaderBarItem.Previous, 0), Offset((chapters.x + pages.x) / 2, chapters.y))
        assertEquals(
            listOf(ReaderBarItem.Next, ReaderBarItem.Chapters, ReaderBarItem.Previous, ReaderBarItem.Pages, ReaderBarItem.Translate),
            screen.stored.items,
        )
    }

    @Test
    fun dragBarToMore() = runComposeUiTest {
        val screen = show()
        mouseDrag(barItem(ReaderBarItem.Pages, 3), center(onNodeWithText("Drop here to tuck into ⋯")))
        assertEquals(listOf(ReaderBarItem.Pages), screen.stored.more)
        assertFalse(ReaderBarItem.Pages in screen.stored.items)
    }

    @Test
    fun twoDragsInARowUseTheNewLayout() = runComposeUiTest {
        // Full bar; Exit sorts after Page grid in Available, so Page grid's chip (and its gesture) stays the same.
        val full = phoneDefault.copy(items = phoneDefault.items + ReaderBarItem.Exit)
        val screen = show(initial = full)
        mouseDrag(barItem(ReaderBarItem.Exit, 5), center(onNodeWithTag(ReaderBarSettingsTags.Count)))
        assertFalse(ReaderBarItem.Exit in screen.stored.items)

        val pageGrid = chip(ReaderBarItem.PageGrid)
        mouseDrag(pageGrid, center(barItem(ReaderBarItem.Previous, 0)))
        assertEquals(ReaderBarItem.PageGrid, screen.stored.items.first(), screen.stored.toString())
        assertTrue(screen.messages.isEmpty())
    }

    @Test
    fun dragChipOntoBar() = runComposeUiTest {
        val screen = show()
        val bookmark = chip(ReaderBarItem.Bookmark)
        val previous = center(onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Previous, 0)))
        val next = center(onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Next, 1)))
        mouseDrag(bookmark, Offset((previous.x + next.x) / 2, previous.y))
        assertEquals(
            listOf(ReaderBarItem.Previous, ReaderBarItem.Bookmark, ReaderBarItem.Next),
            screen.stored.items.take(3),
        )
        assertTrue(screen.messages.isEmpty())
    }

    @Test
    fun dragOffBarRemoves() = runComposeUiTest {
        val screen = show()
        mouseDrag(onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Pages, 3)), center(onNodeWithTag(ReaderBarSettingsTags.Count)))
        assertFalse(ReaderBarItem.Pages in screen.stored.items)
        chip(ReaderBarItem.Pages).assertExists()
    }

    @Test
    fun dragSeventhRefused() = runComposeUiTest {
        val screen = show(initial = sixItems)
        val settings = chip(ReaderBarItem.Settings)
        val previous = center(onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Previous, 0)))
        mouseDrag(settings, previous)
        assertEquals(sixItems, screen.stored)
        assertEquals(listOf("Bar is full (6 max)"), screen.messages)
    }

    @Test
    fun onlyUsableDevicesShown() {
        runComposeUiTest {
            show(initial = defaultReaderBarLayout(ReaderBarDevice.Desktop, false), devices = listOf(ReaderBarDevice.Desktop))
            onNodeWithTag(ReaderBarSettingsTags.device(ReaderBarDevice.Phone)).assertDoesNotExist()
            onNodeWithText("Desktop layout").assertExists()
        }
        runComposeUiTest {
            show()
            onNodeWithTag(ReaderBarSettingsTags.device(ReaderBarDevice.Phone)).assertExists()
            onNodeWithTag(ReaderBarSettingsTags.device(ReaderBarDevice.Tablet)).assertExists()
            onNodeWithTag(ReaderBarSettingsTags.device(ReaderBarDevice.Desktop)).assertDoesNotExist()
        }
    }

    @Test
    fun tapChipAdds() = runComposeUiTest {
        val screen = show()
        chip(ReaderBarItem.Bookmark).performClick()
        waitForIdle()
        assertEquals(ReaderBarItem.Bookmark, screen.stored.items.last())
        onNodeWithTag(ReaderBarSettingsTags.Count).assertTextEquals("6 / 6")
    }

    @Test
    fun fullBarSendsToMoreOrRefuses() {
        runComposeUiTest {
            val screen = show(initial = sixItems)
            chip(ReaderBarItem.Settings).performClick()
            waitForIdle()
            assertTrue(ReaderBarItem.Settings in screen.stored.more)
            assertEquals(listOf("Bar is full, Settings went to More"), screen.messages)
        }
        runComposeUiTest {
            val off = sixItems.copy(moreMenuOff = true)
            val screen = show(initial = off)
            chip(ReaderBarItem.Settings).performClick()
            waitForIdle()
            assertEquals(listOf("Bar is full (6 max)"), screen.messages)
            assertEquals(off, screen.stored)
        }
    }

    @Test
    fun moreSwitchOffClears() = runComposeUiTest {
        val screen = show(initial = phoneDefault.copy(more = listOf(ReaderBarItem.Settings)))
        onNodeWithText("Shown behind ⋯ at the end of the bar. Off: no ⋯, only what fits on the bar.").assertExists()
        onNodeWithTag(ReaderBarSettingsTags.MoreSwitch).performScrollTo().performClick()
        waitForIdle()
        assertTrue(screen.stored.moreMenuOff)
        assertTrue(screen.stored.more.isEmpty())
        onNodeWithText("Shown behind ⋯ at the end of the bar. Off: no ⋯, only what fits on the bar.").assertDoesNotExist()
        chip(ReaderBarItem.Settings).assertExists()
    }

    @Test
    fun presetAndResetApply() = runComposeUiTest {
        val screen = show(hidePages = true)
        onNodeWithTag(ReaderBarSettingsTags.preset("Split")).performScrollTo().performClick()
        waitForIdle()
        assertEquals(ReaderBarStyle.Split, screen.stored.style)
        onNodeWithText("Reset").performClick()
        waitForIdle()
        assertEquals(defaultReaderBarLayout(ReaderBarDevice.Phone, hidePages = true), screen.stored)
    }

    @Test
    fun customActionsMoveItems() = runComposeUiTest {
        val screen = show()
        customAction(onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Next, 1)), "Move left")
        assertEquals(listOf(ReaderBarItem.Next, ReaderBarItem.Previous), screen.stored.items.take(2))

        customAction(onNodeWithTag(ReaderBarTags.item(ReaderBarItem.Next, 0)), "Remove")
        assertFalse(ReaderBarItem.Next in screen.stored.items)
        chip(ReaderBarItem.Next).assertExists()

        customAction(chip(ReaderBarItem.Settings), "Move to More")
        assertTrue(ReaderBarItem.Settings in screen.stored.more)
    }

    @Test
    fun positionOnlyForToolbarAndSplit() = runComposeUiTest {
        show()
        onNodeWithText("Left").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Right").assertIsNotEnabled()
        onNodeWithText("Toolbar").performClick()
        onNodeWithText("Left").assertIsEnabled()
    }

    @Test
    fun quickEditsAllLand() = runComposeUiTest {
        val screen = show(live = false)
        chip(ReaderBarItem.Bookmark).performClick()
        chip(ReaderBarItem.Settings).performClick()
        waitForIdle()
        assertEquals(phoneDefault.items + ReaderBarItem.Bookmark, screen.stored.items)
        assertEquals(listOf(ReaderBarItem.Settings), screen.stored.more)
    }

    @Test
    fun presetsSkipItemsTheReaderCantShow() = runComposeUiTest {
        val screen = show()
        onNodeWithTag(ReaderBarSettingsTags.preset("Translator")).performScrollTo().performClick()
        waitForIdle()
        assertEquals(listOf(ReaderBarItem.Previous, ReaderBarItem.Translate, ReaderBarItem.Next), screen.stored.items)
        assertFalse(ReaderBarItem.Compare in screen.stored.more || ReaderBarItem.Bubbles in screen.stored.more)
    }

    @Test
    fun loadingKeepsTopBarAndDevicePicker() = runComposeUiTest {
        var layout by mutableStateOf<ReaderBarLayout?>(null)
        setContent {
            MaterialExpressiveTheme {
                CompositionLocalProvider(
                    LocalReducedMotionOverride provides true,
                    LocalNavHostPadding provides PaddingValues(0.dp),
                ) {
                    ReaderBarSettingsContent(
                        device = ReaderBarDevice.Tablet,
                        devices = listOf(ReaderBarDevice.Phone, ReaderBarDevice.Tablet),
                        layout = layout,
                        onDeviceChange = {},
                        onEdit = { edit -> edit(phoneDefault) },
                        onMessage = {},
                        editPageSupported = false,
                        translateToolsSupported = false,
                        hidePages = false,
                    )
                }
            }
        }
        // Still loading: the top bar and device picker stay, Reset waits, the editor isn't drawn.
        onNodeWithText("Reader bar").assertExists()
        onNodeWithTag(ReaderBarSettingsTags.device(ReaderBarDevice.Phone)).assertExists()
        onNodeWithTag(ReaderBarSettingsTags.device(ReaderBarDevice.Tablet)).assertExists()
        onNodeWithText("Reset").assertIsNotEnabled()
        onAllNodesWithTag(ReaderBarSettingsTags.Count).assertCountEquals(0)

        layout = phoneDefault
        waitForIdle()
        onNodeWithText("Reset").assertIsEnabled()
        onNodeWithTag(ReaderBarSettingsTags.Count).assertExists()
    }

    @Test
    fun noPickupWhileTheLastDropLands() = runComposeUiTest {
        val drag = BarDragState()
        val drops = mutableListOf<DragSource>()
        val source = DragSource(ReaderBarItem.Bookmark, DragZone.Available, 0)
        setContent {
            Box(Modifier.size(200.dp)) {
                Box(Modifier.size(40.dp).testTag("chip").barDraggable(drag, source, onDrop = { s, _, _ -> drops += s }))
            }
        }
        fun dragChip() = onNodeWithTag("chip").performMouseInput {
            moveTo(center)
            press()
            moveTo(center + Offset(30f, 0f))
            moveTo(center + Offset(120f, 0f))
            release()
        }

        // The last drop is still landing: a new drag never picks up.
        drag.dropping = true
        dragChip()
        waitForIdle()
        assertEquals(null, drag.dragging)
        assertEquals(emptyList(), drops)

        // Once it has landed, the same drag picks up and drops.
        drag.dropping = false
        dragChip()
        waitForIdle()
        assertEquals(listOf(source), drops)
    }

    @Test
    fun deviceSwitchEditsOnlyThatDevice() = runComposeUiTest {
        val file = File.createTempFile("manga-settings-test", ".preferences_pb").also {
            it.delete()
            it.deleteOnExit()
        }
        val handling = MangaNewSettingsHandling(createProtobuf(serializer = MangaNewSettingsSerializer, fileName = file.absolutePath))
        fun stored(d: ReaderBarDevice) = runBlocking { handling.readerBarLayout(d).first() }
        setContent {
            MaterialExpressiveTheme {
                CompositionLocalProvider(
                    LocalReducedMotionOverride provides true,
                    LocalNavHostPadding provides PaddingValues(0.dp),
                ) {
                    ReaderBarSettingsHost(
                        mangaSettingsHandling = handling,
                        devices = listOf(ReaderBarDevice.Phone, ReaderBarDevice.Tablet),
                        startDevice = ReaderBarDevice.Phone,
                        editPageSupported = false,
                        translateToolsSupported = false,
                        onMessage = {},
                    )
                }
            }
        }
        waitUntil { onAllNodesWithTag(ReaderBarSettingsTags.device(ReaderBarDevice.Tablet)).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag(ReaderBarSettingsTags.device(ReaderBarDevice.Tablet)).performClick()
        waitUntil { onAllNodesWithTag(ReaderBarSettingsTags.chip(ReaderBarItem.Bookmark)).fetchSemanticsNodes().isNotEmpty() }
        chip(ReaderBarItem.Bookmark).performClick()
        waitUntil { ReaderBarItem.Bookmark in stored(ReaderBarDevice.Tablet).items }
        assertEquals(phoneDefault, stored(ReaderBarDevice.Phone))
    }

    @Test
    fun translateIsLeftOutWhereTheReaderCannotTranslate() = runComposeUiTest {
        val file = File.createTempFile("manga-settings-test", ".preferences_pb").also {
            it.delete()
            it.deleteOnExit()
        }
        val handling = MangaNewSettingsHandling(createProtobuf(serializer = MangaNewSettingsSerializer, fileName = file.absolutePath))
        fun stored() = runBlocking { handling.readerBarLayout(ReaderBarDevice.Phone).first() }
        assertTrue(ReaderBarItem.Translate in stored().items)
        setContent {
            MaterialExpressiveTheme {
                CompositionLocalProvider(
                    LocalReducedMotionOverride provides true,
                    LocalNavHostPadding provides PaddingValues(0.dp),
                ) {
                    ReaderBarSettingsHost(
                        mangaSettingsHandling = handling,
                        devices = listOf(ReaderBarDevice.Phone),
                        startDevice = ReaderBarDevice.Phone,
                        editPageSupported = false,
                        translateToolsSupported = false,
                        onMessage = {},
                        translateSupported = false,
                    )
                }
            }
        }
        waitUntil { onAllNodesWithTag(ReaderBarSettingsTags.Count).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag(ReaderBarSettingsTags.Count).assertTextEquals("4 / 6")
        chip(ReaderBarItem.Bookmark).performClick()
        waitUntil { ReaderBarItem.Bookmark in stored().items }
        assertEquals(phoneDefault.items - ReaderBarItem.Translate + ReaderBarItem.Bookmark, stored().items)
    }

    @Test
    fun emptyBarShowsAPlaceholderThatOpensASlot() = runComposeUiTest {
        val screen = show(initial = ReaderBarLayout(items = emptyList(), moreMenuOff = true))
        onNodeWithText("Drag buttons here").assertExists()
        onAllNodesWithTag(ReaderBarTags.Surface).assertCountEquals(0)

        val target = center(onNodeWithText("Drag buttons here"))
        val bookmark = chip(ReaderBarItem.Bookmark)
        val topLeft = bookmark.fetchSemanticsNode().boundsInRoot.topLeft
        bookmark.performMouseInput {
            moveTo(center)
            press()
            moveTo(center + Offset(30f, 0f))
            moveTo(target - topLeft)
            moveTo(target - topLeft + Offset(1f, 0f))
        }
        waitForIdle()
        // Hovering opens a slot on a bar surface.
        onAllNodesWithTag(ReaderBarTags.Surface).assertCountEquals(1)
        bookmark.performMouseInput { release() }
        waitForIdle()
        assertEquals(listOf(ReaderBarItem.Bookmark), screen.stored.items)

        // Tapping a chip still adds.
        chip(ReaderBarItem.Settings).performClick()
        waitForIdle()
        assertEquals(listOf(ReaderBarItem.Bookmark, ReaderBarItem.Settings), screen.stored.items)
    }

    @Test
    fun draggingNearTheBottomEdgeScrolls() = runComposeUiTest {
        show()
        fun countTop() = onNodeWithTag(ReaderBarSettingsTags.Count).fetchSemanticsNode().boundsInRoot.top
        val before = countTop()
        val rootHeight = onRoot().fetchSemanticsNode().size.height
        val previous = barItem(ReaderBarItem.Previous, 0)
        val topLeft = previous.fetchSemanticsNode().boundsInRoot.topLeft
        val start = center(previous)
        val edge = Offset(start.x, rootHeight - 10f)
        previous.performMouseInput {
            moveTo(start - topLeft)
            press()
            moveTo(start - topLeft + Offset(30f, 0f))
            moveTo(edge - topLeft)
        }
        // Holding at the edge keeps frames coming, so step the clock by hand rather than wait for idle.
        mainClock.autoAdvance = false
        mainClock.advanceTimeBy(1000)
        val held = countTop()
        // The ghost stays under the pointer while the content scrolls beneath it.
        // Unclipped: near the window's bottom the ghost hangs past it.
        val ghost = onNodeWithTag(ReaderBarSettingsTags.Ghost).getUnclippedBoundsInRoot()
        val ghostY = (ghost.top + ghost.bottom).value / 2 * density.density
        assertTrue(abs(ghostY - edge.y) < 2f, "ghost centre $ghostY pointer $edge")
        previous.performMouseInput { release() }
        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(held < before - 50f, "before $before held $held")
    }

    @Test
    fun addToBarActionOverflowsLikeATap() = runComposeUiTest {
        val screen = show(initial = sixItems)
        customAction(chip(ReaderBarItem.Settings), "Add to bar")
        assertTrue(ReaderBarItem.Settings in screen.stored.more)
        assertEquals(listOf("Bar is full, Settings went to More"), screen.messages)
    }

    @Test
    fun actionsTargetTheItemWhenTheShownLayoutIsStale() = runComposeUiTest {
        // The shown layout stays stale, so its indices no longer match the stored one.
        val screen = show(live = false)
        customAction(barItem(ReaderBarItem.Previous, 0), "Remove")
        customAction(barItem(ReaderBarItem.Chapters, 2), "Remove")
        assertEquals(listOf(ReaderBarItem.Next, ReaderBarItem.Pages, ReaderBarItem.Translate), screen.stored.items)

        customAction(barItem(ReaderBarItem.Translate, 4), "Move left")
        assertEquals(listOf(ReaderBarItem.Next, ReaderBarItem.Translate, ReaderBarItem.Pages), screen.stored.items)
    }

    /** Mouse-drags the first bar item to [to] (root px) and leaves it held there. */
    private fun ComposeUiTest.holdDragAt(to: Offset): SemanticsNodeInteraction {
        val previous = barItem(ReaderBarItem.Previous, 0)
        val topLeft = previous.fetchSemanticsNode().boundsInRoot.topLeft
        val start = center(previous)
        previous.performMouseInput {
            moveTo(start - topLeft)
            press()
            moveTo(start - topLeft + Offset(30f, 0f))
            moveTo(to - topLeft)
        }
        return previous
    }

    @Test
    fun autoScrollZoneSitsAboveTheNavBar() = runComposeUiTest {
        show(bottomInset = 100.dp)
        fun countTop() = onNodeWithTag(ReaderBarSettingsTags.Count).fetchSemanticsNode().boundsInRoot.top
        val before = countTop()
        val rootHeight = onRoot().fetchSemanticsNode().size.height
        // 24dp above the nav bar: inside the edge zone, though 124dp above the window's bottom.
        val held = holdDragAt(Offset(center(barItem(ReaderBarItem.Previous, 0)).x, rootHeight - with(density) { 124.dp.toPx() }))
        mainClock.autoAdvance = false
        mainClock.advanceTimeBy(1000)
        val after = countTop()
        held.performMouseInput { release() }
        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(after < before - 50f, "before $before after $after")
    }

    @Test
    fun autoScrollResumesWhenTheListGrows() = runComposeUiTest {
        val screen = show(initial = phoneDefault.copy(moreMenuOff = true))
        fun countTop() = onNodeWithTag(ReaderBarSettingsTags.Count).fetchSemanticsNode().boundsInRoot.top
        val rootHeight = onRoot().fetchSemanticsNode().size.height
        val held = holdDragAt(Offset(center(barItem(ReaderBarItem.Previous, 0)).x, rootHeight - 10f))
        mainClock.autoAdvance = false
        // Long enough to reach the end of the list.
        mainClock.advanceTimeBy(5000)
        val atEnd = countTop()
        // The More section opens, so there is more list to scroll into.
        screen.layout = phoneDefault
        mainClock.advanceTimeBy(2000)
        val after = countTop()
        held.performMouseInput { release() }
        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(after < atEnd - 20f, "at end $atEnd after growing $after")
    }
}
