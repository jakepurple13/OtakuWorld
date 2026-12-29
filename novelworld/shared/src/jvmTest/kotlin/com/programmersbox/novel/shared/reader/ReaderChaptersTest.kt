package com.programmersbox.novel.shared.reader

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.telemetry.events.ReadingSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ReaderChaptersTest {
    private val fixture = ReadViewModelFixture()
    private lateinit var vm: ReadViewModel
    private var textSize by mutableIntStateOf(16)
    private var closed = false

    private val longText = (1..200).joinToString("") { "<p>Line $it</p>" }

    @AfterTest
    fun tearDown() = close()

    private fun close() {
        if (!closed) fixture.close()
        closed = true
    }

    private fun ComposeUiTest.show(chapter: Int = 0) {
        vm = fixture.viewModel(chapter)
        setContent {
            MaterialTheme {
                ReaderChapters(vm, rememberReaderPage(vm), textSize, viewportHeight = 600.dp, Modifier.requiredSize(400.dp, 600.dp))
            }
        }
    }

    private fun ComposeUiTest.awaitText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    /** Closing the reader sends what was read. */
    private fun ComposeUiTest.endReached(): Boolean {
        waitForIdle()
        close()
        return fixture.analytics.events.filterIsInstance<ReadingSession>().single().reachedEnd
    }

    @Test
    fun `an empty html chapter says so`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(html(""))) }
        show()
        awaitText("This chapter is empty")
        onNodeWithText("The source returned no text or images.").assertIsDisplayed()
        assertFalse(endReached())
    }

    @Test
    fun `an error shows its message and Retry loads again`() = runComposeUiTest {
        fixture.onLoad = { flow { error("Could not reach site.example") } }
        show()
        awaitText("Couldn't load this chapter")
        onNodeWithText("Could not reach site.example").assertIsDisplayed()
        fixture.onLoad = { flowOf(listOf(html("<p>text</p>"))) }
        onNodeWithText("Retry").performClick()
        awaitText("text")
        onNodeWithText("Retry").assertDoesNotExist()
        // Retry is not a tap on the page
        assertTrue(vm.showInfo)
    }

    @Test
    fun `an html source shows that it is loading`() = runComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        fixture.onLoad = { flow { gate.await(); emit(listOf(html("<p>text</p>"))) } }
        show()
        onNodeWithContentDescription("Loading…").assertExists()
        gate.complete(Unit)
        awaitText("text")
        onNodeWithContentDescription("Loading…").assertDoesNotExist()
    }

    @Test
    fun `a tap on the text shows and hides the bars`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(html("<p>text</p>"))) }
        show()
        awaitText("text")
        onNodeWithText("text").performClick()
        assertFalse(vm.showInfo)
        onNodeWithText("text").performClick()
        assertTrue(vm.showInfo)
    }

    @Test
    fun `plain text keeps the full width and its tap`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(KmpStorage(link = "<b>x</b>"))) }
        show()
        awaitText("<b>x</b>")
        onNodeWithText("<b>x</b>").assertHasClickAction().performClick()
        assertFalse(vm.showInfo)
        with(onNodeWithText("<b>x</b>").getUnclippedBoundsInRoot()) { assertEquals(384.dp, right - left) }
    }

    @Test
    fun `the end counts only at the bottom of a long chapter`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(html(longText))) }
        show()
        awaitText("Line 1")
        onNodeWithText("Line 200").performScrollTo()
        onNodeWithText("Last Chapter Reached").performScrollTo()
        assertTrue(endReached())
    }

    @Test
    fun `the end of a long plain chapter counts too`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(KmpStorage(link = "line\n".repeat(200)))) }
        show()
        waitUntil(timeoutMillis = 5_000) { !vm.isLoadingPages }
        onNodeWithText("Last Chapter Reached").performScrollTo()
        assertTrue(endReached())
    }

    @Test
    fun `opening a long chapter does not reach its end`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(html(longText))) }
        show()
        awaitText("Line 1")
        assertFalse(endReached())
    }

    @Test
    fun `text arriving on a loading page scrolled to its bottom does not reach the end`() = runComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        fixture.onLoad = { flow { gate.await(); emit(listOf(html(longText))) } }
        show()
        // The recap bar makes the loading page higher than the window
        awaitText("PREVIOUSLY, IN CH. 2")
        onRoot().performTouchInput { swipeUp() }
        waitForIdle()
        gate.complete(Unit)
        awaitText("Line 1")
        assertFalse(endReached())
    }

    @Test
    fun `an html chapter shorter than the screen follows the rule for short text`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(html("<p>text</p>"))) }
        show()
        awaitText("text")
        assertFalse(endReached())
    }

    @Test
    fun `the outgoing page keeps its text while the chapter changes`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(html("<p>${it.name}</p>"))) }
        show(chapter = 1)
        awaitText("Chapter 2")
        mainClock.autoAdvance = false
        runOnIdle { vm.addChapterToWatched(0) {} }
        mainClock.advanceTimeBy(100)
        onNodeWithText("Chapter 2").assertExists()
        mainClock.autoAdvance = true
        awaitText("Chapter 3")
        onNodeWithText("Chapter 2").assertDoesNotExist()
    }
}
