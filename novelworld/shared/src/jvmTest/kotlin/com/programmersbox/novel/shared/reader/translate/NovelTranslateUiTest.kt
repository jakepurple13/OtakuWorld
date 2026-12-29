package com.programmersbox.novel.shared.reader.translate

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.translate.FROM_LIST_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.FROM_OPTION_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TO_OPTION_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_FROM_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_SEARCH_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_TO_TAG
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.novel.shared.reader.FloatingBottomBar
import com.programmersbox.novel.shared.translate.BlockState
import com.programmersbox.novel.shared.translate.NovelLanguages
import com.programmersbox.novel.shared.translate.NovelSetup
import com.programmersbox.novel.shared.translate.NovelShow
import com.programmersbox.novel.shared.translate.NovelTranslation
import com.programmersbox.novel.shared.translate.ReadPosition
import com.programmersbox.novel.shared.translate.RunStatus
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_SWAP_TAG
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class FakeNovelTranslation : NovelTranslation {
    override val enabled = MutableStateFlow(false)
    override val setup = MutableStateFlow<NovelSetup?>(null)
    override val languages = MutableStateFlow<NovelLanguages?>(
        NovelLanguages(source = null, target = "en", globalTarget = "en", detected = "ja", remember = true)
    )
    override val status = MutableStateFlow<RunStatus?>(null)
    override val nextReady = MutableStateFlow(false)
    override val chapterTitle = MutableStateFlow<String?>(null)
    val calls = mutableListOf<String>()

    private val blocks = mutableMapOf<Int, MutableStateFlow<BlockState?>>()
    val positions = mutableListOf<ReadPosition>()

    override fun block(index: Int) = blocks.getOrPut(index) { MutableStateFlow(null) }
    override fun toggle() {
        calls += "toggle"
    }

    var packsFor: suspend (String?, String) -> List<TranslatorPack> = { _, _ -> emptyList() }
    override suspend fun packsFor(source: String?, target: String) = packsFor.invoke(source, target)

    override fun start(source: String?, target: String) {
        calls += "start $source $target"
        setup.value = null
    }

    override fun dismissSetup() {
        calls += "dismissSetup"
    }

    override fun retry() {
        calls += "retry"
    }

    override fun setLanguages(source: String?, target: String, remember: Boolean) {
        calls += "setLanguages $source $target $remember"
        languages.value = languages.value?.copy(source = source, target = target)
    }

    override fun setRemember(remember: Boolean) {
        calls += "setRemember $remember"
        languages.value = languages.value?.copy(remember = remember)
    }

    override fun edit(index: Int, text: String) {
        calls += "edit $index $text"
    }

    override fun retranslate(index: Int) {
        calls += "retranslate $index"
    }

    override fun retranslateChapter() {
        calls += "retranslateChapter"
    }

    override fun onPosition(position: ReadPosition) {
        positions += position
    }

    override suspend fun recentTargets(): List<String> = emptyList()
    override suspend fun packsNeeded(codes: List<String>): Set<String> = emptySet()
}

@OptIn(ExperimentalTestApi::class, ExperimentalAnimationApi::class)
class NovelTranslateUiTest {
    private val buttonDescription = "Translate chapter. Hold for options"

    @Test
    fun `every status has its chip`() {
        fun chip(status: RunStatus?, nextReady: Boolean = false) = novelChip(status, "en", nextReady)

        assertNull(chip(null))
        assertEquals(
            NovelChip("Downloading Japanese pack", 0.5f, null, false),
            chip(RunStatus.DownloadingPack("Japanese pack", 0.5f)),
        )
        assertEquals(
            NovelChip("Downloading Japanese pack", null, null, false),
            chip(RunStatus.DownloadingPack("Japanese pack", null)),
        )
        assertEquals(
            NovelChip("Japanese pack is waiting for Wi-Fi", null, ChipAction.Cancel, false),
            chip(RunStatus.WaitingForWifi("Japanese pack")),
        )
        assertEquals(NovelChip("Translating 7 of 42", 7f / 42, null, false), chip(RunStatus.Translating(7, 42)))
        assertEquals(NovelChip("Translated", null, null, true), chip(RunStatus.Finished))
        assertEquals(
            NovelChip("Translated · next chapter ready", null, null, true),
            chip(RunStatus.Finished, nextReady = true),
        )
        assertEquals(
            NovelChip("1 paragraph was not translated", null, ChipAction.Retry, false),
            chip(RunStatus.Incomplete(1)),
        )
        assertEquals(
            NovelChip("2 paragraphs were not translated", null, ChipAction.Retry, false),
            chip(RunStatus.Incomplete(2)),
        )
        assertEquals(NovelChip("No luck", null, ChipAction.Retry, false), chip(RunStatus.Stopped("No luck", true)))
        assertEquals(NovelChip("No luck", null, null, false), chip(RunStatus.Stopped("No luck", false)))
        assertEquals(NovelChip("This chapter is already in English", null, null, true), chip(RunStatus.SameLanguage))
        assertEquals(
            NovelChip("Couldn't tell the language", null, ChipAction.Pick, false),
            chip(RunStatus.UnknownLanguage),
        )
    }

    private fun ComposeUiTest.bar(translate: Boolean, onClick: () -> Unit = {}, onHold: () -> Unit = {}) = setContent {
        MaterialTheme {
            FloatingBottomBar(
                onPageSelectClick = {},
                onNextChapter = {},
                onPreviousChapter = {},
                onChapterShow = {},
                chapterNumber = "1",
                chapterCount = "3",
                currentPage = 1,
                pages = 1,
                showBlur = false,
                isAmoledMode = false,
                previousButtonEnabled = true,
                nextButtonEnabled = true,
                translate = if (translate) {
                    { NovelTranslateBarItem(on = false, onClick = onClick, onHold = onHold, popover = {}) }
                } else null,
            )
        }
    }

    @Test
    fun `without translation the bar has three items`() = runComposeUiTest {
        bar(translate = false)
        onNodeWithText("Previous").assertIsDisplayed()
        onNodeWithText("Next").assertIsDisplayed()
        onNodeWithText("Chapters").assertIsDisplayed()
        onNodeWithText("Translate").assertDoesNotExist()
        onNodeWithContentDescription(buttonDescription).assertDoesNotExist()
    }

    @Test
    fun `a tap toggles and a hold opens options`() = runComposeUiTest {
        var taps = 0
        var holds = 0
        bar(translate = true, onClick = { taps++ }, onHold = { holds++ })
        onNodeWithContentDescription(buttonDescription).performClick()
        waitForIdle()
        assertEquals(1 to 0, taps to holds)

        onNodeWithContentDescription(buttonDescription).performTouchInput { longClick() }
        waitForIdle()
        assertEquals(1 to 1, taps to holds)
    }

    private fun ComposeUiTest.setupSheet(
        translation: FakeNovelTranslation,
        setup: () -> NovelSetup,
        sendsText: Boolean = false,
        onOpenModels: () -> Unit = {},
    ) = setContent {
        MaterialTheme {
            NovelSetupContent(setup(), translation, sendsText = sendsText, onOpenModels = onOpenModels)
        }
    }

    @Test
    fun `the setup sheet starts with the shown languages`() = runComposeUiTest {
        val translation = FakeNovelTranslation()
        var setup by mutableStateOf<NovelSetup>(NovelSetup.FirstRun(null, null, "en", emptyList()))
        setupSheet(translation, { setup })
        onNodeWithText("Auto-detect").assertIsDisplayed()
        onNodeWithText("English").assertIsDisplayed()

        setup = NovelSetup.FirstRun(null, "ja", "en", emptyList())
        waitForIdle()
        onNodeWithText("Auto-detect · Japanese found").assertIsDisplayed()

        onNodeWithText("Start").performClick()
        assertEquals(listOf("start null en"), translation.calls)
    }

    @Test
    fun `the setup sheet names packs, with sizes when known`() = runComposeUiTest {
        val packs = listOf(TranslatorPack("ja", "Japanese pack"), TranslatorPack("m", "Translator model", 30_000_000))
        setupSheet(FakeNovelTranslation(), { NovelSetup.FirstRun(null, "ja", "en", packs) }, sendsText = true)
        onNodeWithText("Japanese pack").assertIsDisplayed()
        onNodeWithText("Translator model").assertIsDisplayed()
        onNodeWithText("30.0 MB").assertIsDisplayed()
        onNodeWithText("Chapter text is sent to your server", substring = true).assertIsDisplayed()
    }

    @Test
    fun `no engine links to translation models`() = runComposeUiTest {
        var opened = 0
        setupSheet(FakeNovelTranslation(), { NovelSetup.NoEngine }, onOpenModels = { opened++ })
        onNodeWithText("No translator set up").assertIsDisplayed()
        onNodeWithText("Open Translation models").performClick()
        assertEquals(1, opened)
    }

    private fun ComposeUiTest.options(
        translation: FakeNovelTranslation,
        windowWidth: () -> Dp = { 400.dp },
        show: () -> NovelShow = { NovelShow.Translation },
        onShow: (NovelShow) -> Unit = {},
        onDismiss: () -> Unit = {},
    ) = setContent {
        MaterialTheme {
            NovelTranslateOptionsContent(
                translation = translation,
                show = show(),
                onShow = onShow,
                translateNext = true,
                onTranslateNext = {},
                windowWidth = windowWidth(),
                onDismiss = onDismiss,
            )
        }
    }

    @Test
    fun `side by side is offered only at 840 dp`() = runComposeUiTest {
        var width by mutableStateOf(839.dp)
        val picked = mutableListOf<NovelShow>()
        options(FakeNovelTranslation(), windowWidth = { width }, onShow = { picked += it })
        onNodeWithText("Both").assertIsDisplayed()
        onNodeWithText("Side by side").assertDoesNotExist()

        width = 840.dp
        waitForIdle()
        onNodeWithText("Side by side").performClick()
        assertEquals(listOf(NovelShow.SideBySide), picked)
    }

    @Test
    fun `picking from the lists calls setLanguages with the remember switch`() = runComposeUiTest {
        val translation = FakeNovelTranslation()
        options(translation)

        onNodeWithTag(TRANSLATE_FROM_TAG).performClick()
        onNodeWithTag(FROM_LIST_TAG).performScrollToNode(hasTestTag(FROM_OPTION_TAG + "ja"))
        onNodeWithTag(FROM_OPTION_TAG + "ja").performClick()
        waitForIdle()

        onNodeWithContentDescription("Remember for this title").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag(TRANSLATE_TO_TAG).performScrollTo().performClick()
        onNodeWithTag(TRANSLATE_SEARCH_TAG).performTextInput("Spanish")
        onNodeWithTag(TO_OPTION_TAG + "es").performScrollTo().performClick()
        waitForIdle()

        assertEquals(
            listOf("setLanguages ja en true", "setRemember false", "setLanguages ja es false"),
            translation.calls,
        )
        // Picking never turns translation on
        assertTrue("toggle" !in translation.calls)
    }

    @Test
    fun `the finished chip leaves after three seconds and a failure stays`() = runComposeUiTest {
        var chip by mutableStateOf(novelChip(RunStatus.Finished, "en", false))
        mainClock.autoAdvance = false
        setContent {
            MaterialTheme { NovelTranslateChip(chip, barShown = true, barHeight = 100.dp, onAction = {}) }
        }
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("Translated").assertIsDisplayed()
        mainClock.advanceTimeBy(3_000)
        onNodeWithText("Translated").assertDoesNotExist()

        chip = novelChip(RunStatus.Incomplete(2), "en", false)
        mainClock.advanceTimeBy(10_000)
        onNodeWithText("2 paragraphs were not translated").assertIsDisplayed()
        onNodeWithText("Retry").assertIsDisplayed()
    }

    @Test
    fun `the chip sits above the bar and at the bottom edge without it`() = runComposeUiTest {
        var barShown by mutableStateOf(true)
        setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(400.dp, 600.dp).testTag("page")) {
                    NovelTranslateChip(
                        novelChip(RunStatus.Translating(1, 2), "en", false),
                        barShown = barShown,
                        barHeight = 120.dp,
                        onAction = {},
                    )
                }
            }
        }
        fun chipBottom(): Dp = onNodeWithTag(NOVEL_CHIP_TAG).getBoundsInRoot().bottom
        val pageBottom = { onNodeWithTag("page").getBoundsInRoot().bottom }
        waitForIdle()
        assertEquals((pageBottom() - 120.dp).value, chipBottom().value, 1f)

        barShown = false
        waitForIdle()
        assertEquals((pageBottom() - CHIP_EDGE_GAP).value, chipBottom().value, 1f)
    }

    @Test
    fun `T toggles and Shift T opens options`() = runComposeUiTest {
        var toggles = 0
        var opened by mutableStateOf(false)
        var opens = 0
        setContent {
            MaterialTheme {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                Box(
                    Modifier
                        .requiredSize(600.dp)
                        .novelTranslateKeys(onToggle = { toggles++ }, onOptions = { opens++; opened = true })
                        .focusRequester(focus)
                        .focusable()
                        .testTag("reader")
                ) {
                    // As in the reader: the options, with their search field, in a popover of their own
                    if (opened) {
                        com.programmersbox.kmpuiviews.presentation.components.translate.TranslatePopover({ opened = false }) {
                            NovelTranslateOptionsContent(
                                translation = remember { FakeNovelTranslation() },
                                show = NovelShow.Translation,
                                onShow = {},
                                translateNext = true,
                                onTranslateNext = {},
                                windowWidth = 400.dp,
                                onDismiss = {},
                            )
                        }
                    }
                }
            }
        }
        waitForIdle()
        onNodeWithTag("reader").performKeyInput { pressKey(Key.T) }
        assertEquals(1 to 0, toggles to opens)

        onNodeWithTag("reader").performKeyInput {
            withKeyDown(Key.CtrlLeft) { pressKey(Key.T) }
            withKeyDown(Key.MetaLeft) { pressKey(Key.T) }
            withKeyDown(Key.AltLeft) { pressKey(Key.T) }
        }
        assertEquals(1 to 0, toggles to opens)

        onNodeWithTag("reader").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.T) } }
        assertEquals(1 to 1, toggles to opens)

        onNodeWithTag(TRANSLATE_TO_TAG).performClick()
        onNodeWithTag(TRANSLATE_SEARCH_TAG).performClick()
        onNodeWithTag(TRANSLATE_SEARCH_TAG).performKeyInput {
            pressKey(Key.T)
            withKeyDown(Key.ShiftLeft) { pressKey(Key.T) }
        }
        waitForIdle()
        assertEquals(1 to 1, toggles to opens)
    }

    /** Picks Spanish in the sheet's To list. */
    private fun ComposeUiTest.pickSpanish() {
        onNodeWithTag(TRANSLATE_TO_TAG).performScrollTo().performClick()
        onNodeWithTag(TRANSLATE_SEARCH_TAG).performTextInput("Spanish")
        onNodeWithTag(TO_OPTION_TAG + "es").performScrollTo().performClick()
        waitForIdle()
    }

    @Test
    fun `a changed pick lists that pair's packs and Start takes it`() = runComposeUiTest {
        val translation = FakeNovelTranslation()
        translation.packsFor = { source, target ->
            listOf(TranslatorPack("$source-$target", "Model to $target", 12_000_000))
        }
        val offered = listOf(TranslatorPack("m", "Model to en", 30_000_000))
        setupSheet(translation, { NovelSetup.FirstRun(null, "ja", "en", offered) })
        pickSpanish()

        onNodeWithText("Model to es").performScrollTo().assertIsDisplayed()
        onNodeWithText("12.0 MB").assertExists()
        onNodeWithText("Model to en").assertDoesNotExist()

        onNodeWithText("Start").performScrollTo().performClick()
        assertEquals(listOf("start null es"), translation.calls)
    }

    @Test
    fun `a late pack list of an earlier pick is dropped`() = runComposeUiTest {
        val spanish = CompletableDeferred<List<TranslatorPack>>()
        val translation = FakeNovelTranslation()
        translation.packsFor = { _, target ->
            if (target == "es") spanish.await() else listOf(TranslatorPack(target, "Model to $target"))
        }
        setupSheet(translation, { NovelSetup.FirstRun(null, "ja", "en", emptyList()) })
        pickSpanish()
        onNodeWithTag(TRANSLATE_TO_TAG).performScrollTo().performClick()
        onNodeWithTag(TRANSLATE_SEARCH_TAG).performTextInput("French")
        onNodeWithTag(TO_OPTION_TAG + "fr").performScrollTo().performClick()
        waitForIdle()

        spanish.complete(listOf(TranslatorPack("es", "Model to es")))
        waitForIdle()
        onNodeWithText("Model to fr").assertExists()
        onNodeWithText("Model to es").assertDoesNotExist()
    }

    private fun ComposeUiTest.sheet(translation: FakeNovelTranslation) {
        translation.setup.value = NovelSetup.FirstRun(null, "ja", "en", emptyList())
        setContent {
            MaterialTheme {
                val setup by translation.setup.collectAsState()
                setup?.let { NovelSetupSheet(it, translation, sendsText = false, onOpenModels = {}) }
            }
        }
        waitForIdle()
    }

    @Test
    fun `the sheet slides away before Start, which runs once`() = runComposeUiTest {
        val translation = FakeNovelTranslation()
        sheet(translation)
        mainClock.autoAdvance = false
        onNodeWithText("Start").performClick()
        mainClock.advanceTimeByFrame()
        // Still sliding
        assertEquals(emptyList(), translation.calls)
        onNodeWithText("Start").performClick()
        mainClock.autoAdvance = true
        waitForIdle()
        assertEquals(listOf("start null en"), translation.calls)
        onNodeWithText("Start").assertDoesNotExist()
    }

    @Test
    fun `dismissing the sheet while it slides away still starts once`() = runComposeUiTest {
        val translation = FakeNovelTranslation()
        sheet(translation)
        mainClock.autoAdvance = false
        onNodeWithText("Start").performClick()
        mainClock.advanceTimeByFrame()
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .onFirst()
            .performSemanticsAction(SemanticsActions.Dismiss)
        mainClock.autoAdvance = true
        waitForIdle()
        assertEquals(listOf("start null en"), translation.calls)
    }

    @Test
    fun `the setup fields say their value`() = runComposeUiTest {
        setupSheet(FakeNovelTranslation(), { NovelSetup.FirstRun(null, "ja", "en", emptyList()) })
        onNodeWithTag(TRANSLATE_FROM_TAG)
            .assert(hasContentDescription("Translate from: Auto-detect · Japanese found"))
        onNodeWithTag(TRANSLATE_TO_TAG).assert(hasContentDescription("Translate to: English"))
    }

    private fun ComposeUiTest.liveRegion() = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))

    @Test
    fun `a screen reader hears a new status, not its progress`() = runComposeUiTest {
        var status by mutableStateOf<RunStatus>(RunStatus.Translating(1, 42))
        setContent {
            MaterialTheme {
                NovelTranslateChip(novelChip(status, "en", false), barShown = true, barHeight = 100.dp, onAction = {})
            }
        }
        liveRegion().assertContentDescriptionEquals("Translating 1 of 42")
        status = RunStatus.Translating(7, 42)
        waitForIdle()
        onNodeWithText("Translating 7 of 42").assertIsDisplayed()
        liveRegion().assertContentDescriptionEquals("Translating 1 of 42")

        status = RunStatus.Incomplete(2)
        waitForIdle()
        liveRegion().assertContentDescriptionEquals("2 paragraphs were not translated")
    }

    @Test
    fun `the chip's buttons retry, cancel and pick`() = runComposeUiTest {
        val translation = FakeNovelTranslation()
        translation.enabled.value = true
        var status by mutableStateOf<RunStatus>(RunStatus.Incomplete(1))
        var picks = 0
        setContent {
            MaterialTheme {
                NovelTranslateChip(
                    novelChip(status, "en", false),
                    barShown = true,
                    barHeight = 100.dp,
                    onAction = { translation.onChipAction(it) { picks++ } },
                )
            }
        }
        onNodeWithText("Retry").performClick()
        status = RunStatus.WaitingForWifi("Japanese pack")
        waitForIdle()
        onNodeWithText("Cancel").performClick()
        status = RunStatus.UnknownLanguage
        waitForIdle()
        onNodeWithText("Pick").performClick()

        assertEquals(listOf("retry", "toggle"), translation.calls)
        assertEquals(1, picks)
    }

    @Test
    fun `a chip on its way out does nothing`() = runComposeUiTest {
        val actions = mutableListOf<ChipAction>()
        var chip by mutableStateOf(novelChip(RunStatus.WaitingForWifi("Japanese pack"), "en", false))
        setContent {
            MaterialTheme { NovelTranslateChip(chip, barShown = true, barHeight = 100.dp, onAction = { actions += it }) }
        }
        waitForIdle()
        mainClock.autoAdvance = false
        chip = null
        mainClock.advanceTimeByFrame()
        onNodeWithText("Cancel").performClick()
        assertEquals(emptyList(), actions)
    }

    @Test
    fun `cancel never turns translation back on`() {
        val translation = FakeNovelTranslation()
        translation.onChipAction(ChipAction.Cancel) {}
        assertEquals(emptyList(), translation.calls)
    }

    @Test
    fun `a tap that gets the same answer shows it again`() = runComposeUiTest {
        val translation = FakeNovelTranslation()
        val toggle = TranslateToggle(translation)
        mainClock.autoAdvance = false
        setContent {
            MaterialTheme {
                NovelTranslateChip(
                    novelChip(RunStatus.SameLanguage, "en", false),
                    barShown = true,
                    barHeight = 100.dp,
                    onAction = {},
                    askedAgain = toggle.turnedOn,
                )
            }
        }
        mainClock.advanceTimeBy(5_000)
        onNodeWithText("This chapter is already in English").assertDoesNotExist()

        toggle()
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("This chapter is already in English").assertIsDisplayed()
        assertEquals(listOf("toggle"), translation.calls)
    }

    @Test
    fun `retranslate works only while translation is on`() = runComposeUiTest {
        val translation = FakeNovelTranslation()
        var dismissed = 0
        options(translation, onDismiss = { dismissed++ })
        val retranslate = onNodeWithText("Retranslate chapter")
        retranslate.performScrollTo().assertIsNotEnabled().assertHeightIsAtLeast(48.dp)
        retranslate.performClick()
        assertEquals(emptyList(), translation.calls)

        translation.enabled.value = true
        waitForIdle()
        retranslate.assertIsEnabled().performClick()
        assertEquals(listOf("retranslateChapter"), translation.calls)
        assertEquals(1, dismissed)
    }

    @Test
    fun `swap turns the found language into the target`() = runComposeUiTest {
        val translation = FakeNovelTranslation()
        options(translation)
        onNodeWithTag(TRANSLATE_SWAP_TAG).performClick()
        assertEquals(listOf("setLanguages en ja true"), translation.calls)
    }
}

