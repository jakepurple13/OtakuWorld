package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import com.programmersbox.kmpuiviews.presentation.components.translate.AUTO_DETECT_KEY
import com.programmersbox.kmpuiviews.presentation.components.translate.FROM_OPTION_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_BUTTON_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_FROM_TAG
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.Box as PageBox
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.reader.PageLanguages
import com.programmersbox.manga.pagetranslate.readers.FromRow
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation
import com.programmersbox.manga.pagetranslate.reader.SetupNeed
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TranslateOverlayUiTest {
    private val pages = (0..5).map { "p$it" }

    private fun done(url: String) = PageStage.Done(PageResult(url, 10, 10, "ja", "en", emptyList()), "/r.png", "/c.png")

    /**
     * Page 3 whose image slot shows the URL it was given, plus the chip for [currentPage].
     * [rendered] stands in for decoding the lettered page; null = not decoded yet.
     */
    @Composable
    private fun Reader(
        translation: ReaderTranslation,
        rendered: () -> Painter? = { ColorPainter(Color.Red) },
        currentPage: () -> Int = { 2 },
    ) {
        Box {
            TranslatedPage(
                url = "p2",
                translation = translation,
                zoomed = { false },
                renderedPainter = { rendered() },
            ) { shown, _ ->
                Box(Modifier.size(200.dp).testTag("page")) { Text("image:$shown") }
            }
            TranslateStatusChip(translation = translation, pages = pages, currentPage = currentPage())
        }
    }

    @Test
    fun buttonHidden_whenUnavailable() = runComposeUiTest {
        setContent {
            translateButtonState(FakeTranslation(available = false), alwaysShow = false)
                ?.let { TranslateIconButton(on = it, onClick = {}) }
        }
        onNodeWithTag(TRANSLATE_BUTTON_TAG).assertDoesNotExist()
    }

    @Test
    fun buttonShown_whenAvailable_orOnDesktop() = runComposeUiTest {
        var toggles = 0
        setContent {
            Box {
                translateButtonState(FakeTranslation(available = false), alwaysShow = true)
                    ?.let { TranslateIconButton(on = it, onClick = { toggles++ }) }
            }
        }
        onNodeWithTag(TRANSLATE_BUTTON_TAG).performClick()
        assertEquals(1, toggles)
    }

    @Test
    fun tapWhenOff_doesNothingNew() = runComposeUiTest {
        val fake = FakeTranslation(enabled = false)
        var taps = 0
        setContent {
            Box(Modifier.clickable { taps++ }) {
                TranslatedPage(url = "p2", translation = fake, zoomed = { false }) { shown, _ ->
                    Box(Modifier.size(200.dp).testTag("page")) { Text("image:$shown") }
                }
            }
        }
        onNodeWithTag("page", useUnmergedTree = true).performClick()
        assertEquals(1, taps)
        onNodeWithText("image:p2").assertIsDisplayed()
        onNodeWithTag(TRANSLATE_SWEEP_TAG, useUnmergedTree = true).assertDoesNotExist()
        assertEquals(emptyList(), fake.calls)
    }

    @Test
    fun finding_showsSweepAndChip() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = PageStage.Finding }
        setContent { Reader(fake) }
        mainClock.advanceTimeBy(500)
        onNodeWithTag(TRANSLATE_SWEEP_TAG, useUnmergedTree = true).assertExists()
        onNodeWithText("Finding text · page 3").assertIsDisplayed()
    }

    @Test
    fun noText_showsChip() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = PageStage.NoText }
        setContent { Reader(fake) }
        mainClock.advanceTimeBy(500)
        onNodeWithText("No text on this page").assertIsDisplayed()
        onNodeWithTag(TRANSLATE_SWEEP_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun failed_showsRetry_andOriginalImage() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = PageStage.Failed("Couldn't translate this page.") }
        setContent { Reader(fake) }
        mainClock.advanceTimeBy(500)
        onNodeWithText("image:p2").assertIsDisplayed()
        onNodeWithText("Couldn't translate", substring = true).assertIsDisplayed()
        onNodeWithText("Retry").performClick()
        assertTrue("retry:p2" in fake.calls)
    }

    @Test
    fun longStripChip_showsOncePerChapter() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply {
            listOf("p2", "p3").forEach { state(it).value = PageStage.Failed("Long-strip pages aren't supported yet.", retryable = false) }
        }
        var page by mutableStateOf(2)
        setContent { Reader(fake, currentPage = { page }) }
        mainClock.advanceTimeBy(500)
        onNodeWithText("Long-strip pages aren't supported yet.").assertIsDisplayed()
        page = 3
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("Long-strip pages aren't supported yet.").assertDoesNotExist()
        assertTrue(fake.state("p3").value is PageStage.Failed)
    }

    @Test
    fun readyChip_showsOncePerChapter() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply {
            listOf("p2", "p3", "p4", "p5").forEach { state(it).value = done(it) }
        }
        var page by mutableStateOf(2)
        setContent { Reader(fake, currentPage = { page }) }
        mainClock.advanceTimeBy(500)
        onNodeWithText("Translated · pages 4 and 5 ready").assertIsDisplayed()
        page = 3
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("ready", substring = true).assertDoesNotExist()
    }

    @Test
    fun done_showsRenderedPage_andReadyAhead() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply {
            listOf("p2", "p3", "p4").forEach { state(it).value = done(it) }
        }
        setContent { Reader(fake) }
        mainClock.advanceTimeBy(500)
        onNodeWithText("image:rendered:p2").assertIsDisplayed()
        onNodeWithText("Translated · pages 4 and 5 ready").assertIsDisplayed()
    }

    @Test
    fun done_keepsOriginalUntilLetteredPageDecoded_thenWipesAndSwaps() = runComposeUiTest {
        mainClock.autoAdvance = false
        val bubble = Bubble(0, PageBox(1f, 1f, 4f, 4f), null, isSfx = false, vertical = false)
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = PageStage.Finding }
        var decoded by mutableStateOf<Painter?>(null)
        setContent { Reader(fake, rendered = { decoded }) }
        mainClock.advanceTimeBy(100)

        fake.state("p2").value =
            PageStage.Done(PageResult("p2", 10, 10, "ja", "en", listOf(bubble, bubble.copy(id = 1))), "/r.png", "/c.png")
        mainClock.advanceTimeBy(2_000)
        // Not decoded: the original stays, nothing is drawn over it.
        onNodeWithText("image:p2").assertIsDisplayed()
        onNodeWithTag(TRANSLATE_REVEAL_TAG, useUnmergedTree = true).assertDoesNotExist()

        decoded = ColorPainter(Color.Red)
        mainClock.advanceTimeBy(200)
        // Wiping: the lettered page is drawn over the original, which is still loaded underneath.
        onNodeWithTag(TRANSLATE_REVEAL_TAG, useUnmergedTree = true).assertExists()
        onNodeWithText("image:p2").assertIsDisplayed()

        // 120 ms stagger + 350 ms wipe for the second bubble, then the swap.
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("image:rendered:p2").assertIsDisplayed()
        // The overlay keeps covering until the loader reports the lettered page shown.
        onNodeWithTag(TRANSLATE_REVEAL_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun overlayLeaves_whenLoaderReportsLetteredPageShown() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done("p2") }
        setContent {
            TranslatedPage(url = "p2", translation = fake, zoomed = { false }, renderedPainter = { ColorPainter(Color.Red) }) { shown, onShown ->
                if (shown != "p2") LaunchedEffect(shown) { onShown() }
                Box(Modifier.size(200.dp)) { Text("image:$shown") }
            }
        }
        mainClock.advanceTimeBy(500)
        onNodeWithText("image:rendered:p2").assertIsDisplayed()
        onNodeWithTag(TRANSLATE_REVEAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun newTarget_keepsOldLettering_whileRelettering_thenWipesTheNewOneIn() = runComposeUiTest {
        mainClock.autoAdvance = false
        val bubble = Bubble(0, PageBox(1f, 1f, 4f, 4f), null, isSfx = false, vertical = false)
        fun done(target: String) = PageStage.Done(PageResult("p2", 10, 10, "ja", target, listOf(bubble)), "/r-$target.png", "/c.png")
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done("en") }
        setContent {
            TranslatedPage(url = "p2", translation = fake, zoomed = { false }, renderedPainter = { ColorPainter(Color.Red) }) { shown, onShown ->
                if (shown != "p2") LaunchedEffect(shown) { onShown() }
                Box(Modifier.size(200.dp)) { Text("image:$shown") }
            }
        }
        mainClock.advanceTimeBy(500)
        onNodeWithText("image:rendered:p2").assertIsDisplayed()

        // Re-lettering for Spanish: the English page stays, never the original.
        fake.state("p2").value = PageStage.Translating(listOf(bubble), 10, 10, done = 0, total = 1)
        mainClock.advanceTimeBy(200)
        onNodeWithText("image:rendered:p2").assertIsDisplayed()
        onNodeWithText("image:p2").assertDoesNotExist()

        // The Spanish page wipes in over the English one, then content swaps to it.
        fake.state("p2").value = done("es")
        mainClock.advanceTimeBy(100)
        onNodeWithTag(TRANSLATE_REVEAL_TAG, useUnmergedTree = true).assertExists()
        onNodeWithText("image:rendered:p2").assertIsDisplayed()
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("image:rendered:p2:es").assertIsDisplayed()
    }

    @Test
    fun readAgain_dropsTheOldLettering_insteadOfHoldingIt() = runComposeUiTest {
        mainClock.autoAdvance = false
        val bubble = Bubble(0, PageBox(1f, 1f, 4f, 4f), null, isSfx = false, vertical = false)
        val fake = FakeTranslation(enabled = true).apply {
            state("p2").value = PageStage.Done(PageResult("p2", 10, 10, "ja", "en", listOf(bubble)), "/r.png", "/c.png")
        }
        setContent {
            TranslatedPage(url = "p2", translation = fake, zoomed = { false }, renderedPainter = { ColorPainter(Color.Red) }) { shown, onShown ->
                if (shown != "p2") LaunchedEffect(shown) { onShown() }
                Box(Modifier.size(200.dp)) { Text("image:$shown") }
            }
        }
        mainClock.advanceTimeBy(500)
        onNodeWithText("image:rendered:p2").assertIsDisplayed()

        // New From (or retry): reset, then read from scratch. Translating must not bring the old lettering back.
        fake.state("p2").value = null
        mainClock.advanceTimeBy(100)
        fake.state("p2").value = PageStage.Finding
        mainClock.advanceTimeBy(100)
        fake.state("p2").value = PageStage.Found(listOf(bubble), 10, 10, "ko")
        mainClock.advanceTimeBy(100)
        fake.state("p2").value = PageStage.Translating(listOf(bubble), 10, 10, done = 0, total = 1)
        mainClock.advanceTimeBy(100)
        onNodeWithText("image:p2").assertIsDisplayed()
        onNodeWithText("image:rendered:p2").assertDoesNotExist()
    }

    @Test
    fun chip_showsAgain_forEqualMessageOnAnotherPage() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply {
            state("p2").value = PageStage.NoText
            state("p3").value = PageStage.NoText
        }
        var page by mutableStateOf(2)
        setContent { Reader(fake, currentPage = { page }) }
        mainClock.advanceTimeBy(500)
        onNodeWithText("No text on this page").assertIsDisplayed()
        mainClock.advanceTimeBy(4_000)
        onNodeWithText("No text on this page").assertDoesNotExist()

        page = 3
        mainClock.advanceTimeBy(500)
        onNodeWithText("No text on this page").assertIsDisplayed()
    }

    @Test
    fun found_showsBubbleCount() = runComposeUiTest {
        mainClock.autoAdvance = false
        val bubble = com.programmersbox.manga.pagetranslate.model.Bubble(
            0, com.programmersbox.manga.pagetranslate.model.Box(1f, 1f, 4f, 4f), null, isSfx = false, vertical = false,
        )
        val fake = FakeTranslation(enabled = true).apply {
            state("p2").value = PageStage.Found(listOf(bubble, bubble.copy(id = 1)), 10, 10)
        }
        setContent { Reader(fake) }
        mainClock.advanceTimeBy(500)
        onNodeWithText("Reading 2 bubbles").assertIsDisplayed()
    }

    @Test
    fun translating_chipAndOutlinesShowProgress() = runComposeUiTest {
        mainClock.autoAdvance = false
        val bubble = Bubble(0, PageBox(1f, 1f, 4f, 4f), null, isSfx = false, vertical = false)
        val bubbles = listOf(bubble, bubble.copy(id = 1), bubble.copy(id = 2))
        val fake = FakeTranslation(enabled = true).apply {
            state("p2").value = PageStage.Translating(bubbles, 10, 10, done = 1, total = 3)
        }
        setContent { Reader(fake) }
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("Translating 2 of 3").assertIsDisplayed()
        onNodeWithTag(TRANSLATE_OUTLINES_TAG, useUnmergedTree = true).assertExists()
        // Bubble 1 is done (check), 2 is working (spinner), 3 still shows its number.
        onNodeWithText("3", useUnmergedTree = true).assertExists()
        onNodeWithText("1", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun setup_firstRun_confirmsLanguagesAndStarts() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent {
            TranslateSetupContent(
                need = SetupNeed.FirstRun(source = null, target = "en", missing = emptyList()),
                translation = fake,
                onOpenTranslationSettings = {},
                onOpenTranslationModels = {},
            )
        }
        onNodeWithText("Auto-detect").assertIsDisplayed()
        onNodeWithText("English").assertIsDisplayed()
        onNodeWithText("Change in Translation models").assertIsDisplayed()
        onNodeWithText("Start").performClick()
        assertTrue("start" in fake.calls)
    }

    @Test
    fun setup_firstRun_fromIsAPicker_rememberedOnStart() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent {
            TranslateSetupContent(
                need = SetupNeed.FirstRun(source = null, target = "en", missing = emptyList()),
                translation = fake,
                onOpenTranslationSettings = {},
                onOpenTranslationModels = {},
            )
        }
        onNodeWithTag(TRANSLATE_FROM_TAG).performClick()
        onNodeWithTag(FROM_OPTION_TAG + AUTO_DETECT_KEY).assertIsDisplayed()
        onNodeWithTag(FROM_OPTION_TAG + "zh").performClick()
        onNodeWithText("Chinese", substring = true).assertIsDisplayed()
        // Held until the sheet is confirmed: leaving it now must save nothing.
        assertTrue(fake.calls.none { it.startsWith("setLanguages") }, fake.calls.toString())

        onNodeWithText("Start").performClick()
        assertEquals(listOf("setLanguages:zh:en:true", "start"), fake.calls.filter { it.startsWith("setLanguages") || it == "start" })
    }


    @Test
    fun setup_firstRun_autoDetect_showsTheDetectedLanguageNote() = runComposeUiTest {
        val library = TranslatorPack("library", "Offline translator", 7_000_000)
        var need by mutableStateOf(SetupNeed.FirstRun(source = null, target = "en", missing = emptyList(), packs = listOf(library), detectedLanguagePacks = true))
        setContent {
            TranslateSetupContent(need = need, translation = FakeTranslation(), onOpenTranslationSettings = {}, onOpenTranslationModels = {})
        }
        onNodeWithText("Offline translator").assertIsDisplayed()
        onNodeWithText(DETECTED_LANGUAGE_PACKS_NOTE).assertIsDisplayed()

        need = need.copy(detectedLanguagePacks = false)
        onNodeWithText(DETECTED_LANGUAGE_PACKS_NOTE).assertDoesNotExist()
    }

    @Test
    fun setup_firstRun_fromPick_listsItsPacks_andSurvivesThePacksArriving() = runComposeUiTest {
        val fake = FakeTranslation()
        var need by mutableStateOf(SetupNeed.FirstRun(source = null, target = "en", missing = emptyList()))
        setContent {
            TranslateSetupContent(need = need, translation = fake, onOpenTranslationSettings = {}, onOpenTranslationModels = {})
        }
        onNodeWithTag(TRANSLATE_FROM_TAG).performClick()
        onNodeWithTag(FROM_OPTION_TAG + "zh").performClick()
        assertTrue("pickFirstRunSource:zh" in fake.calls, fake.calls.toString())

        // The controller fills in the pick's packs; the held pick stays.
        need = need.copy(packs = listOf(TranslatorPack("zh-en", "Chinese → English model", 30_000_000)))
        onNodeWithText("Chinese → English model").assertIsDisplayed()
        onNodeWithText("Chinese", substring = false).assertIsDisplayed()

        onNodeWithText("Start").performClick()
        assertEquals(listOf("setLanguages:zh:en:true", "start"), fake.calls.filter { it.startsWith("setLanguages") || it == "start" })
    }

    @Test
    fun setup_noReader_addAReaderOpensSettings() = runComposeUiTest {
        var added = 0
        setContent {
            TranslateSetupContent(
                need = SetupNeed.NoReader("ko"),
                translation = FakeTranslation(),
                onOpenTranslationSettings = {},
                onOpenTranslationModels = {},
                onAddReader = { added++ },
            )
        }
        onNodeWithText("No reader for Korean").assertIsDisplayed()
        onNodeWithText("Add a reader").performClick()
        assertEquals(1, added)
    }

    @Test
    fun chip_noReader_staysWithAddAReader() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = PageStage.NoReader("ko") }
        var added = 0
        setContent { TranslateStatusChip(translation = fake, pages = pages, currentPage = 2, onAddReader = { added++ }) }
        onNodeWithText("No reader for Korean").assertIsDisplayed()
        onNodeWithText("Add a reader").performClick()
        assertEquals(1, added)
        // Not auto-hidden: the action stays reachable.
        mainClock.advanceTimeBy(5_000)
        onNodeWithText("No reader for Korean").assertIsDisplayed()
    }

    @Test
    fun chip_noText_onAUserReaderPage_namesTheTextFinder() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply {
            fromRows.value = fromRows.value + FromRow("ko", "Korean reader")
            languages.value = PageLanguages("ko", "en", "en", null, true)
            state("p2").value = PageStage.NoText
        }
        setContent { TranslateStatusChip(translation = fake, pages = pages, currentPage = 2) }
        onNodeWithText(NO_TEXT_USER_READER).assertIsDisplayed()
    }

    @Test
    fun setup_noEngine_linksToTranslationModels() = runComposeUiTest {
        var settings = 0
        var models = 0
        setContent {
            TranslateSetupContent(
                need = SetupNeed.NoEngine,
                translation = FakeTranslation(),
                onOpenTranslationSettings = { settings++ },
                onOpenTranslationModels = { models++ },
            )
        }
        onNodeWithText("Open Translation models").performClick()
        assertEquals(1, models)
        assertEquals(0, settings)
    }

    @Test
    fun setup_noLanguage_linksToTranslationSettings() = runComposeUiTest {
        var settings = 0
        var models = 0
        setContent {
            TranslateSetupContent(
                need = SetupNeed.Language,
                translation = FakeTranslation(),
                onOpenTranslationSettings = { settings++ },
                onOpenTranslationModels = { models++ },
            )
        }
        onNodeWithText("Open Translation settings").performClick()
        assertEquals(1, settings)
        assertEquals(0, models)
    }

    @Test
    fun setup_models_listsFilesWithSizeAndLicence() = runComposeUiTest {
        val files = listOf(ModelFile("det.onnx", 10_502_045, "x", "GPL-3.0"), ModelFile("clean.onnx", 9_198_267, "x", "Apache-2.0"))
        setContent {
            TranslateSetupContent(need = SetupNeed.Models(files), translation = FakeTranslation(), onOpenTranslationSettings = {}, onOpenTranslationModels = {})
        }
        onNodeWithText("det.onnx").assertIsDisplayed()
        onNodeWithText("10.5 MB · GPL-3.0").assertIsDisplayed()
        onNodeWithText("Download · 19.7 MB").assertIsDisplayed()
    }

    @Test
    fun downloadProgress_isThrottled() = runTest {
        val out = flow {
            for (i in 0..1000) emit(ModelDownload.Progress("a", i / 1000f))
            emit(ModelDownload.Done)
        }.throttled().toList()
        assertTrue(out.size <= 102, "got ${out.size}")
        assertEquals(ModelDownload.Done, out.last())
    }

    // A done page whose bubble 0 sits at 20..80 dp of a 200 dp slot.
    private val originalBubble = Bubble(0, PageBox(10f, 10f, 40f, 40f), null, isSfx = false, vertical = false, source = "おい", translation = "Hey")
    private fun doneWithBubble() =
        PageStage.Done(PageResult("p2", 100, 100, "ja", "en", listOf(originalBubble)), "/r.png", "/c.png")

    @Composable
    private fun OriginalReader(
        fake: ReaderTranslation,
        original: () -> Boolean,
        originalPainter: Painter? = ColorPainter(Color.Red),
        onReaderTap: () -> Unit = {},
        onBubbleTap: (Int) -> Unit = {},
        peeking: () -> Boolean = { false },
        colorFilter: ColorFilter? = null,
    ) {
        Box(Modifier.clickable(onClick = onReaderTap)) {
            TranslatedPage(
                url = "p2",
                translation = fake,
                zoomed = { false },
                renderedPainter = { ColorPainter(Color.Blue) },
                onBubbleTap = onBubbleTap,
                original = original,
                peeking = peeking,
                originalPainter = { originalPainter },
                colorFilter = colorFilter,
            ) { shown, onShown ->
                if (shown != "p2") LaunchedEffect(shown) { onShown() }
                Box(Modifier.size(200.dp).testTag("page"))
            }
        }
    }

    @Test
    fun original_onDonePage_drawsOriginal_hidesRings_andTapsReachTheReader() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = doneWithBubble() }
        var showOriginal by mutableStateOf(true)
        var readerTaps = 0
        var bubbleTaps = 0
        setContent { OriginalReader(fake, { showOriginal }, onReaderTap = { readerTaps++ }, onBubbleTap = { bubbleTaps++ }) }
        waitForIdle()
        onNodeWithTag(TRANSLATE_ORIGINAL_TAG, useUnmergedTree = true).assertExists()
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(TRANSLATE_BADGE_TAG + 0, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(BUBBLE_TARGET_TAG + 0, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("page", useUnmergedTree = true).performTouchInput { click(Offset(50.dp.toPx(), 50.dp.toPx())) }
        assertEquals(1, readerTaps)
        assertEquals(0, bubbleTaps)
    }

    @Test
    fun original_off_againShowsRingsAndTargets() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = doneWithBubble() }
        var showOriginal by mutableStateOf(true)
        setContent { OriginalReader(fake, { showOriginal }) }
        waitForIdle()
        onNodeWithTag(BUBBLE_TARGET_TAG + 0, useUnmergedTree = true).assertDoesNotExist()
        showOriginal = false
        waitForIdle()
        onNodeWithTag(TRANSLATE_ORIGINAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assertExists()
        onNodeWithTag(BUBBLE_TARGET_TAG + 0, useUnmergedTree = true).assertExists()
    }

    @Test
    fun original_whileNotDone_drawsNothing() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = PageStage.Finding }
        setContent { OriginalReader(fake, { true }) }
        waitForIdle()
        onNodeWithTag(TRANSLATE_ORIGINAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun original_painterLoading_keepsTheLetteredPage() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = doneWithBubble() }
        setContent { OriginalReader(fake, { true }, originalPainter = null) }
        waitForIdle()
        onNodeWithTag(TRANSLATE_ORIGINAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assertExists()
    }

    @Test
    fun original_startsOff_thenOn_hidesRingsAndTargets() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = doneWithBubble() }
        var showOriginal by mutableStateOf(false)
        setContent { OriginalReader(fake, { showOriginal }) }
        waitForIdle()
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assertExists()
        showOriginal = true
        waitForIdle()
        onNodeWithTag(TRANSLATE_ORIGINAL_TAG, useUnmergedTree = true).assertExists()
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(BUBBLE_TARGET_TAG + 0, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun original_showOriginalFlow_flippedAfterComposition_showsTheOriginal() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = doneWithBubble() }
        // Collected like ZoomableImage does.
        setContent {
            val show = fake.showOriginal.collectAsState().value
            OriginalReader(fake, { show })
        }
        waitForIdle()
        onNodeWithTag(TRANSLATE_ORIGINAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        fake.setShowOriginal(true)
        waitForIdle()
        onNodeWithTag(TRANSLATE_ORIGINAL_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun original_peek_showsTheOriginalPill_showOriginalDoesNot() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = doneWithBubble() }
        var peeking by mutableStateOf(true)
        setContent { OriginalReader(fake, { true }, peeking = { peeking }) }
        waitForIdle()
        onNodeWithTag(TRANSLATE_PEEK_PILL_TAG, useUnmergedTree = true).assertExists()
        onNodeWithText("Original", useUnmergedTree = true).assertExists()
        // Show original (or Alt let go of while Show original is on): no pill.
        peeking = false
        waitForIdle()
        onNodeWithTag(TRANSLATE_ORIGINAL_TAG, useUnmergedTree = true).assertExists()
        onNodeWithTag(TRANSLATE_PEEK_PILL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun original_drawsWithTheReadersColorFilter() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = doneWithBubble() }
        setContent { OriginalReader(fake, { true }, colorFilter = ColorFilter.tint(Color.Green)) }
        waitForIdle()
        val pixels = onNodeWithTag(TRANSLATE_ORIGINAL_TAG, useUnmergedTree = true).captureToImage().toPixelMap()
        assertEquals(Color.Green, pixels[pixels.width / 2, pixels.height / 2])
    }

    @Test
    fun pageBubbleHover_reportsToHost() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = doneWithBubble() }
        val reports = mutableListOf<Int?>()
        setContent {
            TranslatedPage(
                url = "p2",
                translation = fake,
                zoomed = { false },
                renderedPainter = { ColorPainter(Color.Blue) },
                onBubbleTap = {},
                onBubbleHover = { reports += it },
            ) { shown, onShown ->
                if (shown != "p2") LaunchedEffect(shown) { onShown() }
                Box(Modifier.size(200.dp).testTag("page"))
            }
        }
        onNodeWithTag(BUBBLE_TARGET_TAG + 0, useUnmergedTree = true).performMouseInput {
            enter(center)
            exit()
        }
        waitForIdle()
        assertEquals(listOf(0, null), reports)
    }
}
