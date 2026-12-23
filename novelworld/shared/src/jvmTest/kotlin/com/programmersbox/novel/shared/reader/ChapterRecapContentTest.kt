package com.programmersbox.novel.shared.reader

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpuiviews.domain.aitext.AiEngineInfo
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChapterRecapContentTest {
    private val done = AiTextState.Done("They escaped.", AiEngineInfo("Fake", onDevice = true, destination = null))
    private var state by mutableStateOf<AiTextState>(AiTextState.Idle)
    private var shown by mutableStateOf(true)
    private var requests = 0

    private fun ComposeUiTest.show() = setContent {
        MaterialTheme {
            val holder = rememberSaveableStateHolder()
            if (shown) holder.SaveableStateProvider("bar") {
                ChapterRecapContent(chapterUrl = "ch2", previousNumber = "1", state = state, onRequest = { requests++ })
            }
        }
    }

    private fun ComposeUiTest.tapBar() = onAllNodes(hasClickAction()).onFirst().performClick()

    /** Leaves and comes back with only the saved state, as Android does after ending the app. */
    private fun ComposeUiTest.restore(restored: AiTextState) {
        waitForIdle()
        shown = false
        waitForIdle()
        state = restored
        shown = true
        waitForIdle()
    }

    @Test
    fun `tapping the bar requests a recap`() = runComposeUiTest {
        show()
        waitForIdle()
        assertEquals(0, requests)
        tapBar()
        waitForIdle()
        assertEquals(1, requests)
    }

    @Test
    fun `restored bar without a recap closes and starts nothing`() = runComposeUiTest {
        show()
        tapBar()
        restore(AiTextState.Idle)
        assertEquals(1, requests)
        // It was closed, so this tap opens it again
        tapBar()
        waitForIdle()
        assertEquals(2, requests)
    }

    @Test
    fun `restored bar keeps a finished recap open`() = runComposeUiTest {
        show()
        tapBar()
        restore(done)
        assertEquals(1, requests)
        onNodeWithText("They escaped.", substring = true).assertIsDisplayed()
    }
}
