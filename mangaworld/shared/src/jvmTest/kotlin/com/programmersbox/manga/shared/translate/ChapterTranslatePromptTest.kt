package com.programmersbox.manga.shared.translate

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.shared.reader.translate.MODEL_DOWNLOAD_TAG
import com.programmersbox.sharedcomponents.notifier.BannerKind
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ChapterTranslatePromptTest {

    /** Requests over fakes, run in place, so a click's effects are visible at once. */
    private fun requests(
        setup: FakeChapterSetup,
        queue: FakeChapterQueue = FakeChapterQueue(),
        notifier: DefaultInAppNotifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)),
    ) =
        ChapterTranslateRequests(
            queue = queue,
            setup = setup,
            notifier = notifier,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
        )

    @Test
    fun firstTime_saysItDownloads_andShowsPair() = runComposeUiTest {
        val requests = requests(FakeChapterSetup(seen = false))
        setContent { ChapterTranslatePromptHost(requests, asDialog = false, onOpenTranslationSettings = {}, onOpenTranslationModels = {}) }
        requests.request(listOf(chapter(1), chapter(2), chapter(3)), "M", "https://m")

        onNodeWithTag(CHAPTER_PROMPT_SHEET_TAG).assertIsDisplayed()
        onNodeWithText("Translate 3 chapters").assertIsDisplayed()
        onNodeWithText("Downloads the chapter and translates it.").assertIsDisplayed()
        onNodeWithTag(CHAPTER_PROMPT_FROM_TAG).assertTextContains("Japanese")
        onNodeWithTag(CHAPTER_PROMPT_TO_TAG).assertTextContains("English")
        onNodeWithText("Cancel").assertIsDisplayed()
        onNode(hasText("Translate")).assertIsEnabled()
        onNodeWithTag(CHAPTER_PROMPT_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun firstTime_onDesktop_isADialog_namingTheChapter() = runComposeUiTest {
        val requests = requests(FakeChapterSetup(seen = false))
        setContent { ChapterTranslatePromptHost(requests, asDialog = true, onOpenTranslationSettings = {}, onOpenTranslationModels = {}) }
        requests.request(listOf(chapter(22)), "M", "https://m")

        onNodeWithTag(CHAPTER_PROMPT_DIALOG_TAG).assertIsDisplayed()
        onNodeWithText("Translate Chapter 22").assertIsDisplayed()
        onNodeWithTag(CHAPTER_PROMPT_FROM_TAG).assertTextContains("Japanese")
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
        setContent { ChapterTranslatePromptHost(requests, asDialog = false, onOpenTranslationSettings = {}, onOpenTranslationModels = {}) }
        requests.request(listOf(chapter(1)), "M", "https://m")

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
        setContent { ChapterTranslatePromptHost(requests, asDialog = false, onOpenTranslationSettings = {}, onOpenTranslationModels = {}) }
        requests.request(listOf(chapter(1)), "M", "https://m")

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
    fun noTarget_linksToTranslationHub() = runComposeUiTest {
        val requests = requests(FakeChapterSetup(pair = null))
        var settings = 0
        var models = 0
        setContent {
            ChapterTranslatePromptHost(
                requests,
                asDialog = false,
                onOpenTranslationSettings = { settings++ },
                onOpenTranslationModels = { models++ },
            )
        }
        requests.request(listOf(chapter(1)), "M", "https://m")

        onNodeWithText("No language to translate to").assertIsDisplayed()
        onNodeWithText("Pick one on the Translation page.").assertIsDisplayed()
        onNode(hasText("Translate")).assertIsNotEnabled()
        onNodeWithText("Open Translation settings").performClick()
        waitForIdle()
        assertEquals(1, settings)
        assertEquals(0, models)
        assertNull(requests.prompt.value)
    }

    @Test
    fun noReader_saysSo_translateDisabled_andAddAReaderOpensSettings() = runComposeUiTest {
        val queue = FakeChapterQueue()
        val requests = requests(FakeChapterSetup(pair = ChapterPair("ko", "en", LetterStyle()), noReader = setOf("ko")), queue)
        var added = 0
        setContent {
            ChapterTranslatePromptHost(
                requests,
                asDialog = false,
                onOpenTranslationSettings = {},
                onOpenTranslationModels = {},
                onAddReader = { added++ },
            )
        }
        requests.request(listOf(chapter(1)), "M", "https://m")

        onNodeWithText("No reader for Korean").assertIsDisplayed()
        onNode(hasText("Translate")).assertIsNotEnabled()
        onNodeWithText("Add a reader").performClick()
        waitForIdle()
        assertEquals(1, added)
        assertNull(requests.prompt.value)
        assertTrue(queue.enqueued.isEmpty())
    }

    @Test
    fun noEngine_onDesktop_linksToTranslationModels() = runComposeUiTest {
        val requests = requests(FakeChapterSetup(engine = false))
        var settings = 0
        var models = 0
        setContent {
            ChapterTranslatePromptHost(
                requests,
                asDialog = true,
                onOpenTranslationSettings = { settings++ },
                onOpenTranslationModels = { models++ },
            )
        }
        requests.request(listOf(chapter(1)), "M", "https://m")

        onNodeWithText("No translator set up").assertIsDisplayed()
        onNode(hasText("Translate")).assertIsNotEnabled()
        onNodeWithText("Open Translation models").performClick()
        waitForIdle()
        assertEquals(1, models)
        assertEquals(0, settings)
        assertNull(requests.prompt.value)
    }

    @Test
    fun confirm_enqueues_andMarksSeen() = runComposeUiTest {
        val setup = FakeChapterSetup(seen = false)
        val queue = FakeChapterQueue()
        val requests = requests(setup, queue)
        setContent { ChapterTranslatePromptHost(requests, asDialog = false, onOpenTranslationSettings = {}, onOpenTranslationModels = {}) }
        requests.request(listOf(chapter(1), chapter(2)), "M", "https://m")

        onNode(hasText("Translate")).performClick()
        waitForIdle()
        assertEquals(listOf(listOf(chapter(1).url, chapter(2).url) to jaEn), queue.enqueued)
        assertTrue(setup.seen)
        onNodeWithTag(CHAPTER_PROMPT_SHEET_TAG).assertDoesNotExist()
    }

    private fun notifier() = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))

    private fun DefaultInAppNotifier.shown(kind: BannerKind) =
        banners.value.filter { it.kind == kind }.map { it.title to it.subtitle }

    @Test
    fun holdToPick_tap_enqueuesAutoToDefault_noPrompt() {
        val queue = FakeChapterQueue()
        val requests = requests(FakeChapterSetup(pair = autoEn, seen = true, ask = false), queue)
        requests.request(listOf(chapter(1)), "M", "https://m", pick = false)

        assertEquals(autoEn, queue.enqueued.single().second)
        assertNull(requests.prompt.value)
    }

    @Test
    fun askEveryTime_tap_opensPrompt() {
        val queue = FakeChapterQueue()
        val requests = requests(FakeChapterSetup(pair = autoEn, ask = true), queue)
        requests.request(listOf(chapter(1)), "M", "https://m")

        assertNotNull(requests.prompt.value)
        assertTrue(queue.enqueued.isEmpty())
    }

    @Test
    fun pick_opensPrompt_evenWhenReady() {
        val queue = FakeChapterQueue()
        val requests = requests(FakeChapterSetup(pair = autoEn), queue)
        requests.request(listOf(chapter(1)), "M", "https://m", pick = true)

        assertTrue(assertNotNull(requests.prompt.value).ready)
        assertTrue(queue.enqueued.isEmpty())
    }

    @Test
    fun confirm_usesPickedPair_keepsDefault() = runTest {
        val setup = FakeChapterSetup(pair = autoEn)
        val queue = FakeChapterQueue()
        val requests = requests(setup, queue)
        requests.request(listOf(chapter(1)), "M", "https://m", pick = true)

        requests.setLanguages("ja", "es")
        requests.confirm()

        assertEquals(listOf(listOf(chapter(1).url) to ChapterPair("ja", "es", LetterStyle())), queue.enqueued)
        assertEquals("en", assertNotNull(setup.defaultPair("https://m")).target)
        assertNull(requests.prompt.value)
    }

    @Test
    fun setLanguages_refreshesMissing() {
        val ko = listOf(modelFile("ko"))
        val requests = requests(FakeChapterSetup(pair = autoEn, missingBySource = mapOf("ko" to ko)))
        requests.request(listOf(chapter(1)), "M", "https://m", pick = true)
        assertTrue(assertNotNull(requests.prompt.value).ready)

        requests.setLanguages("ko", "en")

        val prompt = assertNotNull(requests.prompt.value)
        assertEquals(ko, prompt.missing)
        assertEquals(ChapterPair("ko", "en", LetterStyle()), prompt.pair)
        assertFalse(prompt.ready)
    }

    @Test
    fun request_skipsAlreadyTranslatedInPickedTarget() {
        val queue = FakeChapterQueue()
        val notifier = notifier()
        val requests = requests(FakeChapterSetup(pair = autoEn, stored = mapOf(chapter(1).url to "en")), queue, notifier)

        requests.request(listOf(chapter(1), chapter(2)), "M", "https://m")
        assertEquals(listOf(listOf(chapter(2).url) to autoEn), queue.enqueued)

        requests.request(listOf(chapter(1)), "M", "https://m")
        assertEquals(1, queue.enqueued.size)
        assertEquals(listOf("Chapter 1 is already in English" to null), notifier.shown(BannerKind.Info))
    }

    @Test
    fun requestGroups_allAlreadyTranslated_noticeCountsNoSourceSkips() {
        val queue = FakeChapterQueue()
        val notifier = notifier()
        val stored = mapOf(chapter(1).url to "en", chapter(2).url to "en")
        val requests = requests(FakeChapterSetup(pair = autoEn, stored = stored), queue, notifier)

        requests.requestGroups(
            listOf(ChapterGroup(listOf(chapter(1), chapter(2)), "M", "https://m")),
            pick = false,
            downloaded = true,
            skippedNoSource = 3,
        )

        assertTrue(queue.enqueued.isEmpty())
        assertEquals(listOf("2 chapters are already in English · skipped 3" to null), notifier.shown(BannerKind.Info))
    }

    @Test
    fun requestGroups_enqueuesOncePerTitle_toastCountsSkips() {
        val queue = FakeChapterQueue()
        val notifier = notifier()
        val requests = requests(FakeChapterSetup(pair = autoEn), queue, notifier)

        requests.requestGroups(
            listOf(
                ChapterGroup(listOf(chapter(1), chapter(2)), "A", "https://a"),
                ChapterGroup(listOf(chapter(3)), "B", "https://b"),
            ),
            pick = false,
            downloaded = true,
            skippedNoSource = 1,
        )

        assertEquals(
            listOf(listOf(chapter(1).url, chapter(2).url) to autoEn, listOf(chapter(3).url) to autoEn),
            queue.enqueued,
        )
        assertEquals(listOf("Translating 3 chapters" to "Auto-detect → English · skipped 1"), notifier.shown(BannerKind.Success))
    }
}
