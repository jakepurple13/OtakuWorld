package com.programmersbox.manga.pagetranslate.di

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.datastore.core.DataStore
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.chapter.ChapterTranslator
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.onnx.OnnxReaderCheck
import com.programmersbox.manga.pagetranslate.onnx.OnnxSessions
import com.programmersbox.manga.pagetranslate.onnx.OnnxStageFactory
import com.programmersbox.manga.pagetranslate.reader.PageTranslationControllerFactory
import com.programmersbox.manga.pagetranslate.readers.ReaderCheck
import com.programmersbox.manga.pagetranslate.readers.UserReaderInstaller
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PageTranslateModuleTest {

    init {
        // The desktop app registers this when its window starts; a bare JVM test has to.
        @OptIn(InternalComposeUiApi::class)
        registerSkikoComposeImplementation()
    }

    private class MemoryStore : DataStore<Settings> {
        private val state = MutableStateFlow(Settings(translationTargetLanguage = "en"))
        override val data: Flow<Settings> = state
        override suspend fun updateData(transform: suspend (t: Settings) -> Settings): Settings =
            transform(state.value).also { state.value = it }
    }

    private object NoTranslator : TranslationHandler {
        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
        override suspend fun translate(textToTranslate: String) = textToTranslate
        override suspend fun translate(text: String, source: String, target: String) = text
        override suspend fun detectLanguage(text: String): String? = null
        override fun clear() = Unit
    }

    @Test
    fun module_bindsFactory_withPathsUnderRoot_andReadsAvailablePerController() {
        val root = createTempDirectory("ptm").toFile().apply { deleteOnExit() }
        val cacheRoot = createTempDirectory("ptmc").toFile().apply { deleteOnExit() }
        var available = false
        val koin = koinApplication {
            modules(
                module {
                    single { NewSettingsHandling(MemoryStore()) }
                    single<TranslationHandler> { NoTranslator }
                },
                pageTranslateModule(
                    rootDir = { root.absolutePath + "/" },
                    cacheDir = { cacheRoot.absolutePath },
                    available = { available },
                ),
            )
        }.koin
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val factory = koin.get<PageTranslationControllerFactory>()
            assertFalse(factory.create(scope) { emptyMap() }.available)
            // The app reads the same flag, each time.
            assertFalse(koin.get<PageTranslateAvailability>().isAvailable)
            available = true
            assertTrue(factory.create(scope) { emptyMap() }.available)
            assertTrue(koin.get<PageTranslateAvailability>().isAvailable)

            val detector = ModelManifest.detector.single()
            assertEquals("${root.absolutePath}/pagetranslate/models/${detector.name}", koin.get<ModelStore>().path(detector))
            // Translated pages go in the clearable cache dir; models and prefs stay under root.
            val page = PixelImage(1, 1, IntArray(1))
            val done = koin.get<PageCache>().put(PageResult("u", 1, 1, "ja", "en", emptyList()), page, page)
            assertTrue(done.renderedPath.startsWith("${cacheRoot.absolutePath}/pagetranslate/pages/"), done.renderedPath)
            assertIs<OnnxStageFactory>(koin.get<StageFactory>())
            // One session cache for the app's lifetime.
            assertSame(koin.get<OnnxSessions>(), koin.get<OnnxSessions>())
            // Chapters and the reader share one pipeline.
            assertSame(koin.get<PagePipeline>(), koin.get<PagePipeline>())
            koin.get<ChapterTranslator>()
            assertIs<OnnxReaderCheck>(koin.get<ReaderCheck>())
            koin.get<UserReaderInstaller>()
        } finally {
            scope.cancel()
        }
    }
}
