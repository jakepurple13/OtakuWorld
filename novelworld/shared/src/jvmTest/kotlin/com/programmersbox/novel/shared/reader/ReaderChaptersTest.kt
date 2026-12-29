package com.programmersbox.novel.shared.reader

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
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
import com.programmersbox.kmpuiviews.telemetry.ReadingSessionTracker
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
                ReaderChapters(
                    viewModel = vm,
                    livePage = rememberReaderPage(vm),
                    textSize = textSize,
                    viewportHeight = 600.dp,
                    topSpace = 80.dp,
                    bottomSpace = 100.dp,
                    modifier = Modifier.requiredSize(400.dp, 600.dp).testTag("reader"),
                )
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

    /** Whether the end counts by now, without closing the reader. */
    private fun ReadViewModel.reachedEnd(): Boolean {
        val session = ReadViewModel::class.java.getDeclaredField("readingSession").apply { isAccessible = true }.get(this)
        return (session as ReadingSessionTracker).event().reachedEnd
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
        onNodeWithTag("reader").performTouchInput { repeat(3) { swipeUp() } }
        assertTrue(endReached())
    }

    @Test
    fun `a very long chapter is shown in steps and ends after the last one`() = runComposeUiTest {
        // List items count one by one, whatever list they are in
        val items = (1..2001).joinToString("") { "<li>Item $it</li>" }
        fixture.onLoad = { flowOf(listOf(html("<ul><li>Outer<ol>$items</ol></li></ul>"))) }
        show()
        awaitText("Show more")
        fun has(item: Int) = onAllNodesWithText("Item $item", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        assertEquals(listOf(true, false), listOf(999, 1000).map(::has))
        onNodeWithText("Last Chapter Reached").assertDoesNotExist()
        repeat(2) {
            onNodeWithText("Show more")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .performScrollTo()
            // At the bottom of what is shown so far
            onNodeWithTag("reader").performTouchInput { repeat(3) { swipeUp() } }
            waitForIdle()
            assertFalse(vm.reachedEnd())
            onNodeWithText("Show more").performClick()
            waitForIdle()
        }
        assertTrue(has(2001))
        onNodeWithText("Show more").assertDoesNotExist()
        assertTrue(vm.showInfo)
        assertFalse(vm.reachedEnd())
        onNodeWithText("Last Chapter Reached").performScrollTo()
        onNodeWithTag("reader").performTouchInput { repeat(3) { swipeUp() } }
        assertTrue(endReached())
    }

    @Test
    fun `the end of a long plain chapter counts too`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(KmpStorage(link = "line\n".repeat(200)))) }
        show()
        waitUntil(timeoutMillis = 5_000) { !vm.isLoadingPages }
        onNodeWithText("Last Chapter Reached").performScrollTo()
        onNodeWithTag("reader").performTouchInput { repeat(3) { swipeUp() } }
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
    fun `a short chapter arriving on an error page scrolled to its bottom does not reach the end`() = runComposeUiTest {
        fixture.onLoad = { flow { error("Line of a long message. ".repeat(60)) } }
        show(chapter = 1) // "Last Chapter Reached" would make the page higher
        awaitText("Couldn't load this chapter")
        awaitText("PREVIOUSLY, IN CH. 1")
        onNodeWithText("PREVIOUSLY, IN CH. 1").performClick()
        waitForIdle()
        onNodeWithTag("reader").performTouchInput { swipeUp() }
        waitForIdle()
        fixture.onLoad = { flowOf(listOf(KmpStorage(link = "short"))) }
        runOnIdle { vm.refresh() }
        awaitText("short")
        assertFalse(endReached())
    }

    @Test
    fun `html and plain chapters leave space for the bars`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(html(longText))) }
        show(chapter = 2) // no recap bar
        awaitText("Line 1")
        val top = onNodeWithTag("reader").getUnclippedBoundsInRoot().top
        assertTrue(onNodeWithText("Line 1").getUnclippedBoundsInRoot().top >= top + 80.dp)
        onNodeWithTag("reader").performTouchInput { repeat(40) { swipeUp() } }
        waitForIdle()
        assertTrue(onNodeWithText("Line 200").getUnclippedBoundsInRoot().bottom <= top + 500.dp)

        fixture.onLoad = { flowOf(listOf(KmpStorage(link = "plain"))) }
        runOnIdle { vm.refresh() }
        awaitText("plain")
        assertEquals(top + 84.dp, onNodeWithText("plain").getUnclippedBoundsInRoot().top)
    }

    @Test
    fun `a tap where a hidden bar was brings the bars back`() = runComposeUiTest {
        listOf(html(longText), KmpStorage(link = "line\n".repeat(200))).forEachIndexed { index, content ->
            fixture.onLoad = { flowOf(listOf(content)) }
            if (index == 0) show(chapter = 2) else runOnIdle { vm.refresh() }
            waitUntil(timeoutMillis = 5_000) { !vm.isLoadingPages }
            waitForIdle()
            vm.showInfo = false
            onNodeWithTag("reader").performTouchInput { click(Offset(centerX, 10.dp.toPx())) }
            assertTrue(vm.showInfo, "The top strip ignored the tap")

            onNodeWithTag("reader").performTouchInput { repeat(40) { swipeUp(durationMillis = 50) } }
            waitForIdle()
            vm.showInfo = false
            onNodeWithTag("reader").performTouchInput { click(Offset(centerX, height - 10.dp.toPx())) }
            assertTrue(vm.showInfo, "The bottom strip ignored the tap")
        }
    }

    @Test
    fun `a tap below a short chapter brings the bars back`() = runComposeUiTest {
        fixture.onLoad = { flowOf(listOf(KmpStorage(link = "short"))) }
        show(chapter = 2)
        awaitText("short")
        vm.showInfo = false
        onNodeWithTag("reader").performTouchInput { click(Offset(centerX, height - 10.dp.toPx())) }
        assertTrue(vm.showInfo)
    }

    @Test
    fun `the space for the bars stays while they hide and come back`() {
        val space = BarSpace()
        val phone = IntSize(400, 800)
        fun top(top: Int, shown: Boolean, window: IntSize = phone): Float {
            space.update(PaddingValues(top = top.dp, bottom = 100.dp), shown, window)
            return space.top.value
        }
        assertEquals(88f, top(88, shown = true))
        assertEquals(88f, top(88, shown = false))
        assertEquals(88f, top(0, shown = false))
        assertEquals(88f, top(0, shown = true))
        assertEquals(88f, top(64, shown = true)) // the system bar is still coming back
        assertEquals(88f, top(0, shown = true, IntSize(800, 400)))
        assertEquals(64f, top(64, shown = true, IntSize(800, 400)))
        assertEquals(100.dp, space.bottom)
    }

    @Test
    fun `turning the screen while the bars are hidden keeps their space`() {
        val phone = IntSize(400, 800)
        val turned = IntSize(800, 400)
        fun bars(top: Int) = PaddingValues(top = top.dp, bottom = 100.dp)
        val before = BarSpace()
        before.update(bars(88), barsShown = true, phone)
        before.update(bars(0), barsShown = false, phone)

        val saved = with(BarSpace.Saver) { SaverScope { true }.save(before) }
        val space = BarSpace.Saver.restore(saved!!)!!
        space.update(bars(0), barsShown = false, turned)
        assertEquals(88.dp, space.top)
        assertEquals(100.dp, space.bottom)
        // The bars come back, and are lower in this window
        space.update(bars(64), barsShown = true, turned)
        assertEquals(88.dp, space.top)
    }

    @Test
    fun `a screen reader can bring back the bars on every page`() = runComposeUiTest {
        fixture.onLoad = { flow { error("no") } }
        show()
        listOf("Couldn't load this chapter", "This chapter is empty", "text").forEach { text ->
            awaitText(text)
            vm.showInfo = false
            onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
            assertTrue(vm.showInfo, text)
            fixture.onLoad = { flowOf(listOf(html(if (text.startsWith("Couldn't")) "" else "<p>text</p>"))) }
            runOnIdle { vm.refresh() }
        }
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
