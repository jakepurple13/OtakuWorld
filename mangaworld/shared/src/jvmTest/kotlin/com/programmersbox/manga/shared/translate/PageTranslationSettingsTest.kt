package com.programmersbox.manga.shared.translate

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.translation.TranslationHubOptions
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.cache.ChapterTranslationInfo
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelGroup
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.models.ModelManifestSpec
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.stage.Cleaner
import com.programmersbox.manga.pagetranslate.stage.Letterer
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import com.programmersbox.manga.pagetranslate.stage.TextDetector
import com.programmersbox.manga.pagetranslate.stage.TextReader
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class PageTranslationSettingsTest {

    private val viewModelStore = ViewModelStore()

    private val detector = ModelFile("det.onnx", 10, "x", "GPL-3.0")
    private val japanese = listOf(ModelFile("ja.onnx", 20, "x", "CC BY-NC-SA 4.0"), ModelFile("ja.json", 5, "x", "CC BY-NC-SA 4.0"))
    private val cleaner = ModelFile("clean.onnx", 7, "x", "Apache-2.0")
    private val manifest = ModelManifestSpec(
        detector = listOf(detector), bubbles = emptyList(), japaneseReader = japanese,
        paddleReader = emptyList(), cleaner = listOf(cleaner),
    )

    private fun tmp() = createTempDirectory("pts").toFile().also { it.deleteOnExit() }

    private val modelDir = tmp()
    private val models = ModelStore(HttpClient(MockEngine { respond("", HttpStatusCode.NotFound) }), modelDir.path, manifest)
    private val cacheDir = File(tmp(), "pages")
    private val cache = PageCache(cacheDir.path)

    /** Records each release with whether the files were still there when it came. */
    private val stages = object : StageFactory {
        val released = mutableListOf<Pair<List<String>, Boolean>>()
        override suspend fun detector(): TextDetector = error("unused")
        override suspend fun reader(script: SourceScript): TextReader = error("unused")
        override suspend fun cleaner(): Cleaner = error("unused")
        override fun letterer(): Letterer = error("unused")
        override fun release(files: List<ModelFile>, then: () -> Unit) {
            released += files.map { it.name } to files.all { File(models.path(it)).exists() }
            then()
        }

        override fun close() = Unit
    }

    private fun install(vararg files: ModelFile) = files.forEach { File(models.path(it)).writeBytes(ByteArray(it.bytes.toInt())) }

    /** A cached page dir of [bytes]; [usedAt] dates its page.json (none: a put still writing, dated by the dir). */
    private fun cachePage(name: String, bytes: Int, usedAt: Long?) {
        val dir = File(cacheDir, name).apply { mkdirs() }
        File(dir, "clean.png").writeBytes(ByteArray(bytes))
        if (usedAt != null) {
            File(dir, "page.json").apply { writeText("{}") }.setLastModified(usedAt)
            dir.setLastModified(usedAt)
        }
    }

    private val notifierScope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val notifier = DefaultInAppNotifier(notifierScope)
    private fun banners() = notifier.banners.value.map { it.title }

    /** Serves [bodies] by file name (404 otherwise) on the test scheduler. */
    private fun TestScope.store(bodies: Map<String, ByteArray>) = ModelStore(
        HttpClient(MockEngine(MockEngineConfig().apply {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { req ->
                val body = bodies[req.url.encodedPath.substringAfterLast('/')]
                if (body == null) respond("", HttpStatusCode.NotFound)
                else respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, body.size.toString()))
            }
        })),
        modelDir.path,
        manifest,
    )

    private fun TestScope.viewModel(queue: ChapterTranslateQueue? = null, store: ModelStore = models): PageTranslationSettingsViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return PageTranslationSettingsViewModel(store, stages, cache, queue, notifier, io = StandardTestDispatcher(testScheduler))
            .also { viewModelStore.put("vm", it) }
    }

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
        notifierScope.cancel()
    }

    private fun PageTranslationSettingsViewModel.row(id: String) = state.value.groups.single { it.group.id == id }

    @Test
    fun rows_showSizeAndLicence() = runTest {
        install(detector)
        val vm = viewModel()
        advanceUntilIdle()

        val rows = vm.state.value.groups
        assertEquals(listOf("Text finder", "Japanese reader", "Cleaner"), rows.map { it.group.label })
        assertEquals(GroupRow(manifest.groups()[1], 25, listOf("CC BY-NC-SA 4.0"), installed = false, progress = null), rows[1])
        assertTrue(vm.row("detector").installed)
        assertEquals(listOf("GPL-3.0"), vm.row("detector").licences)
    }

    @Test
    fun rows_showSizeAndLicence_onScreen() = runComposeUiTest {
        val state = PageTranslationSettingsState(groups = ModelManifest.groups().map { GroupRow(it, it.bytes, it.licences, false, null) })
        var table by mutableStateOf(false)
        setContent { MaterialTheme { Section(state, table) } }

        onNodeWithText("Page translation").assertIsDisplayed()
        onNodeWithText("Text finder").assertIsDisplayed()
        onNodeWithText("10.5 MB ·").assertIsDisplayed()
        onNodeWithText("GPL-3.0").assertIsDisplayed()
        onNodeWithText("Japanese reader").assertIsDisplayed()
        onNodeWithText("7.0 MB ·").assertIsDisplayed()
        onNodeWithText("CC BY-NC-SA 4.0").assertIsDisplayed()
        onNodeWithText("Chinese and Latin reader").assertIsDisplayed()
        onNodeWithTag(MODEL_ACTION_TAG + "cleaner").assertIsEnabled()

        table = true
        waitForIdle()
        onNodeWithText("MODEL").assertIsDisplayed()
        onNodeWithText("LICENCE").assertIsDisplayed()
        onNodeWithText("10.5 MB").assertIsDisplayed()
        onNodeWithText("Used for Japanese").assertIsDisplayed()
        onNodeWithText("Used for Chinese and Latin-script languages").assertIsDisplayed()
    }

    @Test
    fun delete_releasesStagesThenDeletes() = runTest {
        install(detector, *japanese.toTypedArray())
        val vm = viewModel()
        advanceUntilIdle()
        val reader = vm.row("japaneseReader").group

        vm.delete(reader)
        advanceUntilIdle()

        assertEquals(listOf(listOf("ja.onnx", "ja.json") to true), stages.released, "released while the files were still there")
        assertTrue(japanese.none { File(models.path(it)).exists() })
        assertFalse(vm.row("japaneseReader").installed)
        assertTrue(vm.row("detector").installed, "other models stay")
        assertTrue(File(models.path(detector)).exists())
    }

    @Test
    fun delete_disabledWhileChapterRunning() = runTest {
        install(detector)
        val queue = FakeChapterQueue()
        val vm = viewModel(queue)
        queue.rows.value = listOf(ChapterTranslateProgress("u", "Chapter 1", "Title", ChapterTranslationUiState.Translating(1, 9)))
        advanceUntilIdle()
        assertTrue(vm.state.value.chapterRunning)

        vm.delete(vm.row("detector").group)
        advanceUntilIdle()

        assertTrue(stages.released.isEmpty())
        assertTrue(File(models.path(detector)).exists())
        assertTrue(vm.row("detector").installed)

        queue.rows.value = listOf(ChapterTranslateProgress("u", "Chapter 1", "Title", ChapterTranslationUiState.Translated("en")))
        advanceUntilIdle()
        assertFalse(vm.state.value.chapterRunning, "a finished chapter frees the models")
    }

    @Test
    fun delete_disabledWhileChapterRunning_onScreen() = runComposeUiTest {
        val rows = ModelManifest.groups().map { GroupRow(it, it.bytes, it.licences, installed = true, progress = null) }
        var running by mutableStateOf(true)
        val deleted = mutableListOf<String>()
        setContent {
            MaterialTheme {
                Section(PageTranslationSettingsState(groups = rows, chapterRunning = running), table = false, onDelete = { deleted += it.id })
            }
        }

        onNodeWithTag(MODEL_ACTION_TAG + "detector").assertIsNotEnabled()
        assertEquals(rows.size, onAllNodesWithText("In use").fetchSemanticsNodes().size)
        onNodeWithText("A chapter is translating, so models can't be deleted right now.").assertIsDisplayed()

        running = false
        waitForIdle()
        onNodeWithText("In use").assertDoesNotExist()
        onNodeWithTag(MODEL_ACTION_TAG + "detector").assertIsEnabled().performClick()
        assertEquals(listOf("detector"), deleted)
    }

    @Test
    fun delete_doubleTap_deletesOnce() = runTest {
        install(detector)
        val vm = viewModel()
        advanceUntilIdle()
        val group = vm.row("detector").group

        vm.delete(group)
        vm.delete(group)
        advanceUntilIdle()

        assertEquals(1, stages.released.size)
        assertEquals(listOf("Text finder deleted"), banners())
        assertFalse(vm.row("detector").installed)
    }

    @Test
    fun download_progressWeightedBySize_thenInstalled() = runTest {
        val bodies = japanese.associate { it.name to ByteArray(it.bytes.toInt()) { 7 } }
        val reader = ModelGroup("japaneseReader", "Japanese reader", japanese.map { it.copy(sha256 = sha(bodies.getValue(it.name))) })
        val store = store(bodies)
        val vm = viewModel(store = store)
        advanceUntilIdle()
        val seen = mutableListOf<Float?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.state.collect { s -> s.groups.firstOrNull { it.group.id == "japaneseReader" }?.progress.let { if (seen.lastOrNull() != it || seen.isEmpty()) seen += it } }
        }

        vm.download(reader)
        advanceUntilIdle()

        // ja.onnx is 20 of the 25 bytes: done with it is 80 %.
        assertEquals(listOf(null, 0f, 0.8f, 1f, null), seen)
        assertTrue(store.installed(reader))
        assertTrue(vm.row("japaneseReader").installed)
        assertTrue(banners().isEmpty())
    }

    @Test
    fun download_failed_showsBanner_andClearsProgress() = runTest {
        val vm = viewModel(store = store(emptyMap()))
        advanceUntilIdle()

        vm.download(vm.row("detector").group)
        advanceUntilIdle()

        assertEquals(listOf("Couldn't download Text finder"), banners())
        assertNull(vm.row("detector").progress)
        assertFalse(vm.row("detector").installed)
    }

    @Test
    fun groupFraction_weightsBySize() {
        val group = ModelGroup("g", "G", listOf(ModelFile("a", 30, "", ""), ModelFile("b", 10, "", "")))
        assertEquals(0f, groupFraction(group, emptyMap()))
        assertEquals(0.375f, groupFraction(group, mapOf("a" to 0.5f)))
        assertEquals(0.875f, groupFraction(group, mapOf("a" to 1f, "b" to 0.5f)))
    }

    @Test
    fun clear_needsConfirm_thenEmptiesCacheOnly() = runTest {
        val now = System.currentTimeMillis()
        cachePage("old", 4 shl 20, usedAt = now - 60 * 60_000)
        cachePage("onScreen", 1000, usedAt = now)
        cachePage("writing", 500, usedAt = null)
        val chapter = ChapterStore(tmp().path).apply {
            begin(ChapterTranslationInfo(chapterUrl = "c", itemUrl = "i", source = "ja", target = "en", pages = 1))
            this.cache.put(
                PageResult(pageUrl = "file:///x/000.png", width = 1, height = 1, sourceLang = "ja", targetLang = "en", bubbles = emptyList()),
                PixelImage(1, 1, IntArray(1)),
                PixelImage(1, 1, IntArray(1)),
            )
        }
        val vm = viewModel()
        advanceUntilIdle()
        val before = vm.state.value.cacheBytes
        assertTrue(before > 4 shl 20)

        vm.askClear()
        assertTrue(vm.state.value.confirmingClear)
        advanceUntilIdle()
        assertTrue(File(cacheDir, "old").exists(), "asking clears nothing")
        vm.cancelClear()
        assertFalse(vm.state.value.confirmingClear)

        vm.askClear()
        vm.confirmClear()
        advanceUntilIdle()

        assertFalse(vm.state.value.confirmingClear)
        assertFalse(File(cacheDir, "old").exists())
        assertTrue(File(cacheDir, "onScreen/clean.png").exists(), "a page used within PROTECT stays")
        assertTrue(File(cacheDir, "writing/clean.png").exists(), "a put in flight stays")
        assertEquals(cache.sizeBytes(), vm.state.value.cacheBytes)
        assertTrue(vm.state.value.cacheBytes in 1500L..before - (4 shl 20))
        assertEquals(listOf("Cleared 4 MB · translated chapters stay"), banners())
        assertEquals("en", chapter.info()?.target, "the chapter's store stays")
        assertTrue(chapter.cache.get("file:///x/000.png", "en") != null)
    }

    @Test
    fun clear_nothingCached_noConfirm() = runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.askClear()
        assertFalse(vm.state.value.confirmingClear, "nothing to clear")
    }

    @Test
    fun clear_needsConfirm_onScreen() = runComposeUiTest {
        var state by mutableStateOf(PageTranslationSettingsState(cacheBytes = 142L shl 20))
        var confirmed = 0
        setContent {
            MaterialTheme {
                Section(
                    state,
                    table = false,
                    onAskClear = { state = state.copy(confirmingClear = true) },
                    onConfirmClear = { confirmed++ },
                )
            }
        }

        onNodeWithTag(CLEAR_PAGES_TAG).assertIsEnabled().performClick()
        waitForIdle()
        onNodeWithText("Clear 142 MB?").assertIsDisplayed()
        assertEquals(0, confirmed)
        onNodeWithTag(CONFIRM_CLEAR_TAG).performClick()
        assertEquals(1, confirmed)

        state = PageTranslationSettingsState(cacheBytes = 0)
        waitForIdle()
        onNodeWithTag(CLEAR_PAGES_TAG).assertIsNotEnabled()
    }

    @Test
    fun cacheSize_shown() = runComposeUiTest {
        var state by mutableStateOf(PageTranslationSettingsState(cacheBytes = 142L shl 20))
        mainClock.autoAdvance = false
        setContent { MaterialTheme { Section(state, table = true) } }
        mainClock.advanceTimeByFrame()

        onNodeWithText("Translated pages").assertIsDisplayed()
        onNodeWithText("142 MB").assertIsDisplayed()
        onNodeWithText("Up to 300 MB. Oldest pages go first.").assertIsDisplayed()
        onNodeWithText("Pages you translated while reading. Translated chapters stay with their downloads.").assertIsDisplayed()

        // Cleared: counts down to 0 rather than jumping.
        state = state.copy(cacheBytes = 0)
        mainClock.advanceTimeBy(300)
        onNodeWithText("142 MB").assertDoesNotExist()
        onNodeWithText("0 MB").assertDoesNotExist()
        mainClock.advanceTimeBy(700)
        onNodeWithText("0 MB").assertIsDisplayed()

        // Pages kept by a clear: it counts down to what is left, not to 0.
        state = state.copy(cacheBytes = 142L shl 20)
        mainClock.advanceTimeBy(50) // growth snaps; a frame for the effect, one to draw it
        onNodeWithText("142 MB").assertIsDisplayed()
        state = state.copy(cacheBytes = 12L shl 20)
        mainClock.advanceTimeBy(300)
        onNodeWithText("142 MB").assertDoesNotExist()
        onNodeWithText("12 MB").assertDoesNotExist()
        mainClock.advanceTimeBy(700)
        onNodeWithText("12 MB").assertIsDisplayed()
    }

    @Composable
    private fun Section(
        state: PageTranslationSettingsState,
        table: Boolean,
        onDelete: (ModelGroup) -> Unit = {},
        onAskClear: () -> Unit = {},
        onConfirmClear: () -> Unit = {},
    ) = PageTranslationSettings(
        state = state,
        table = table,
        onDownload = {},
        onDelete = onDelete,
        onAskClear = onAskClear,
        onCancelClear = {},
        onConfirmClear = onConfirmClear,
    )

    @Test
    fun noQueue_neverRunning() = runTest {
        val vm = viewModel(queue = null)
        advanceUntilIdle()
        assertFalse(vm.state.value.chapterRunning)
        assertNull(vm.row("cleaner").progress)
    }

    @Test
    fun hubOptions_chapterModeAndPageTranslationLink() {
        val app = koinApplication { modules(module { pageTranslationSettings(table = false) }) }
        try {
            val options = app.koin.get<TranslationHubOptions>()
            assertTrue(options.chapterLanguageMode)
            assertEquals(listOf(MangaPageTranslationRoute), options.links.map { it.key })
        } finally {
            app.close()
        }
    }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}
