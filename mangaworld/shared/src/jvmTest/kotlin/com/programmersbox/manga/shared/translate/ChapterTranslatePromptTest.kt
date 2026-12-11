package com.programmersbox.manga.shared.translate

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.shared.reader.translate.MODEL_DOWNLOAD_TAG
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ChapterTranslatePromptTest {

    /** Requests over fakes, run in place, so a click's effects are visible at once. */
    private fun requests(setup: FakeChapterSetup, queue: FakeChapterQueue = FakeChapterQueue()) =
        ChapterTranslateRequests(
            queue = queue,
            setup = setup,
            notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
        )

    @Test
    fun firstTime_saysItDownloads_andShowsPair() = runComposeUiTest {
        val requests = requests(FakeChapterSetup(seen = false))
        setContent { ChapterTranslatePromptHost(requests, asDialog = false, onOpenTranslationSettings = {}) }
        requests.request(listOf(chapter(1), chapter(2), chapter(3)), "M", "https://m", "ja")

        onNodeWithTag(CHAPTER_PROMPT_SHEET_TAG).assertIsDisplayed()
        onNodeWithText("Translate 3 chapters").assertIsDisplayed()
        onNodeWithText("Downloads the chapter and translates it.").assertIsDisplayed()
        onNodeWithText("Japanese → English").assertIsDisplayed()
        onNodeWithText("From this title's settings").assertIsDisplayed()
        onNodeWithText("Cancel").assertIsDisplayed()
        onNode(hasText("Translate")).assertIsEnabled()
        onNodeWithTag(CHAPTER_PROMPT_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun firstTime_onDesktop_isADialog_namingTheChapter() = runComposeUiTest {
        val requests = requests(FakeChapterSetup(seen = false))
        setContent { ChapterTranslatePromptHost(requests, asDialog = true, onOpenTranslationSettings = {}) }
        requests.request(listOf(chapter(22)), "M", "https://m", "ja")

        onNodeWithTag(CHAPTER_PROMPT_DIALOG_TAG).assertIsDisplayed()
        onNodeWithText("Translate Chapter 22").assertIsDisplayed()
        onNodeWithText("Japanese → English").assertIsDisplayed()
        onNodeWithTag(CHAPTER_PROMPT_SHEET_TAG).assertDoesNotExist()

        onNodeWithText("Cancel").performClick()
        waitForIdle()
        assertNull(requests.prompt.value)
        onNodeWithTag(CHAPTER_PROMPT_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun missingModels_showsRows_translateDisabledUntilDone() = runComposeUiTest {
        val det = modelFile("det.onnx")
        val reader = modelFile("reader.onnx")
        val setup = FakeChapterSetup(missing = listOf(det, reader))
        val queue = FakeChapterQueue()
        val requests = requests(setup, queue)
        setContent { ChapterTranslatePromptHost(requests, asDialog = false, onOpenTranslationSettings = {}) }
        requests.request(listOf(chapter(1)), "M", "https://m", "ja")

        onNodeWithText("Download these first").assertIsDisplayed()
        onNodeWithText("det.onnx").assertIsDisplayed()
        onNodeWithText("reader.onnx").assertIsDisplayed()
        onAllNodesWithText("2.0 MB · Apache-2.0").assertCountEquals(2)
        onNode(hasText("Translate")).assertIsNotEnabled()

        onNodeWithTag(MODEL_DOWNLOAD_TAG + det.name).performClick()
        waitUntil { setup.downloads.subscriptionCount.value == 1 }
        setup.downloads.tryEmit(ModelDownload.Progress(det.name, 0.5f))
        waitForIdle()
        onNodeWithText("50%").assertIsDisplayed()
        onNodeWithTag(MODEL_DOWNLOAD_TAG + det.name).assertDoesNotExist()
        onNode(hasText("Translate")).assertIsNotEnabled()

        setup.missing = listOf(reader)
        setup.downloads.tryEmit(ModelDownload.Done)
        waitForIdle()
        onNodeWithText("det.onnx").assertDoesNotExist()
        onNode(hasText("Translate")).assertIsNotEnabled()

        onNodeWithTag(MODEL_DOWNLOAD_TAG + reader.name).performClick()
        waitUntil { setup.downloads.subscriptionCount.value == 1 }
        setup.missing = emptyList()
        setup.downloads.tryEmit(ModelDownload.Done)
        waitForIdle()
        onNodeWithText("Download these first").assertDoesNotExist()
        onNode(hasText("Translate")).assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(listOf(listOf(chapter(1).url) to jaEn), queue.enqueued)
    }

    @Test
    fun missingModels_namedAsInSettings_oneRowPerModel() = runComposeUiTest {
        val setup = FakeChapterSetup(missing = ModelManifest.detector + ModelManifest.japaneseReader)
        val requests = requests(setup)
        setContent { ChapterTranslatePromptHost(requests, asDialog = false, onOpenTranslationSettings = {}) }
        requests.request(listOf(chapter(1)), "M", "https://m", "ja")

        onNodeWithText("Text finder").assertIsDisplayed()
        onNodeWithText("10.5 MB · GPL-3.0").assertIsDisplayed()
        onNodeWithText("Japanese reader").assertIsDisplayed()
        onNodeWithText("7.0 MB · CC BY-NC-SA 4.0").assertIsDisplayed()
        onNodeWithText("charspot_nano.onnx").assertDoesNotExist()

        // One Download fetches every file of the model.
        onNodeWithTag(MODEL_DOWNLOAD_TAG + ModelManifest.japaneseReader.first().name).performClick()
        waitUntil { setup.downloads.subscriptionCount.value == 2 }
    }

    @Test
    fun noTarget_offersTranslationModels() = runComposeUiTest {
        val requests = requests(FakeChapterSetup(pair = null))
        var opened = 0
        setContent { ChapterTranslatePromptHost(requests, asDialog = false, onOpenTranslationSettings = { opened++ }) }
        requests.request(listOf(chapter(1)), "M", "https://m", "ja")

        onNodeWithText("No language to translate to").assertIsDisplayed()
        onNode(hasText("Translate")).assertIsNotEnabled()
        onNodeWithText("Open Translation models").performClick()
        waitForIdle()
        assertEquals(1, opened)
        assertNull(requests.prompt.value)
    }

    @Test
    fun noEngine_onDesktop_linksToTranslationSettings() = runComposeUiTest {
        val requests = requests(FakeChapterSetup(engine = false))
        var opened = 0
        setContent { ChapterTranslatePromptHost(requests, asDialog = true, onOpenTranslationSettings = { opened++ }) }
        requests.request(listOf(chapter(1)), "M", "https://m", "ja")

        onNodeWithText("No translator set up").assertIsDisplayed()
        onNode(hasText("Translate")).assertIsNotEnabled()
        onNodeWithText("Open Translation settings").performClick()
        waitForIdle()
        assertEquals(1, opened)
    }

    @Test
    fun confirm_enqueues_andMarksSeen() = runComposeUiTest {
        val setup = FakeChapterSetup(seen = false)
        val queue = FakeChapterQueue()
        val requests = requests(setup, queue)
        setContent { ChapterTranslatePromptHost(requests, asDialog = false, onOpenTranslationSettings = {}) }
        requests.request(listOf(chapter(1), chapter(2)), "M", "https://m", "ja")

        onNode(hasText("Translate")).performClick()
        waitForIdle()
        assertEquals(listOf(listOf(chapter(1).url, chapter(2).url) to jaEn), queue.enqueued)
        assertTrue(setup.seen)
        onNodeWithTag(CHAPTER_PROMPT_SHEET_TAG).assertDoesNotExist()
    }
}
