package com.programmersbox.manga.shared.translate

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class TranslateQueuePanelTest {

    private fun row(n: Int, state: ChapterTranslationUiState, done: Int = 0, total: Int = 20) =
        ChapterTranslateProgress("https://m/$n", "Chapter $n", "Starlight Witch", state, done, total)

    private val running = listOf(
        row(14, ChapterTranslationUiState.Translated("en"), 20, 20),
        row(15, ChapterTranslationUiState.Translating(7, 20), 7, 20),
        row(16, ChapterTranslationUiState.Queued(downloading = true), 0, 0),
        row(17, ChapterTranslationUiState.Queued()),
        row(18, ChapterTranslationUiState.Queued()),
    )

    @Test
    fun pill_runningCountsFinishedPlusOne_thenFailedOrTranslated() {
        assertNull(queuePill(emptyList()))
        assertEquals("Translating 2 of 5", queuePill(running)!!.label)
        assertEquals(
            "1 failed",
            queuePill(listOf(row(1, ChapterTranslationUiState.Translated("en"), 20, 20), row(2, ChapterTranslationUiState.Failed("x"), 3)))!!.label,
        )
        val done = List(4) { row(it, ChapterTranslationUiState.Translated("en"), 20, 20) }
        assertEquals("Translated 4", queuePill(done)!!.label)
        assertEquals(1f, queuePill(done)!!.progress)
        // 20 finished + 7 translated of 20 + 0 + 20 + 20 pages.
        assertEquals(27f / 80f, queuePill(running)!!.progress)
    }

    @Test
    fun pillCounts_rowsShowProgress_cancelCalls() = runComposeUiTest {
        val cancelled = mutableListOf<String>()
        var cleared = 0
        setContent {
            Box(Modifier.size(800.dp, 600.dp), contentAlignment = Alignment.TopEnd) {
                TranslateQueuePanel(running, onCancel = { cancelled += it }, onRetry = {}, onClearFinished = { cleared++ })
            }
        }
        onNodeWithContentDescription("Translating 2 of 5. Open queue").assertIsDisplayed()
        onNodeWithTag(TRANSLATE_QUEUE_PILL_TAG).performClick()

        onNodeWithTag(TRANSLATE_QUEUE_POPOVER_TAG).assertIsDisplayed()
        onNodeWithText("Translating chapters").assertIsDisplayed()
        onNodeWithText("One at a time").assertIsDisplayed()
        onNodeWithText("7 / 20").assertIsDisplayed()
        onNodeWithText("Translating").assertIsDisplayed()
        onNodeWithText("Downloading").assertIsDisplayed()
        onNodeWithText("Done · EN").assertIsDisplayed()
        onNodeWithText("Not kept after you quit").assertIsDisplayed()

        onNodeWithContentDescription("Cancel Chapter 15").performClick()
        assertEquals(listOf("https://m/15"), cancelled)
        onNodeWithContentDescription("Remove Chapter 14").performClick()
        assertEquals(listOf("https://m/15", "https://m/14"), cancelled)
        onNodeWithText("Clear finished").assertIsEnabled().performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun failedRow_retryCalls_pillTurnsToFailedEndState_clearDisabledWithoutFinished() = runComposeUiTest {
        val retried = mutableListOf<String>()
        var rows by mutableStateOf(listOf(row(15, ChapterTranslationUiState.Failed("Network timeout on page 8"), 7, 20)))
        setContent {
            Box(Modifier.size(800.dp, 600.dp), contentAlignment = Alignment.TopEnd) {
                TranslateQueuePanel(rows, onCancel = {}, onRetry = { retried += it }, onClearFinished = {})
            }
        }
        onNodeWithContentDescription("1 failed. Open queue").assertIsDisplayed()
        onNodeWithTag(TRANSLATE_QUEUE_PILL_TAG).performClick()
        onNodeWithText("Failed · Network timeout on page 8").assertIsDisplayed()
        onNodeWithText("7 / 20").assertIsDisplayed()
        onNodeWithText("Clear finished").assertIsNotEnabled()
        onNodeWithText("Retry").performClick()
        assertEquals(listOf("https://m/15"), retried)

        rows = emptyList()
        waitForIdle()
        onNodeWithTag(TRANSLATE_QUEUE_PILL_TAG).assertDoesNotExist()
    }
}
