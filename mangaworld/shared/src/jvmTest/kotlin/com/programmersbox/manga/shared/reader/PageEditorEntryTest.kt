package com.programmersbox.manga.shared.reader

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
        val notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Default))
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
}
