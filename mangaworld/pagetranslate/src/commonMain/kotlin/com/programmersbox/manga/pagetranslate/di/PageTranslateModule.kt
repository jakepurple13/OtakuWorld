package com.programmersbox.manga.pagetranslate.di

import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.NoLanguagePacks
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.cache.PageTranslatePrefs
import com.programmersbox.manga.pagetranslate.cache.TitlePrefs
import com.programmersbox.manga.pagetranslate.chapter.ChapterTranslator
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.readers.ReaderCheck
import com.programmersbox.manga.pagetranslate.readers.ReaderLookup
import com.programmersbox.manga.pagetranslate.readers.UserReaderInstaller
import com.programmersbox.manga.pagetranslate.readers.UserReaderStore
import com.programmersbox.manga.pagetranslate.reader.PageImageLoader
import com.programmersbox.manga.pagetranslate.reader.PageTranslationController
import com.programmersbox.manga.pagetranslate.reader.PageTranslationControllerFactory
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.core.scope.Scope
import org.koin.dsl.module

private val PageTranslateHttp = named("pageTranslateHttp")

private fun pageCacheDir(cacheDir: String) = "${cacheDir.trimEnd('/', '\\')}/pagetranslate/pages"

/** Trims the page cache at app start; blocking, so call it off the main thread. [cacheDir] is the `cacheDir` given to [pageTranslateModule]. */
fun trimPageCacheAtStart(cacheDir: String) = PageCache(pageCacheDir(cacheDir)).trimIfNeeded()

/**
 * Page translation for one app. `models/` and `titles.json` live under `<rootDir>/pagetranslate`;
 * translated pages under `<cacheDir>/pagetranslate/pages`, where the OS or user may clear them.
 * [available] is read each time a reader creates its controller and decides whether the reader
 * shows the translate button. [engineReady] is checked on every toggle; false means no translator
 * ([com.programmersbox.manga.pagetranslate.reader.SetupNeed.NoEngine]).
 *
 * Platforms without page-translation stages (iOS) bind no [PageTranslationControllerFactory],
 * so the reader shows no translate button.
 */
fun pageTranslateModule(
    rootDir: Scope.() -> String,
    cacheDir: Scope.() -> String,
    available: Scope.() -> Boolean,
    engineReady: suspend Scope.() -> Boolean = { available() },
): Module = module {
    val dir: Scope.() -> String = { "${rootDir().trimEnd('/', '\\')}/pagetranslate" }
    single(PageTranslateHttp) { pageTranslateHttpClient() }
    single { ModelStore(get(PageTranslateHttp), "${dir()}/models") }
    single { UserReaderStore("${dir()}/models") }
    single { ReaderLookup(get()) }
    // ReaderCheck is bound by platforms with ONNX stages; iOS shows no reader screens.
    single {
        val koinScope = this
        UserReaderInstaller(
            store = get(),
            client = get(PageTranslateHttp),
            check = get<ReaderCheck>(),
            modelsDir = "${dir()}/models",
            release = { files, then -> koinScope.getOrNull<StageFactory>()?.release(files, then) ?: then() },
        )
    }
    single { PageCache(pageCacheDir(cacheDir())) }
    single { PageStores(get()) }
    single { TitlePrefs("${dir()}/titles.json") }
    single { PageTranslatePrefs("${dir()}/prefs.json") }
    single { PageImageLoader(get(PageTranslateHttp)) }
    single {
        val koinScope = this
        PageTranslateAvailability(available = { koinScope.available() }, engineReady = { koinScope.engineReady() })
    }
    platformPageTranslate(available, engineReady)
}

/**
 * The same flags the reader reads, for the rest of the app: [isAvailable] is whether this build
 * translates pages at all (false on noFirebase Android); [engineReady] is whether a translator is
 * set up (desktop: an engine on the Translation page).
 */
class PageTranslateAvailability(
    private val available: () -> Boolean,
    private val engineReady: suspend () -> Boolean,
) {
    val isAvailable: Boolean get() = available()

    suspend fun engineReady(): Boolean = engineReady.invoke()
}

/**
 * The reader's controller factory and the [ChapterTranslator], over one [PagePipeline] on the
 * bound [StageFactory]; called by platforms that have one.
 */
internal fun Module.controllerFactory(available: Scope.() -> Boolean, engineReady: suspend Scope.() -> Boolean) {
    // LanguagePacks is bound once for every app by the shared modules (Android: ML Kit; desktop:
    // Bergamot's library and models). Don't bind it here or in an app.
    single { PagePipeline(get<StageFactory>(), get(), get(), get(), getOrNull<LanguagePacks>() ?: NoLanguagePacks) }
    single {
        val loader = get<PageImageLoader>()
        // Chapter pages are downloaded files: no request headers.
        ChapterTranslator(get(), get(), get(), get(), get(), get(), loadImage = { url -> loader.load(url, emptyMap()) })
    }
    single<PageTranslationControllerFactory> {
        val koinScope = this
        val packs = getOrNull<LanguagePacks>() ?: NoLanguagePacks
        val pipeline = get<PagePipeline>()
        val loader = get<PageImageLoader>()
        val stores = get<PageStores>()
        val cache = get<PageCache>()
        // Outlives every reader: the trim a closing reader asks for finishes after it is gone.
        val trimScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        PageTranslationControllerFactory { scope, headers ->
            PageTranslationController(
                pipeline = pipeline,
                models = get(),
                lookup = get(),
                prefs = get(),
                settings = get(),
                scope = scope,
                available = koinScope.available(),
                engineReady = { koinScope.engineReady() },
                loadImage = { url -> loader.load(url, headers()) },
                packs = packs,
                isTranslatedChapterPage = stores::isTranslatedChapterPage,
                trimCache = { cache.trimIfNeeded() },
                trimScope = trimScope,
            )
        }
    }
}

/** The HTTP client for model downloads and page fetches. */
internal expect fun pageTranslateHttpClient(): HttpClient

/**
 * Binds the platform's [StageFactory] and [controllerFactory]. The ONNX platforms keep one
 * model-session cache for the app's lifetime (never closed), so a reader closing its controller
 * can't race another reader's inference. iOS binds neither.
 */
internal expect fun Module.platformPageTranslate(available: Scope.() -> Boolean, engineReady: suspend Scope.() -> Boolean)
