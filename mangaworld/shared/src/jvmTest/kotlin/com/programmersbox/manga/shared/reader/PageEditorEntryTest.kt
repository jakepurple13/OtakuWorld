package com.programmersbox.manga.shared.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import kotlinx.coroutines.awaitCancellation
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.programmersbox.manga.shared.pageeditor.PageEditorState
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

@OptIn(ExperimentalTestApi::class)
class PageEditorEntryTest {

    @Test
    fun itemIndexAt_picks_item_under_pointer() {
        val items = listOf(VisibleItem(0, 0, 500), VisibleItem(1, 520, 500))
        assertEquals(0, itemIndexAt(10f, items, viewportStartOffset = 0))
        assertEquals(1, itemIndexAt(600f, items, viewportStartOffset = 0))
    }

    @Test
    fun pageAt_returns_null_for_transition_and_gap() {
        val items = listOf(VisibleItem(0, 0, 500), VisibleItem(1, 520, 500))
        assertNull(itemIndexAt(510f, items, viewportStartOffset = 0))
        assertNull(listOf<PageItem>(PageItem.ChapterTransition(1, 0)).pageAt(0))
        val pages = listOf<PageItem>(PageItem.Page("a", 0, 0))
        assertNull(pages.pageAt(null))
        assertNull(pages.pageAt(99))
        assertEquals(PageItem.Page("a", 0, 0), pages.pageAt(0))
    }

    @Test
    fun itemIndexAt_accounts_for_content_padding() {
        val items = listOf(VisibleItem(0, 0, 500))
        assertNull(itemIndexAt(50f, items, viewportStartOffset = -100))
        assertEquals(0, itemIndexAt(150f, items, viewportStartOffset = -100))
    }

    @Test
    fun mostVisibleIndex_prefers_larger_visible_part() {
        val items = listOf(VisibleItem(0, -400, 500), VisibleItem(1, 120, 500), VisibleItem(2, 640, 500))
        assertEquals(1, mostVisibleIndex(items, viewportStart = 0, viewportEnd = 1000))
    }

    @Test
    fun mostVisibleIndex_ties_pick_first() {
        val items = listOf(VisibleItem(0, 0, 500), VisibleItem(1, 500, 500))
        assertEquals(0, mostVisibleIndex(items, viewportStart = 0, viewportEnd = 1000))
        assertNull(mostVisibleIndex(emptyList(), viewportStart = 0, viewportEnd = 1000))
    }

    @Test
    fun openEditor_load_failure_shows_error_and_no_editor() = runComposeUiTest {
        val notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)))
        var done = 0
        val request = PageEditRequest(PageItem.Page("https://x/p.png", 0, 4), TransformOrigin.Center, PageEditMode.Edit)
        setContent {
            PageEditorHost(
                request = request,
                title = "Hollow Lantern",
                chapterName = "c112",
                headers = emptyMap(),
                copyToClipboard = false,
                onDone = { done++ },
                notifier = notifier,
                load = { Result.failure<ImageBitmap>(IllegalStateException("404")) },
            )
        }
        waitForIdle()
        assertEquals(1, done)
        val banner = notifier.banners.value.single()
        assertEquals("Couldn't open page 5", banner.title)
        assertEquals("404", banner.subtitle)
        onNodeWithTag("editor_canvas").assertDoesNotExist()
        notifier.dismissAll()
    }

    private fun ComposeUiTest.hostOverCounter(
        load: suspend (String) -> Result<ImageBitmap>,
        onPress: () -> Unit,
    ) {
        val notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)))
        val request = PageEditRequest(PageItem.Page("https://x/p.png", 0, 0), TransformOrigin.Center, PageEditMode.Edit)
        setContent {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().testTag("reader").clickable { onPress() })
                PageEditorHost(
                    request = request,
                    title = "T",
                    chapterName = null,
                    headers = emptyMap(),
                    copyToClipboard = false,
                    onDone = {},
                    notifier = notifier,
                    load = load,
                )
            }
        }
    }

    @Test
    fun loading_scrim_blocks_presses_to_reader() = runComposeUiTest {
        var presses = 0
        hostOverCounter(load = { awaitCancellation() }, onPress = { presses++ })
        onNodeWithTag("reader").performTouchInput { click(center) }
        onNodeWithTag("reader").performTouchInput { click(Offset(2f, 2f)) }
        waitForIdle()
        assertEquals(0, presses)
    }

    @Test
    fun open_editor_blocks_presses_to_reader() = runComposeUiTest {
        var presses = 0
        hostOverCounter(load = { Result.success(ImageBitmap(200, 300)) }, onPress = { presses++ })
        waitForIdle()
        onNodeWithTag("editor_canvas").assertExists()
        // Corners: safe-drawing inset / toolbar gaps, outside the editor's own controls
        onNodeWithTag("reader").performTouchInput { click(Offset(2f, 2f)) }
        onNodeWithTag("reader").performTouchInput { click(Offset(width - 2f, height - 2f)) }
        onNodeWithTag("reader").performTouchInput { click(center) }
        waitForIdle()
        assertEquals(0, presses)
    }

    @Test
    fun tool_button_tap_with_slight_movement_selects_tool() = runComposeUiTest {
        hostOverCounter(load = { Result.success(ImageBitmap(200, 300)) }, onPress = {})
        waitForIdle()
        onNodeWithTag("tool_Eraser").performTouchInput {
            down(center)
            moveBy(Offset(4f, 2f))
            up()
        }
        waitForIdle()
        onNodeWithTag("tool_Eraser").assertIsSelected()
    }

    @Test
    fun escape_while_loading_cancels_once() = runComposeUiTest {
        val notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)))
        var done = 0
        val request = PageEditRequest(PageItem.Page("https://x/p.png", 0, 0), TransformOrigin.Center, PageEditMode.Edit)
        setContent {
            PageEditorHost(
                request = request,
                title = "T",
                chapterName = null,
                headers = emptyMap(),
                copyToClipboard = false,
                onDone = { done++ },
                notifier = notifier,
                load = { awaitCancellation() },
            )
        }
        waitForIdle()
        onNodeWithTag("page_loading").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertEquals(1, done)
    }

    @Test
    fun host_reuses_passed_in_editor_state_across_recreation() = runComposeUiTest {
        val notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)))
        val request = PageEditRequest(PageItem.Page("https://x/p.png", 0, 0), TransformOrigin.Center, PageEditMode.Edit)
        // Stands in for ReadViewModel, which outlives the composition on a configuration change
        var held by mutableStateOf<PageEditorState?>(null)
        var generation by mutableStateOf(0)
        var created = 0
        setContent {
            key(generation) {
                PageEditorHost(
                    request = request,
                    title = "T",
                    chapterName = null,
                    headers = emptyMap(),
                    copyToClipboard = false,
                    onDone = {},
                    editorState = held,
                    onEditorStateCreated = {
                        created++
                        held = it
                    },
                    notifier = notifier,
                    load = { Result.success(ImageBitmap(200, 300)) },
                )
            }
        }
        waitForIdle()
        val state = assertNotNull(held)
        state.placeText(Offset(10f, 10f))
        waitForIdle()
        onNodeWithText("1 edit · 200×300").assertExists()

        // New composition, new image instance: the held state and its edit come back
        generation++
        waitForIdle()
        onNodeWithTag("editor_canvas").assertExists()
        onNodeWithText("1 edit · 200×300").assertExists()
        assertSame(state, held)
        assertEquals(1, created)
    }
}
