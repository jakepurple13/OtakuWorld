package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.manga.pagetranslate.PageStage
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

    /** A page whose image slot shows the URL it was given, plus the chip for page 3. */
    @androidx.compose.runtime.Composable
    private fun Reader(translation: ReaderTranslation, onTap: () -> Unit = {}) {
        Box(Modifier.clickable(onClick = onTap)) {
            TranslatedPage(url = "p2", translation = translation, headers = emptyMap(), zoomed = { false }) { shown ->
                Box(Modifier.size(200.dp).testTag("page")) { Text("image:$shown") }
            }
            TranslateStatusChip(translation = translation, pages = pages, currentPage = 2)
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
                TranslatedPage(url = "p2", translation = fake, headers = emptyMap(), zoomed = { false }) { shown ->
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
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = PageStage.Failed("boom") }
        setContent { Reader(fake) }
        mainClock.advanceTimeBy(500)
        onNodeWithText("image:p2").assertIsDisplayed()
        onNodeWithText("Couldn't translate", substring = true).assertIsDisplayed()
        onNodeWithText("Retry").performClick()
        assertTrue("retry:p2" in fake.calls)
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
    fun setup_firstRun_confirmsLanguagesAndStarts() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent {
            TranslateSetupContent(
                need = SetupNeed.FirstRun(source = null, target = "en", missing = emptyList()),
                translation = fake,
                onOpenTranslationSettings = {},
            )
        }
        onNodeWithText("Auto-detect").assertIsDisplayed()
        onNodeWithText("English").assertIsDisplayed()
        onNodeWithText("Change in Translation models").assertIsDisplayed()
        onNodeWithText("Start").performClick()
        assertTrue("start" in fake.calls)
    }

    @Test
    fun setup_noEngine_linksToTranslationSettings() = runComposeUiTest {
        var opened = 0
        setContent {
            TranslateSetupContent(need = SetupNeed.NoEngine, translation = FakeTranslation(), onOpenTranslationSettings = { opened++ })
        }
        onNodeWithText("Open Translation settings").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun setup_models_listsFilesWithSizeAndLicence() = runComposeUiTest {
        val files = listOf(ModelFile("det.onnx", 10_502_045, "x", "GPL-3.0"), ModelFile("clean.onnx", 9_198_267, "x", "Apache-2.0"))
        setContent {
            TranslateSetupContent(need = SetupNeed.Models(files), translation = FakeTranslation(), onOpenTranslationSettings = {})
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
}
