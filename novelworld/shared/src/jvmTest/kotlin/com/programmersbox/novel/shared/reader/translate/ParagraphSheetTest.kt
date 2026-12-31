package com.programmersbox.novel.shared.reader.translate

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.novel.shared.reader.ReadViewModel
import com.programmersbox.novel.shared.reader.ReadViewModelFixture
import com.programmersbox.novel.shared.reader.ReaderPage
import com.programmersbox.novel.shared.reader.html.ChapterBlock
import com.programmersbox.novel.shared.reader.ReaderChapters
import com.programmersbox.novel.shared.reader.html
import com.programmersbox.novel.shared.reader.rememberReaderPage
import com.programmersbox.novel.shared.translate.BlockState
import com.programmersbox.novel.shared.translate.NovelShow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ParagraphSheetTest {
    private val fixture = ReadViewModelFixture()
    private val translation = FakeNovelTranslation().apply { enabled.value = true }
    private lateinit var vm: ReadViewModel
    private var show by mutableStateOf(NovelShow.Translation)
    private val opened = mutableListOf<String>()
    private val copied = mutableListOf<String>()
    private val haptics = mutableListOf<HapticFeedbackType>()
    private var registry by mutableStateOf(SaveableStateRegistry(null) { true })
    private var isShown by mutableStateOf(true)
    private var toggles = 0
    private var options = 0

    @AfterTest
    fun tearDown() = fixture.close()

    private val chapter = html((0 until 40).joinToString("") { "<p>Original $it.</p>" })
    private val blocks = (0 until 40).map { ChapterBlock.Paragraph(AnnotatedString("Original $it.")) }

    private fun done(index: Int, text: String = "Translated $index.") {
        translation.block(index).value = BlockState.Done(text, edited = false)
    }

    @Suppress("DEPRECATION")
    private fun ComposeUiTest.show(content: KmpStorage = chapter) {
        fixture.onLoad = { flowOf(listOf(content)) }
        vm = fixture.viewModel(2)
        setContent {
            if (isShown) CompositionLocalProvider(
                LocalSaveableStateRegistry provides registry,
                LocalReducedMotionOverride provides true,
                LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) {
                        opened += uri
                    }
                },
                LocalClipboardManager provides object : ClipboardManager {
                    override fun getText(): AnnotatedString? = null
                    override fun setText(annotatedString: AnnotatedString) {
                        copied += annotatedString.text
                    }
                },
                LocalHapticFeedback provides object : HapticFeedback {
                    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                        haptics += hapticFeedbackType
                    }
                },
            ) {
                MaterialTheme {
                    // The reader's shortcuts, around the chapters as in the reader
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    Box(
                        Modifier
                            .novelTranslateKeys(onToggle = { toggles++ }, onOptions = { options++ })
                            .focusRequester(focus)
                            .focusable()
                            .testTag("keys")
                    ) {
                        ReaderChapters(
                            viewModel = vm,
                            livePage = rememberReaderPage(vm),
                            textSize = 16,
                            viewportHeight = 600.dp,
                            topSpace = 0.dp,
                            bottomSpace = 0.dp,
                            modifier = Modifier.requiredSize(400.dp, 600.dp).testTag("reader"),
                            translation = translation,
                            translationShow = show,
                        )
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { !vm.isLoadingPages }
        waitForIdle()
    }

    private fun ComposeUiTest.block(text: String) = onNodeWithText(text, substring = true)

    private fun ComposeUiTest.hold(text: String) {
        block(text).performTouchInput { longClick() }
        waitForIdle()
    }

    private fun ComposeUiTest.sheets() = onAllNodesWithTag(PARAGRAPH_SHEET_TAG).fetchSemanticsNodes().size

    private fun ComposeUiTest.button(description: String) = onNodeWithContentDescription(description)

    /** A click beside the desktop dialog, which is what closes it from outside. */
    private fun ComposeUiTest.dismiss() {
        onNodeWithTag(PARAGRAPH_SHEET_TAG).performMouseInput { click(Offset(-60f, -60f)) }
        waitForIdle()
    }

    @Test
    fun `holding a translated block opens it and doesn't toggle the bars`() = runComposeUiTest {
        done(3)
        show()
        val bars = vm.showInfo
        hold("Translated 3.")
        assertEquals(1, sheets())
        assertEquals(bars, vm.showInfo)
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
        onNodeWithText("Original 3.").assertExists()
        onNodeWithText("Original · Japanese").assertExists()
        onNodeWithText("Translation · English").assertExists()
    }

    @Test
    fun `a tap on a translated block still toggles the bars`() = runComposeUiTest {
        done(3)
        show()
        val bars = vm.showInfo
        block("Translated 3.").performTouchInput { click() }
        waitForIdle()
        assertEquals(!bars, vm.showInfo)
        assertEquals(0, sheets())
    }

    @Test
    fun `holding an untranslated block does nothing`() = runComposeUiTest {
        translation.block(4).value = BlockState.Working
        translation.block(5).value = BlockState.Failed
        show()
        listOf("Original 3.", "Original 4.", "Original 5.").forEach {
            hold(it)
            block(it).performMouseInput { rightClick() }
            waitForIdle()
        }
        assertEquals(0, sheets())
        assertEquals(emptyList(), haptics)
    }

    @Test
    fun `nothing opens while translation is off`() = runComposeUiTest {
        translation.enabled.value = false
        done(3)
        show()
        hold("Original 3.")
        assertEquals(0, sheets())
    }

    @Test
    fun `a right click opens it on desktop`() = runComposeUiTest {
        done(3)
        show()
        val bars = vm.showInfo
        block("Translated 3.").performMouseInput { rightClick() }
        waitForIdle()
        assertEquals(1, sheets())
        assertEquals(bars, vm.showInfo)
        assertEquals(emptyList(), haptics)
    }

    @Test
    fun `it opens from either side of a pair`() = runComposeUiTest {
        done(3)
        show = NovelShow.Both
        show()
        hold("Original 3.")
        assertEquals(1, sheets())
    }

    @Test
    fun `a scroll that starts on a translated block doesn't open it`() = runComposeUiTest {
        (0 until 40).forEach { done(it) }
        show()
        val before = block("Translated 8.").getUnclippedBoundsInRoot().top
        block("Translated 8.").performTouchInput {
            down(center)
            moveBy(Offset(0f, -viewConfiguration.touchSlop))
            moveBy(Offset(0f, -60f))
            advanceEventTime(1_000)
            up()
        }
        waitForIdle()
        assertEquals(0, sheets())
        assertTrue(block("Translated 8.").getUnclippedBoundsInRoot().top < before, "It didn't scroll")
    }

    @Test
    fun `a link in an untouched part still opens, and a hold on a block doesn't open one`() = runComposeUiTest {
        // A translation has no links, but the original under it does
        done(0, "Translated.")
        show = NovelShow.Both
        show(html("""<p><a href="https://a.example/">A link that is the whole paragraph</a></p>"""))
        block("A link").performTouchInput { click(centerLeft + Offset(20f, 0f)) }
        waitForIdle()
        assertEquals(listOf("https://a.example/"), opened)
        block("A link").performTouchInput { longClick(centerLeft + Offset(20f, 0f)) }
        waitForIdle()
        assertEquals(1, sheets())
        assertEquals(1, opened.size)
    }

    @Test
    fun `a screen reader opens it with an action`() = runComposeUiTest {
        done(3)
        show()
        val actions = block("Translated 3.").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Translation options"), actions.map { it.label })
        assertTrue(
            block("Original 4.").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().isEmpty()
        )
        runOnIdle { actions.single().action() }
        waitForIdle()
        assertEquals(1, sheets())
    }

    @Test
    fun `copy takes the translation and the small button the original`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        button("Copy the translation").performClick()
        onNodeWithText("Copied").assertExists()
        button("Copy the original").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(listOf("Translated 3.", "Original 3."), copied)
    }

    @Test
    fun `saving an edit calls onEdit and a blank edit can't be saved`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        button("Edit translation").performClick()
        onNodeWithText("Edit translation").assertExists()
        val field = button("Translation")
        field.performTextClearance()
        button("Save translation").assertIsNotEnabled()
        field.performTextInput("   ")
        button("Save translation").assertIsNotEnabled()
        field.performTextReplacement("Mine.")
        button("Save translation").assertIsEnabled().assertHeightIsAtLeast(48.dp).performClick()
        waitForIdle()
        assertEquals(listOf("edit 3 Mine."), translation.calls)
        assertEquals(0, sheets())
    }

    @Test
    fun `saving unchanged text only closes the editor`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        button("Edit translation").performClick()
        button("Save translation").performClick()
        waitForIdle()
        assertEquals(emptyList(), translation.calls)
        assertEquals(1, sheets())
        button("Translation").assertDoesNotExist()
    }

    @Test
    fun `an edit in progress stays when dismissed from outside`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        button("Edit translation").performClick()
        button("Translation").performTextReplacement("Half")
        dismiss()
        assertEquals(1, sheets())
        onNodeWithText("Half").assertExists()
        button("Cancel editing").performClick()
        waitForIdle()
        dismiss()
        assertEquals(0, sheets())
    }

    @Test
    fun `retranslate asks for that block and closes`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        button("Retranslate this paragraph").performClick()
        waitForIdle()
        assertEquals(listOf("retranslate 3"), translation.calls)
        assertEquals(0, sheets())
    }

    @Test
    fun `it follows the block's text, but not into an edit`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        done(3, "Newer.")
        waitForIdle()
        assertEquals(2, onAllNodesWithText("Newer.").fetchSemanticsNodes().size)
        button("Edit translation").performClick()
        done(3, "Newest.")
        waitForIdle()
        assertEquals(
            "Newer.",
            button("Translation").fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text,
        )
    }

    @Test
    fun `it closes when the block stops being translated`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        translation.block(3).value = BlockState.Working
        waitForIdle()
        assertEquals(0, sheets())
        done(3)
        waitForIdle()
        assertEquals(0, sheets())
    }

    @Test
    fun `it closes when translation is turned off`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        translation.enabled.value = false
        waitForIdle()
        assertEquals(0, sheets())
    }

    @Test
    fun `it closes when the chapter changes`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        runOnIdle { vm.currentChapter = 1 }
        waitForIdle()
        assertEquals(0, sheets())
    }

    @Test
    fun `the source is called Original when no language is known`() = runComposeUiTest {
        translation.languages.value = translation.languages.value?.copy(detected = null)
        done(3)
        show()
        hold("Translated 3.")
        onNodeWithText("Original").assertExists()
    }

    @Test
    fun `the reader's shortcuts rest while it is open`() = runComposeUiTest {
        done(3)
        show()
        fun press() {
            onNodeWithTag(if (sheets() > 0) PARAGRAPH_SHEET_TAG else "keys").performKeyInput {
                pressKey(Key.T)
                withKeyDown(Key.ShiftLeft) { pressKey(Key.T) }
            }
        }
        block("Translated 3.").performMouseInput { rightClick() }
        waitForIdle()
        press()
        assertEquals(0 to 0, toggles to options)
        dismiss()
        press()
        assertEquals(1 to 1, toggles to options)
    }

    @OptIn(InternalComposeTracingApi::class)
    @Test
    fun `opening it neither moves the page nor composes blocks`() = runComposeUiTest {
        (0 until 40).forEach { done(it) }
        show()
        val before = block("Translated 3.").getUnclippedBoundsInRoot()
        val composed = mutableListOf<String>()
        Composer.setTracer(object : CompositionTracer {
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                composed += info
            }

            override fun traceEventEnd() = Unit
            override fun isTraceInProgress() = true
        })
        try {
            hold("Translated 3.")
        } finally {
            Composer.setTracer(null)
        }
        assertEquals(1, sheets())
        assertEquals(before, onAllNodesWithText("Translated 3.").onFirst().getUnclippedBoundsInRoot())
        fun times(name: String) = composed.count { ".$name (" in it }
        assertEquals(listOf(0, 0), listOf(times("TranslatedBlock"), times("ChapterBlocks")), "$composed")
    }

    @Test
    fun `the phone sheet keeps an edit in progress too`() = runComposeUiTest {
        var dismissed = 0
        setContent {
            MaterialTheme {
                ParagraphSheet("A", "B", "Japanese", "English", onEdit = {}, onRetranslate = {}, onDismiss = { dismissed++ }, asDialog = false)
            }
        }
        fun dismissSheet() {
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
                .onFirst()
                .performSemanticsAction(SemanticsActions.Dismiss)
            waitForIdle()
        }
        button("Edit translation").performClick()
        button("Translation").performTextReplacement("Half")
        dismissSheet()
        assertEquals(0, dismissed)
        onNodeWithText("Half").assertExists()
        button("Cancel editing").performClick()
        waitForIdle()
        dismissSheet()
        assertEquals(1, dismissed)
    }

    @Test
    fun `the phone sheet slides away and then saves or retranslates once`() = listOf(false, true).forEach { retranslate ->
        runComposeUiTest {
            val calls = mutableListOf<String>()
            var open by mutableStateOf(true)
            setContent {
                MaterialTheme {
                    if (open) {
                        ParagraphSheet(
                            "A", "B", "Japanese", "English",
                            onEdit = { calls += "edit $it" },
                            onRetranslate = { calls += "retranslate" },
                            onDismiss = {
                                calls += "dismiss"
                                open = false
                            },
                            asDialog = false,
                        )
                    }
                }
            }
            if (retranslate) {
                button("Retranslate this paragraph").performClick()
            } else {
                button("Edit translation").performClick()
                button("Translation").performTextReplacement(" C ")
                button("Save translation").performClick()
            }
            waitForIdle()
            assertEquals(listOf(if (retranslate) "retranslate" else "edit C", "dismiss"), calls)
            assertEquals(0, sheets())
        }
    }

    @Test
    fun `the buttons stay on screen with a long paragraph`() = listOf(false, true).forEach { asDialog ->
        runComposeUiTest {
            val long = "A long paragraph. ".repeat(600)
            setContent {
                MaterialTheme {
                    ParagraphSheet(long, long, "Japanese", "English", onEdit = {}, onRetranslate = {}, onDismiss = {}, asDialog = asDialog)
                }
            }
            button("Retranslate this paragraph").assertIsDisplayed()
            button("Edit translation").performClick()
            button("Save translation").assertIsDisplayed()
            button("Cancel editing").assertIsDisplayed()
        }
    }

    @Test
    fun `a finger that stops a fling and rests doesn't open it`() = runComposeUiTest {
        (0 until 40).forEach { done(it) }
        show()
        val reader = onNodeWithTag("reader")
        fun top() = block("Translated 20.").getUnclippedBoundsInRoot().top
        mainClock.autoAdvance = false
        reader.performTouchInput { swipeUp(startY = 500f, endY = 300f, durationMillis = 60) }
        mainClock.advanceTimeByFrame()
        val early = top()
        mainClock.advanceTimeByFrame()
        assertTrue(top() < early, "It isn't flinging")
        reader.performTouchInput { down(center) }
        mainClock.advanceTimeBy(1_500)
        reader.performTouchInput { up() }
        mainClock.autoAdvance = true
        waitForIdle()
        assertEquals(0, sheets())
        assertEquals(emptyList(), haptics)
        // At rest it works again
        reader.performTouchInput { longClick() }
        waitForIdle()
        assertEquals(1, sheets())
    }

    /** As a rotation does: save, throw the page away, and compose it again. StateRestorationTester can't on desktop. */
    private fun ComposeUiTest.restore() {
        val saved = runOnIdle { registry.performSave() }
        isShown = false
        waitForIdle()
        registry = SaveableStateRegistry(saved) { true }
        isShown = true
        waitForIdle()
    }

    private fun ComposeUiTest.draft() =
        button("Translation").fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    @Test
    fun `the sheet and a draft survive a restore`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        restore()
        assertEquals(1, sheets())
        button("Edit translation").performClick()
        button("Translation").performTextReplacement("Half")
        restore()
        assertEquals(1, sheets())
        assertEquals("Half", draft())
        button("Save translation").performClick()
        waitForIdle()
        assertEquals(listOf("edit 3 Half"), translation.calls)
    }

    @Test
    fun `after a restore it waits for the page`() = runComposeUiTest {
        done(3)
        var page by mutableStateOf<ReaderPage>(ReaderPage.Blocks(blocks, emptyMap()))
        val held = mutableStateOf<HeldParagraph?>(null)
        setContent {
            MaterialTheme { HeldParagraphSheet(held, translation, page, isOpenChapter = { true }) }
        }
        held.value = HeldParagraph(chapter = 0, url = "a", index = 3)
        waitForIdle()
        button("Edit translation").performClick()
        button("Translation").performTextReplacement("Half")
        listOf(ReaderPage.Loading, ReaderPage.Plain("")).forEach {
            page = it
            waitForIdle()
            assertEquals(HeldParagraph(0, "a", 3), held.value)
        }
        page = ReaderPage.Blocks(blocks, emptyMap())
        waitForIdle()
        assertEquals("Half", draft())
        // A page without that paragraph closes it
        page = ReaderPage.Blocks(blocks.take(2), emptyMap())
        waitForIdle()
        assertEquals(null, held.value)
    }

    @Test
    fun `a restore into another chapter closes it`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        button("Edit translation").performClick()
        button("Translation").performTextReplacement("Half")
        // As after the process died: the reader opens on another chapter than the one in the saved state
        runOnIdle { vm.currentChapter = 1 }
        restore()
        assertEquals(0, sheets())
        assertEquals(emptyList(), translation.calls)
    }

    private fun ComposeUiTest.type(text: String) {
        button("Edit translation").performClick()
        button("Translation").performTextReplacement(text)
    }

    @Test
    fun `a retranslation doesn't take a draft away`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        type("Half")
        translation.block(3).value = BlockState.Working
        waitForIdle()
        assertEquals("Half", draft())
        done(3, "Newer.")
        waitForIdle()
        assertEquals("Half", draft())
        translation.block(3).value = BlockState.Working
        waitForIdle()
        button("Save translation").performClick()
        waitForIdle()
        assertEquals(listOf("edit 3 Half"), translation.calls)
        assertEquals(0, sheets())
    }

    @Test
    fun `an untouched editor closes when its block is translated again`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        button("Edit translation").performClick()
        translation.block(3).value = BlockState.Working
        waitForIdle()
        assertEquals(0, sheets())
    }

    @Test
    fun `translation off or another chapter closes a draft too`() = listOf(false, true).forEach { otherChapter ->
        runComposeUiTest {
            translation.enabled.value = true
            done(3)
            show()
            hold("Translated 3.")
            type("Half")
            runOnIdle { if (otherChapter) vm.currentChapter = 1 else translation.enabled.value = false }
            waitForIdle()
            assertEquals(0, sheets())
        }
    }

    @Test
    fun `an edit doesn't reach a chapter that came while the sheet slid away`() = runComposeUiTest {
        done(3)
        var open by mutableStateOf(true)
        val held = mutableStateOf<HeldParagraph?>(HeldParagraph(chapter = 0, url = "a", index = 3))
        setContent {
            MaterialTheme {
                HeldParagraphSheet(
                    held, translation, ReaderPage.Blocks(blocks, emptyMap()),
                    isOpenChapter = { open },
                    asDialog = false,
                )
            }
        }
        waitForIdle()
        type("Half")
        mainClock.autoAdvance = false
        button("Save translation").performClick()
        mainClock.advanceTimeByFrame()
        assertEquals(1, sheets())
        open = false
        mainClock.autoAdvance = true
        waitForIdle()
        assertEquals(0, sheets())
        assertEquals(null, held.value)
        assertEquals(emptyList(), translation.calls)
    }

    @Test
    fun `an unknown target leaves no separator behind`() = runComposeUiTest {
        setContent {
            MaterialTheme { ParagraphSheet("A", "B", "Original", "", onEdit = {}, onRetranslate = {}, onDismiss = {}) }
        }
        onNodeWithText("Translation").assertExists()
    }

    @Test
    fun `a screen reader hears that it was copied`() = runComposeUiTest {
        done(3)
        show()
        hold("Translated 3.")
        fun announced() = onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        listOf("Copy the translation", "Copy the original").forEach {
            mainClock.autoAdvance = false
            assertEquals(emptyList(), announced())
            button(it).performClick()
            mainClock.advanceTimeBy(300)
            assertEquals(listOf("Copied"), announced())
            mainClock.autoAdvance = true
            waitForIdle()
            mainClock.advanceTimeBy(3_000)
        }
    }
}
