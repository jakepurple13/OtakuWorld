package com.programmersbox.novel.shared.reader.translate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.telemetry.ReadingSessionTracker
import com.programmersbox.novel.shared.reader.ReadViewModel
import com.programmersbox.novel.shared.reader.ReadViewModelFixture
import com.programmersbox.novel.shared.reader.ReaderChapters
import com.programmersbox.novel.shared.reader.html
import com.programmersbox.novel.shared.reader.rememberReaderPage
import com.programmersbox.novel.shared.translate.BlockState
import com.programmersbox.novel.shared.translate.NovelShow
import com.programmersbox.novel.shared.translate.NovelTranslation
import com.programmersbox.novel.shared.translate.ReadPosition
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.flowOf
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The reader is 400 x 600 dp at (0, 0) or wherever the test window centres it, and the top bar covers 80 dp of it. */
@OptIn(ExperimentalTestApi::class)
open class TranslatedReaderTest {
    /** The app hosts its screens in a SharedTransitionLayout, which measures everything twice. */
    protected open val inLookaheadScope = false
    private val fixture = ReadViewModelFixture()
    private val translation = FakeNovelTranslation()
    private lateinit var vm: ReadViewModel
    private var show by mutableStateOf(NovelShow.Translation)
    private var windowWidth by mutableStateOf(400)
    private var narrower by mutableStateOf(0.dp)
    private var textSize by mutableStateOf(16)
    private val opened = mutableListOf<String>()

    @AfterTest
    fun tearDown() = fixture.close()

    private val words = "word ".repeat(30)
    private fun original(index: Int) = "P$index. $words"
    private fun done(index: Int, length: Float = 2f) =
        BlockState.Done("P$index. " + "much longer ".repeat((15 * length).toInt()), edited = false)

    private fun chapter(count: Int) = html((0 until count).joinToString("") { "<p>${original(it)}</p>" })
    private fun plain(count: Int) = KmpStorage(link = (0 until count).joinToString("\n\n") { original(it) })

    @Composable
    private fun Host(content: @Composable () -> Unit) =
        if (inLookaheadScope) LookaheadScope { Box { content() } } else content()

    private fun ComposeUiTest.show(
        content: KmpStorage,
        chapter: Int = 2,
        width: Dp = 400.dp,
        reduced: Boolean = false,
        translator: NovelTranslation? = translation,
    ) {
        fixture.onLoad = { flowOf(listOf(content)) }
        vm = fixture.viewModel(chapter)
        setContent {
            val window = object : WindowInfo {
                override val isWindowFocused = true
                override val containerSize get() = IntSize(windowWidth, 600)
            }
            CompositionLocalProvider(
                LocalReducedMotionOverride provides reduced,
                LocalWindowInfo provides window,
                LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) {
                        opened += uri
                    }
                },
            ) {
                MaterialTheme {
                    Host {
                        ReaderChapters(
                            viewModel = vm,
                            livePage = rememberReaderPage(vm),
                            textSize = textSize,
                            viewportHeight = 600.dp,
                            topSpace = 80.dp,
                            bottomSpace = 100.dp,
                            modifier = Modifier.requiredSize(width - narrower, 600.dp).background(Color.White).testTag("reader"),
                            translation = translator,
                            translationShow = show,
                        )
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { !vm.isLoadingPages }
        waitForIdle()
    }

    private fun ComposeUiTest.scrollBy(pixels: Int) {
        // In steps that aren't flings, with the slop on top
        onNodeWithTag("reader").performTouchInput {
            down(center)
            moveBy(Offset(0f, -viewConfiguration.touchSlop))
            var left = pixels.toFloat()
            while (left > 0) {
                val step = minOf(left, 200f)
                moveBy(Offset(0f, -step))
                left -= step
            }
            advanceEventTime(500)
            up()
        }
        waitForIdle()
    }

    private fun ComposeUiTest.readerTop() = onNodeWithTag("reader").getUnclippedBoundsInRoot().top

    /** On screen, from the top of the reader. */
    private fun ComposeUiTest.top(index: Int): Float =
        (onAllNodesWithText("P$index. ", substring = true)[0].getUnclippedBoundsInRoot().top - readerTop()).value

    /** The first block with a line or more below the bar. */
    private fun ComposeUiTest.firstBlock(count: Int): Int = (0 until count).first {
        val bounds = onAllNodesWithText("P$it. ", substring = true)[0].getUnclippedBoundsInRoot()
        top(it) >= 80f || (bounds.bottom - readerTop()).value - 80f >= 24f
    }

    private fun assertStays(before: Float, after: Float, what: String) =
        assertTrue(abs(before - after) <= 1f, "$what: moved from $before to $after")

    private fun reachedEnd(): Boolean {
        val session = ReadViewModel::class.java.getDeclaredField("readingSession").apply { isAccessible = true }.get(vm)
        return (session as ReadingSessionTracker).event().reachedEnd
    }

    @Test
    fun `the first visible block stays put when blocks above it grow`() = runComposeUiTest {
        translation.enabled.value = true
        show(chapter(60))
        scrollBy(3_000)
        val first = firstBlock(60)
        val before = top(first)
        mainClock.autoAdvance = false
        for (index in first - 3 until first) {
            translation.block(index).value = done(index)
            // In each frame, not only in the end
            repeat(4) {
                mainClock.advanceTimeByFrame()
                assertStays(before, top(first), "Block $index")
            }
        }
        onNodeWithText("P${first - 1}. much longer", substring = true).assertExists()
        // One that shrinks
        translation.block(0).value = BlockState.Done("P0. ", edited = false)
        repeat(4) {
            mainClock.advanceTimeByFrame()
            assertStays(before, top(first), "Shorter")
        }
    }

    @Test
    fun `it stays put when what is above changes without a change in total height`() = runComposeUiTest {
        translation.enabled.value = true
        show(chapter(60))
        translation.block(0).value = done(0)
        scrollBy(3_000)
        val first = firstBlock(60)
        val before = top(first)
        translation.block(0).value = null
        translation.block(59).value = done(59)
        waitForIdle()
        assertStays(before, top(first), "Same total")
    }

    @Test
    fun `it stays put on toggle, and when the display option changes`() = runComposeUiTest {
        show(chapter(60))
        repeat(60) { translation.block(it).value = done(it, length = if (it % 3 == 0) .5f else 2f) }
        scrollBy(3_000)
        val first = firstBlock(60)
        val before = top(first)
        fun change(what: String, change: () -> Unit) {
            runOnIdle(change)
            waitForIdle()
            assertStays(before, top(first), what)
        }
        change("On") { translation.enabled.value = true }
        change("Both") { show = NovelShow.Both }
        windowWidth = 1_000
        change("Side by side") { show = NovelShow.SideBySide }
        change("Translation") { show = NovelShow.Translation }
        change("Off") { translation.enabled.value = false }
        change("On again") { translation.enabled.value = true }
    }

    @Test
    fun `it stays put near the end of the chapter`() = runComposeUiTest {
        translation.enabled.value = true
        show(chapter(40))
        onNodeWithTag("reader").performTouchInput { repeat(60) { swipeUp(durationMillis = 50) } }
        waitForIdle()
        val first = firstBlock(40)
        val before = top(first)
        repeat(first) { translation.block(it).value = done(it, 3f) }
        waitForIdle()
        assertStays(before, top(first), "Growth above, past the old range")

        // Also when what is below gets too short to fill the window
        for (index in first + 1 until 40) translation.block(index).value = BlockState.Done("P$index. ", edited = false)
        waitForIdle()
        assertStays(before, top(first), "Shorter below")
        assertEquals(1, onAllNodesWithText("P39. ").fetchSemanticsNodes().size)
        // The empty space is gone once the reader has been further up
        onNodeWithTag("reader").performTouchInput { swipeDownBy(400f) }
        waitForIdle()
        onNodeWithTag("reader").performTouchInput { repeat(10) { swipeUp(durationMillis = 50) } }
        waitForIdle()
        val bottom = onNodeWithText("P39. ").getUnclippedBoundsInRoot().bottom - readerTop()
        assertTrue(bottom > 400.dp, "The chapter ends at $bottom")
    }

    private fun TouchInjectionScope.swipeDownBy(distance: Float) {
        down(Offset(centerX, 100f))
        repeat(4) { moveBy(Offset(0f, distance / 4)) }
        advanceEventTime(500)
        up()
    }

    @Test
    fun `it stays put while an image above loads`() {
        val gate = CountDownLatch(1)
        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(300, 700, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/") {
            gate.await(60, TimeUnit.SECONDS)
            it.sendResponseHeaders(200, png.size.toLong())
            it.responseBody.use { body -> body.write(png) }
        }
        server.start()
        try {
            runComposeUiTest {
                val image = """<img src="http://127.0.0.1:${server.address.port}/a.png" alt="Picture">"""
                show(html(image + (0 until 30).joinToString("") { "<p>${original(it)}</p>" }))
                scrollBy(1_000)
                val first = firstBlock(30)
                val before = top(first)
                fun height() = with(onNodeWithContentDescription("Picture").getUnclippedBoundsInRoot()) { bottom - top }
                mainClock.autoAdvance = false
                gate.countDown()
                val heights = mutableSetOf<Dp>()
                waitUntil(timeoutMillis = 10_000) {
                    mainClock.advanceTimeByFrame()
                    Thread.sleep(2)
                    assertStays(before, top(first), "At ${height()}")
                    heights += height()
                    height() > 710.dp
                }
                assertTrue(heights.size > 3, "It didn't animate: $heights")
            }
        } finally {
            gate.countDown()
            server.stop(0)
            (server.executor as ExecutorService).shutdownNow()
        }
    }

    @Test
    fun `it stays put while the recap above opens`() = runComposeUiTest {
        show(chapter(30), chapter = 0)
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("PREVIOUSLY, IN CH. 2").fetchSemanticsNodes().isNotEmpty() }
        val collapsed = top(0)
        mainClock.autoAdvance = false
        onNodeWithText("PREVIOUSLY, IN CH. 2").performClick()
        repeat(3) { mainClock.advanceTimeByFrame() }
        scrollBy(1_000)
        mainClock.advanceTimeByFrame()
        val first = firstBlock(30)
        val before = top(first)
        val above = top(0) - top(first)
        repeat(40) {
            mainClock.advanceTimeByFrame()
            assertStays(before, top(first), "Recap")
        }
        assertEquals(above, top(0) - top(first))
        mainClock.autoAdvance = true
        onNodeWithTag("reader").performTouchInput { repeat(20) { swipeDown(durationMillis = 50) } }
        waitForIdle()
        assertTrue(top(0) > collapsed + 20f, "The recap didn't open")
    }

    @Test
    fun `it stays put while the recap bar above leaves and comes back`() = runComposeUiTest {
        show(chapter(30), chapter = 0)
        val bar = "PREVIOUSLY, IN CH. 2"
        fun isThere() = onAllNodesWithText(bar).fetchSemanticsNodes().isNotEmpty()
        waitUntil(timeoutMillis = 5_000) { isThere() }
        waitForIdle()
        scrollBy(1_000)
        val first = firstBlock(30)
        val before = top(first)
        vm.setRecapEnabled(false)
        waitUntil(timeoutMillis = 5_000) { !isThere() }
        waitForIdle()
        assertStays(before, top(first), "Gone")
        vm.setRecapEnabled(true)
        waitUntil(timeoutMillis = 5_000) { isThere() }
        waitForIdle()
        assertStays(before, top(first), "Back")
    }

    @Test
    fun `a plain chapter stays put while the recap bar above leaves and comes back`() = runComposeUiTest {
        show(plain(60), chapter = 0, reduced = true)
        val bar = "PREVIOUSLY, IN CH. 2"
        fun isThere() = onAllNodesWithText(bar).fetchSemanticsNodes().isNotEmpty()
        fun recap(enabled: Boolean) {
            vm.setRecapEnabled(enabled)
            waitUntil(timeoutMillis = 5_000) { isThere() == enabled }
            waitForIdle()
        }
        waitUntil(timeoutMillis = 5_000) { isThere() }
        waitForIdle()
        scrollBy(3_100)
        val cutOff = cutOff(60)
        val before = plainLineTop(cutOff)
        recap(false)
        assertStays(before, plainLineTop(cutOff), "Off, gone")
        translation.enabled.value = true
        waitForIdle()
        recap(true)
        assertStays(before, top(cutOff), "On, back")
        translation.enabled.value = false
        waitForIdle()
        assertStays(before, plainLineTop(cutOff), "Off again")
    }

    @Test
    fun `the space around the recap bar and the last line is the same with and without a translator`() = listOf(null, translation).forEach { translator ->
        runComposeUiTest {
            show(chapter(3), chapter = 0, translator = translator)
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("PREVIOUSLY, IN CH. 2").fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            val last = onNodeWithText("Last Chapter Reached").getUnclippedBoundsInRoot().top - readerTop()
            assertEquals(listOf(RECAP_SPACE, LAST_SPACE), listOf(top(0) - 80f, last.value - top(2)), "$translator")
        }
    }

    @Test
    fun `at the top nothing scrolls`() = runComposeUiTest {
        translation.enabled.value = true
        show(chapter(40))
        val before = top(0)
        repeat(40) { translation.block(it).value = done(it) }
        waitForIdle()
        assertEquals(before, top(0))
        assertEquals(80f, before)
    }

    @Test
    fun `a block that shrinks off the screen leaves the next one where it is`() = runComposeUiTest {
        translation.enabled.value = true
        show(chapter(60))
        scrollBy(3_000)
        // Two lines of it are left
        val first = (0 until 60).first { top(it) >= 80f }
        scrollBy((top(first) + 48f - 80f).toInt())
        val next = top(first + 1)
        translation.block(first).value = BlockState.Done("P$first. ", edited = false)
        waitForIdle()
        assertStays(next, top(first + 1), "Next")
    }

    @Test
    fun `a drag goes on while blocks above change`() = runComposeUiTest {
        translation.enabled.value = true
        show(chapter(60))
        scrollBy(3_000)
        val first = firstBlock(60) + 1
        val reader = onNodeWithTag("reader")
        reader.performTouchInput {
            down(center)
            moveBy(Offset(0f, -viewConfiguration.touchSlop))
        }
        waitForIdle()
        val before = top(first)
        repeat(5) {
            translation.block(it).value = done(it)
            reader.performTouchInput { moveBy(Offset(0f, -10f)) }
            waitForIdle()
        }
        reader.performTouchInput { up() }
        assertStays(before - 50f, top(first), "Dragged by 50")
    }

    @Test
    fun `a fling goes on while blocks above change`() = runComposeUiTest {
        translation.enabled.value = true
        show(chapter(200))
        scrollBy(3_000)
        val block = firstBlock(200) + 3
        fun flung(change: () -> Unit): Float {
            mainClock.autoAdvance = false
            val before = top(block)
            onNodeWithTag("reader").performTouchInput { swipeUp(startY = 400f, endY = 300f, durationMillis = 60) }
            repeat(3) { mainClock.advanceTimeByFrame() }
            change()
            mainClock.autoAdvance = true
            waitForIdle()
            return before - top(block)
        }
        val plain = flung {}
        val changed = flung { repeat(5) { translation.block(it).value = done(it) } }
        assertTrue(plain > 150f, "Not a fling: $plain")
        assertTrue(abs(plain - changed) <= 5f, "$plain without and $changed with changes")
    }

    private fun ComposeUiTest.plainLineTop(index: Int): Float {
        val node = onNodeWithText("P0. ", substring = true)
        val layouts = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        val layout = layouts.single()
        val line = layout.getLineForOffset(layout.layoutInput.text.text.indexOf("P$index. "))
        return (node.getUnclippedBoundsInRoot().top - readerTop()).value + layout.getLineTop(line)
    }

    /** The paragraph cut off by the bar that still has a line or more below it. */
    private fun ComposeUiTest.cutOff(count: Int): Int = (0 until count).last { plainLineTop(it) < 80f }
        .also { assertTrue(it == count - 1 || plainLineTop(it + 1) >= 80f + 48f, "Less than a line of $it is left") }

    /** Turns a plain chapter on and off with paragraph [index] cut off by the bar. Every top is from the top of the reader. */
    private fun ComposeUiTest.assertKeepsParagraph(index: Int, what: String) {
        val before = plainLineTop(index)
        val next = plainLineTop(index + 1)
        assertTrue(before < 80f)
        mainClock.autoAdvance = false
        translation.enabled.value = true
        repeat(3) {
            mainClock.advanceTimeByFrame()
            // The first frame may still be the text
            if (onAllNodesWithText("P0. ", substring = true).fetchSemanticsNodes().none { "P1. " in it.config.toString() }) {
                assertStays(before, top(index), "$what on")
            }
        }
        mainClock.autoAdvance = true
        waitForIdle()
        assertStays(before, top(index), "$what on")
        translation.enabled.value = false
        waitForIdle()
        assertStays(before, plainLineTop(index), "$what off")
        assertStays(next, plainLineTop(index + 1), "$what off, the next one")
    }

    private fun longPlain(count: Int) =
        KmpStorage(link = (0 until count).joinToString("\n\n") { "P$it. " + "word ".repeat(200) })

    @Test
    fun `a plain chapter keeps the same sentence at the top when turned on and off`() = runComposeUiTest {
        show(plain(60), reduced = true)
        scrollBy(3_040)
        val cutOff = cutOff(60)
        // Its place is known before the first block is translated
        assertEquals(cutOff, translation.positions.last().first)
        assertKeepsParagraph(cutOff, "Not translated")
        repeat(60) { translation.block(it).value = done(it) }
        assertKeepsParagraph(cutOff, "Translated")
    }

    @Test
    fun `a long plain paragraph cut off by the bar stays in every display option`() = runComposeUiTest {
        windowWidth = 1_000
        show(longPlain(12), reduced = true)
        repeat(12) { translation.block(it).value = done(it, 7f) }
        scrollBy(3_000)
        val cutOff = cutOff(12)
        assertTrue(plainLineTop(cutOff) < -300f, "At ${plainLineTop(cutOff)}")
        NovelShow.entries.forEach {
            show = it
            waitForIdle()
            assertKeepsParagraph(cutOff, it.name)
        }
    }

    @Test
    fun `a plain paragraph that gets too short to stay leaves the next one where it is`() = runComposeUiTest {
        show(longPlain(12), reduced = true)
        repeat(12) { translation.block(it).value = done(it, 7f) }
        scrollBy(2_600)
        val cutOff = cutOff(12)
        translation.block(cutOff).value = BlockState.Done("P$cutOff. ", edited = false)
        val before = plainLineTop(cutOff)
        val next = plainLineTop(cutOff + 1)
        translation.enabled.value = true
        waitForIdle()
        // An empty line is 24 dp high, and the space between blocks 12 dp
        assertStays(next - 12f, top(cutOff + 1), "Next")
        translation.enabled.value = false
        waitForIdle()
        assertStays(before, plainLineTop(cutOff), "Back")
    }

    @Test
    fun `a plain chapter turned on in another display option doesn't go back to the place in the old one`() = runComposeUiTest {
        show = NovelShow.Both
        translation.enabled.value = true
        show(longPlain(12), reduced = true)
        repeat(12) { translation.block(it).value = done(it, .5f) }
        waitForIdle()
        scrollBy(2_600)
        val first = translation.positions.last().first
        val before = top(first)
        assertTrue(before < -100f, "At $before")
        translation.enabled.value = false
        waitForIdle()
        assertStays(before, plainLineTop(first), "Off")
        val next = plainLineTop(first + 1)
        show = NovelShow.Translation
        waitForIdle()
        translation.enabled.value = true
        waitForIdle()
        // The paragraph is too short now to reach the screen. An empty line is 24 dp high, and the space between blocks 12 dp
        assertStays(next - 12f, top(first + 1), "Next")
    }

    private fun ComposeUiTest.assertKeepsPlaceAfter(what: String, change: () -> Unit) {
        show(longPlain(12), reduced = true)
        repeat(12) { translation.block(it).value = done(it, 7f) }
        translation.enabled.value = true
        waitForIdle()
        scrollBy(2_600)
        translation.enabled.value = false
        waitForIdle()
        val old = translation.positions.last().first
        val oldTop = plainLineTop(old)
        change()
        waitForIdle()
        val first = translation.positions.last().first
        val before = plainLineTop(first)
        assertTrue(first != old || abs(before - oldTop) > 20f, "$what changed nothing")
        translation.enabled.value = true
        waitForIdle()
        assertStays(before, top(first), "$what, on")
        translation.enabled.value = false
        waitForIdle()
        assertStays(before, plainLineTop(first), "$what, off again")
    }

    @Test
    fun `a plain chapter turned on after the width changed keeps what is read then`() = runComposeUiTest {
        assertKeepsPlaceAfter("Narrower") { narrower = 100.dp }
    }

    @Test
    fun `a plain chapter turned on after the text size changed keeps what is read then`() = runComposeUiTest {
        assertKeepsPlaceAfter("Larger") { textSize = 20 }
    }

    @Test
    fun `a plain chapter turned off after scrolling keeps what is read then`() = runComposeUiTest {
        show(longPlain(12), reduced = true)
        repeat(12) { translation.block(it).value = done(it, 7f) }
        scrollBy(2_600)
        translation.enabled.value = true
        waitForIdle()
        scrollBy(300)
        val first = translation.positions.last().first
        val before = top(first)
        assertTrue(before < 80f)
        translation.enabled.value = false
        waitForIdle()
        assertStays(before, plainLineTop(first), "Off")
    }

    @Test
    fun `a plain chapter with a paragraph right at the top keeps it exactly`() = runComposeUiTest {
        show(plain(60))
        scrollBy(3_000)
        val first = (0 until 60).first { plainLineTop(it) >= 80f }
        scrollBy((plainLineTop(first) - 80f).toInt())
        val before = plainLineTop(first)
        translation.enabled.value = true
        waitForIdle()
        assertStays(before, top(first), "On")
        repeat(60) { translation.block(it).value = done(it) }
        waitForIdle()
        assertStays(before, top(first), "Translated")
        translation.enabled.value = false
        waitForIdle()
        assertStays(before, plainLineTop(first), "Off")
    }

    @Test
    fun `translation replaces, both stacks, side by side needs 840 dp`() = runComposeUiTest {
        translation.enabled.value = true
        show(html("<p>Original</p><p>***</p><hr><p>Other</p>"), width = 1000.dp)
        translation.block(0).value = BlockState.Done("Translated", edited = false)
        waitForIdle()
        fun bounds(text: String) = onNodeWithText(text).getUnclippedBoundsInRoot()
        onNodeWithText("Original").assertDoesNotExist()
        onNodeWithText("Translated").assertIsDisplayed()

        show = NovelShow.Both
        waitForIdle()
        assertTrue(bounds("Original").top >= bounds("Translated").bottom)
        assertEquals(bounds("Translated").left, bounds("Original").left)
        val stars = bounds("***")

        windowWidth = 839
        show = NovelShow.SideBySide
        waitForIdle()
        assertTrue(bounds("Original").top >= bounds("Translated").bottom)

        windowWidth = 840
        waitForIdle()
        assertEquals(bounds("Original").top, bounds("Translated").top)
        assertTrue(bounds("Original").right <= bounds("Translated").left)
        assertEquals(stars.left, bounds("***").left)
        onNodeWithText("Other").assertIsDisplayed()
    }

    @Test
    fun `hovering lights up the pair`() = runComposeUiTest {
        translation.enabled.value = true
        windowWidth = 1000
        show = NovelShow.SideBySide
        show(html("<p>Original</p>"), width = 1000.dp)
        translation.block(0).value = BlockState.Done("Translated", edited = false)
        waitForIdle()
        // Between the texts
        fun colour() = onNodeWithTag("reader").captureToImage().toPixelMap()[500, 90]
        val before = colour()
        onNodeWithTag("reader").performMouseInput { moveTo(Offset(700f, 90f)) }
        waitForIdle()
        assertTrue(before != colour())
    }

    @Test
    fun `a failed block shows its original and Retry`() = runComposeUiTest {
        translation.enabled.value = true
        show(html("<p>Original</p><p>Other</p>"))
        translation.block(0).value = BlockState.Failed
        waitForIdle()
        onNodeWithText("Original").assertIsDisplayed()
        onNodeWithText("Couldn't translate ·").assertIsDisplayed()
        onNodeWithText("Retry").performClick()
        assertEquals(listOf("retry"), translation.calls)
        assertTrue(vm.showInfo)
    }

    @Test
    fun `a block that is translated again keeps its text meanwhile`() = runComposeUiTest {
        translation.enabled.value = true
        show(html("<p>Original</p>"), reduced = true)
        translation.block(0).value = BlockState.Working
        waitForIdle()
        onNodeWithText("Original").assertIsDisplayed()
        translation.block(0).value = BlockState.Done("Translated", edited = false)
        waitForIdle()
        translation.block(0).value = BlockState.Working
        waitForIdle()
        onNodeWithText("Translated").assertIsDisplayed()
        translation.block(0).value = null
        waitForIdle()
        onNodeWithText("Original").assertIsDisplayed()
    }

    @OptIn(InternalComposeTracingApi::class)
    @Test
    fun `one finished block recomposes only itself`() = runComposeUiTest {
        translation.enabled.value = true
        show(chapter(20))
        val composed = mutableListOf<String>()
        Composer.setTracer(object : CompositionTracer {
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                composed += info
            }

            override fun traceEventEnd() = Unit
            override fun isTraceInProgress() = true
        })
        try {
            translation.block(5).value = done(5)
            waitForIdle()
        } finally {
            Composer.setTracer(null)
        }
        fun times(name: String) = composed.count { ".$name (" in it }
        // Its arrival ends with one more
        assertTrue(times("TranslatedBlock") in 1..2, "$composed")
        assertTrue(times("Block") in 1..2, "$composed")
        assertEquals(0, times("ChapterBlocks"))
    }

    @Test
    fun `blocks past the limit appear translated after Show more`() = runComposeUiTest {
        translation.enabled.value = true
        show(html((0 until 1_500).joinToString("") { "<p>B$it.</p>" }), reduced = true)
        assertEquals(ReadPosition(0, 1_000), translation.positions.last())
        repeat(1_500) { translation.block(it).value = BlockState.Done("T$it.", edited = false) }
        waitForIdle()
        onNodeWithText("T999.").assertExists()
        onNodeWithText("T1000.").assertDoesNotExist()
        onNodeWithText("Show more").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("T1499.").assertExists()
        assertEquals(1_500, translation.positions.last().limit)
        assertTrue(translation.positions.last().first > 900)
    }

    @Test
    fun `a plain chapter read past the limit has its blocks there when turned on`() = runComposeUiTest {
        show(KmpStorage(link = (0 until 1_500).joinToString("\n") { "B$it." }), reduced = true)
        onNodeWithTag("reader").performTouchInput { repeat(150) { swipeUp(durationMillis = 50) } }
        waitForIdle()
        val first = translation.positions.last().first
        assertTrue(first > 1_400)
        translation.enabled.value = true
        waitForIdle()
        onNodeWithText("B$first.").assertIsDisplayed()
        assertEquals(first, translation.positions.last().first)
    }

    @Test
    fun `getting shorter doesn't count as reaching the end`() = runComposeUiTest {
        show(chapter(40))
        repeat(40) { translation.block(it).value = BlockState.Done("P$it. ${"short ".repeat(12)}", edited = false) }
        while (top(39) > 1_500f) scrollBy(200)
        assertFalse(reachedEnd())
        translation.enabled.value = true
        waitForIdle()
        assertFalse(reachedEnd())
        translation.enabled.value = false
        waitForIdle()
        translation.enabled.value = true
        waitForIdle()
        assertFalse(reachedEnd())
        onNodeWithTag("reader").performTouchInput { repeat(40) { swipeUp(durationMillis = 50) } }
        waitForIdle()
        assertTrue(reachedEnd())
    }

    @Test
    fun `a toggle that leaves the reader at the end counts only once they scroll on`() = runComposeUiTest {
        show(chapter(40))
        repeat(40) { translation.block(it).value = BlockState.Done("P$it.", edited = false) }
        while (top(39) > 600f) scrollBy(100)
        assertFalse(reachedEnd())
        translation.enabled.value = true
        waitForIdle()
        assertFalse(reachedEnd())
        // There is nothing left to scroll to
        val before = top39()
        onNodeWithTag("reader").performTouchInput { swipeUp() }
        waitForIdle()
        assertEquals(before, top39())
        assertTrue(reachedEnd())
    }

    private fun ComposeUiTest.top39() = onNodeWithText("P39.").getUnclippedBoundsInRoot().top

    @Test
    fun `links in the original still open and a tap still toggles the bars`() = runComposeUiTest {
        translation.enabled.value = true
        show = NovelShow.Both
        show(html("""<p><a href="https://site.example/page">All of this is a link</a></p><p>Other</p>"""))
        translation.block(0).value = BlockState.Done("Translated", edited = false)
        translation.block(1).value = BlockState.Done("Another", edited = false)
        waitForIdle()
        onNodeWithText("All of this is a link").performTouchInput { click(Offset(30f, height / 2f)) }
        waitForIdle()
        assertEquals(listOf("https://site.example/page"), opened)
        assertTrue(vm.showInfo)
        onNodeWithText("Another").performClick()
        assertFalse(vm.showInfo)
        onNodeWithText("Other").performClick()
        assertTrue(vm.showInfo)
    }

    /** The darkest pixel of the block's first line: the text while it is there. */
    private fun ComposeUiTest.ink(text: String): Float {
        val pixels = onNodeWithText(text, substring = true).captureToImage().toPixelMap()
        return (0 until minOf(pixels.width, 60)).minOf { x -> (0 until minOf(pixels.height, 24)).minOf { y -> pixels[x, y].red } }
    }

    @Test
    fun `a block that arrives fades in, and at its full height`() = runComposeUiTest {
        translation.enabled.value = true
        show(chapter(5))
        mainClock.autoAdvance = false
        val before = top(1)
        translation.block(0).value = done(0, 4f)
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        val after = top(1)
        assertTrue(after > before, "$before to $after")
        assertTrue(ink("P0. ") > .6f, "${ink("P0. ")}")
        mainClock.advanceTimeBy(400)
        assertEquals(after, top(1))
        assertTrue(ink("P0. ") < .3f)
    }

    @Test
    fun `blocks that change together start 30 ms apart`() {
        val cascade = Cascade()
        assertEquals(listOf(0, 30, 60), List(3) { cascade.delay(1_000) })
        assertEquals(0, cascade.delay(5_000))
        assertEquals(360, List(100) { cascade.delay(9_000) }.last())
    }

    @Test
    fun `reduced motion shows text at once`() = runComposeUiTest {
        translation.enabled.value = true
        show(chapter(5), reduced = true)
        mainClock.autoAdvance = false
        translation.block(0).value = BlockState.Working
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        fun picture() = onNodeWithTag("reader").captureToImage().toPixelMap().buffer.toList()
        val working = picture()
        mainClock.advanceTimeBy(400)
        assertEquals(working, picture())
        translation.block(0).value = done(0)
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        assertTrue(ink("P0. ") < .3f)
    }

    @Test
    fun `the outgoing chapter keeps its translation while the chapter changes`() = runComposeUiTest {
        translation.enabled.value = true
        show(html("<p>Original</p>"), chapter = 1)
        translation.block(0).value = BlockState.Done("Translated", edited = false)
        waitForIdle()
        mainClock.autoAdvance = false
        fixture.onLoad = { flowOf(listOf(html("<p>Next</p>"))) }
        runOnIdle {
            vm.addChapterToWatched(0) {}
            translation.block(0).value = null
        }
        mainClock.advanceTimeBy(100)
        onNodeWithText("Translated").assertExists()
        onNodeWithText("Original").assertDoesNotExist()
        mainClock.autoAdvance = true
        waitForIdle()
        onNodeWithText("Translated").assertDoesNotExist()
    }
}

/** The same in the scope the app hosts its screens in. */
class LookaheadTranslatedReaderTest : TranslatedReaderTest() {
    override val inLookaheadScope = true
}

// As before translation was there
private const val RECAP_SPACE = 60f
private const val LAST_SPACE = 112f
