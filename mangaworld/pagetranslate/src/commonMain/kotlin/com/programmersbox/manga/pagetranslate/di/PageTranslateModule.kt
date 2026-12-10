package com.programmersbox.manga.pagetranslate.di

import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.cache.TitlePrefs
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.reader.PageImageLoader
import com.programmersbox.manga.pagetranslate.reader.PageTranslationController
import com.programmersbox.manga.pagetranslate.reader.PageTranslationControllerFactory
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import io.ktor.client.HttpClient
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.core.scope.Scope
import org.koin.dsl.module

private val PageTranslateHttp = named("pageTranslateHttp")

/**
 * Page translation for one app. Files live under `<rootDir>/pagetranslate`: `models/`, `pages/`
 * and `titles.json`. [available] is read each time a reader creates its controller; false means
 * no translator ([com.programmersbox.manga.pagetranslate.reader.SetupNeed.NoEngine]).
 *
 * Platforms without page-translation stages (iOS) bind no [PageTranslationControllerFactory],
 * so the reader shows no translate button.
 */
fun pageTranslateModule(
    rootDir: Scope.() -> String,
    available: Scope.() -> Boolean,
): Module = module {
    val dir: Scope.() -> String = { "${rootDir().trimEnd('/', '\\')}/pagetranslate" }
    single(PageTranslateHttp) { pageTranslateHttpClient() }
    single { ModelStore(get(PageTranslateHttp), "${dir()}/models") }
    single { PageCache("${dir()}/pages") }
    single { TitlePrefs("${dir()}/titles.json") }
    single { PageImageLoader(get(PageTranslateHttp)) }
    platformPageTranslate(available)
}

/** The reader's controller factory over the bound [StageFactory]; called by platforms that have one. */
internal fun Module.controllerFactory(available: Scope.() -> Boolean) {
    single<PageTranslationControllerFactory> {
        val koinScope = this
        val pipeline = PagePipeline(get<StageFactory>(), get(), get())
        val loader = get<PageImageLoader>()
        PageTranslationControllerFactory { scope, headers ->
            PageTranslationController(
                pipeline = pipeline,
                models = get(),
                prefs = get(),
                settings = get(),
                scope = scope,
                available = koinScope.available(),
                loadImage = { url -> loader.load(url, headers()) },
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
internal expect fun Module.platformPageTranslate(available: Scope.() -> Boolean)
