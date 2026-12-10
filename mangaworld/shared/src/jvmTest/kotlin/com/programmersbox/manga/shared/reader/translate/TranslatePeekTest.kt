package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.Box as PageBox
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TranslatePeekTest {
    private val peeks = mutableListOf<Offset>()
    private var ends = 0

    private fun ComposeUiTest.area(enabled: () -> Boolean = { true }, shown: () -> Boolean = { true }) {
        mainClock.autoAdvance = false
        setContent {
            if (shown()) {
                Box(
                    Modifier
                        .size(200.dp)
                        .testTag("area")
                        .twoFingerPeek(enabled, onPeek = { peeks += it }, onEnd = { ends++ })
                )
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.twoDown() = onNode(hasTestTag("area")).performTouchInput {
        down(0, Offset(50f, 50f))
        down(1, Offset(150f, 150f))
    }

    @Test
    fun twoFingerPeek_holdStill_peeksAfterTimeout() = runComposeUiTest {
        area()
        twoDown()
        mainClock.advanceTimeBy(200)
        assertEquals(0, peeks.size)
        mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(Offset(50f, 50f)), peeks)
        assertEquals(0, ends)
    }

    @Test
    fun twoFingerPeek_released_endsPeek() = runComposeUiTest {
        area()
        twoDown()
        mainClock.advanceTimeBy(1_000)
        onNode(hasTestTag("area")).performTouchInput { up(1) }
        mainClock.advanceTimeBy(100)
        // One finger still down: the peek holds.
        assertEquals(0, ends)
        onNode(hasTestTag("area")).performTouchInput { up(0) }
        mainClock.advanceTimeBy(100)
        assertEquals(1, peeks.size)
        assertEquals(1, ends)
    }

    // The desktop test input drops touch `cancel()`, so the scene cancels, as the platform does.
    @OptIn(InternalComposeUiApi::class)
    @Test
    fun twoFingerPeek_cancel_endsPeek() = runComposeUiTest {
        area()
        twoDown()
        mainClock.advanceTimeBy(1_000)
        (this as SkikoComposeUiTest).scene.cancelPointerInput()
        mainClock.advanceTimeBy(100)
        assertEquals(1, peeks.size)
        assertEquals(1, ends)
    }

    @Test
    fun twoFingerPeek_leavesComposition_endsPeek() = runComposeUiTest {
        var shown by mutableStateOf(true)
        area(shown = { shown })
        twoDown()
        mainClock.advanceTimeBy(1_000)
        assertEquals(1, peeks.size)
        shown = false
        mainClock.advanceTimeBy(100)
        assertEquals(1, ends)
    }

    @Test
    fun twoFingerPeek_pinchAfterPeek_holdsUntilRelease() = runComposeUiTest {
        area()
        twoDown()
        mainClock.advanceTimeBy(1_000)
        onNode(hasTestTag("area")).performTouchInput {
            moveTo(0, Offset(10f, 10f))
            moveTo(1, Offset(190f, 190f))
        }
        mainClock.advanceTimeBy(100)
        assertEquals(0, ends)
        onNode(hasTestTag("area")).performTouchInput { up(0); up(1) }
        mainClock.advanceTimeBy(100)
        assertEquals(1, peeks.size)
        assertEquals(1, ends)
    }

    @Test
    fun twoFingerPeek_movePastSlopBeforeTimeout_neverPeeks() = runComposeUiTest {
        area()
        twoDown()
        mainClock.advanceTimeBy(100)
        onNode(hasTestTag("area")).performTouchInput {
            moveTo(0, Offset(10f, 10f))
            moveTo(1, Offset(190f, 190f))
        }
        mainClock.advanceTimeBy(1_000)
        onNode(hasTestTag("area")).performTouchInput { up(0); up(1) }
        mainClock.advanceTimeBy(100)
        assertEquals(0, peeks.size)
        assertEquals(0, ends)
    }

    @Test
    fun twoFingerPeek_oneFinger_neverPeeks() = runComposeUiTest {
        area()
        onNode(hasTestTag("area")).performTouchInput { down(0, Offset(50f, 50f)) }
        mainClock.advanceTimeBy(1_000)
        onNode(hasTestTag("area")).performTouchInput { up(0) }
        mainClock.advanceTimeBy(100)
        assertEquals(0, peeks.size)
        assertEquals(0, ends)
    }

    @Test
    fun twoFingerPeek_secondFingerAfterLongPress_neverPeeks() = runComposeUiTest {
        area()
        onNode(hasTestTag("area")).performTouchInput { down(0, Offset(50f, 50f)) }
        // The one-finger long press has the page by now.
        mainClock.advanceTimeBy(1_000)
        onNode(hasTestTag("area")).performTouchInput { down(1, Offset(150f, 150f)) }
        mainClock.advanceTimeBy(1_000)
        assertEquals(0, peeks.size)
    }

    @Test
    fun twoFingerPeek_disabled_neverPeeks() = runComposeUiTest {
        area(enabled = { false })
        twoDown()
        mainClock.advanceTimeBy(1_000)
        onNode(hasTestTag("area")).performTouchInput { up(0); up(1) }
        mainClock.advanceTimeBy(100)
        assertEquals(0, peeks.size)
        assertEquals(0, ends)
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Test
    fun twoFingerPeek_consumesNothing() = runComposeUiTest {
        var clicks = 0
        var longClicks = 0
        setContent {
            Column(Modifier.twoFingerPeek({ true }, onPeek = { peeks += it }, onEnd = { ends++ })) {
                Box(Modifier.size(100.dp).testTag("click").clickable { clicks++ })
                Box(Modifier.size(100.dp).testTag("long").combinedClickable(onLongClick = { longClicks++ }) {})
            }
        }
        onNode(hasTestTag("click")).performClick()
        onNode(hasTestTag("long")).performTouchInput { longClick() }
        waitForIdle()
        assertEquals(1, clicks)
        assertEquals(1, longClicks)
        assertEquals(0, peeks.size)
    }

    // Two finished pages, each 200 dp tall, under one reader; the held one shows its original.
    private val bubble = Bubble(0, PageBox(10f, 10f, 40f, 40f), null, isSfx = false, vertical = false, source = "おい", translation = "Hey")
    private fun done(url: String) = PageStage.Done(PageResult(url, 100, 100, "ja", "en", listOf(bubble)), "/r.png", "/c.png")

    private fun ComposeUiTest.original(url: String): SemanticsNodeInteraction =
        onNode(hasTestTag(TRANSLATE_ORIGINAL_TAG) and hasAnyAncestor(hasTestTag("slot:$url")), useUnmergedTree = true)

    private fun ComposeUiTest.twoPages(fake: FakeTranslation) {
        mainClock.autoAdvance = false
        setContent {
            var peekUrl by remember { mutableStateOf<String?>(null) }
            val pageHeight = with(LocalDensity.current) { 200.dp.toPx() }
            Column(
                Modifier
                    .testTag("area")
                    .twoFingerPeek(
                        enabled = { true },
                        onPeek = { pos -> peekUrl = fake.peekable(if (pos.y < pageHeight) "p1" else "p2") },
                        onEnd = { peekUrl = null },
                    )
            ) {
                for (url in listOf("p1", "p2")) {
                    Box(Modifier.testTag("slot:$url")) {
                        TranslatedPage(
                            url = url,
                            translation = fake,
                            zoomed = { false },
                            renderedPainter = { ColorPainter(Color.Blue) },
                            original = { url == peekUrl },
                            originalPainter = { ColorPainter(Color.Red) },
                        ) { shown, onShown ->
                            if (shown != url) LaunchedEffect(shown) { onShown() }
                            Box(Modifier.size(200.dp))
                        }
                    }
                }
            }
        }
        mainClock.advanceTimeBy(1_000)
    }

    @Test
    fun peek_showsOriginalOnlyForTheHeldPage() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply {
            state("p1").value = done("p1")
            state("p2").value = done("p2")
        }
        twoPages(fake)
        original("p1").assertDoesNotExist()
        original("p2").assertDoesNotExist()
        onNode(hasTestTag("slot:p2")).performTouchInput {
            down(0, Offset(50f, 50f))
            down(1, Offset(150f, 150f))
        }
        mainClock.advanceTimeBy(1_000)
        original("p1").assertDoesNotExist()
        original("p2").assertExists()
        onNode(hasTestTag("slot:p2")).performTouchInput { up(0); up(1) }
        mainClock.advanceTimeBy(1_000)
        original("p2").assertDoesNotExist()
    }

    @Test
    fun peek_onPageNotDone_showsNothing() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply {
            state("p1").value = done("p1")
            state("p2").value = PageStage.Finding
        }
        twoPages(fake)
        onNode(hasTestTag("slot:p2")).performTouchInput {
            down(0, Offset(50f, 50f))
            down(1, Offset(150f, 150f))
        }
        mainClock.advanceTimeBy(1_000)
        original("p1").assertDoesNotExist()
        original("p2").assertDoesNotExist()
    }
}
