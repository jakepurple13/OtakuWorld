package com.programmersbox.novel.shared.translate

import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.NoLanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslationHubOptions
import com.programmersbox.novel.shared.novelTranslateNext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.module.Module
import org.koin.core.scope.Scope
import org.koin.dsl.module
import kotlin.time.Duration.Companion.seconds

private val CLOSING_LIMIT = 5.seconds

/** Bound with chapter translation; [isAvailable] says whether this build can translate. */
class NovelTranslationAvailability(private val available: () -> Boolean) {
    val isAvailable: Boolean get() = available()
}

/** Registered where chapter text can leave the device: [isServer] while the translator is a server. */
class NovelTextDestination(val isServer: Flow<Boolean>)

/**
 * Chapter translation for the novel reader. Everything saved goes under `<dir>/noveltranslate`, so [dir] must be
 * outside backups. [available] decides whether a reader can translate, and whether Settings and Details show anything
 * about it. [engineReady] is checked each time translation turns on; false means no translator is set up. [onWifi] is
 * null when it can't be told.
 *
 * Not for platforms without a translator (iOS): their readers find no [NovelTranslationFactory]. The language packs
 * and the translator are the app's own.
 */
fun novelTranslationModule(
    dir: Scope.() -> String,
    available: Scope.() -> Boolean,
    engineReady: suspend Scope.() -> Boolean = { true },
    onWifi: suspend Scope.() -> Boolean? = { null },
): Module = module {
    val root: Scope.() -> String = { "${dir().trimEnd('/', '\\')}/noveltranslate" }
    // Both keep state in memory for their files
    single<NovelTranslationStore> { DiskNovelTranslationStore(root()) }
    single<NovelTitlePrefs> { DiskNovelTitlePrefs("${root()}/titles.json") }
    single {
        val koinScope = this
        NovelTranslationAvailability { koinScope.available() }
    }
    single {
        TranslationHubOptions(
            section = if (get<NovelTranslationAvailability>().isAvailable) {
                { NovelTranslationSettings() }
            } else null,
        )
    }
    single<NovelTranslationFactory> {
        val koinScope = this
        val readers = mutableListOf<Job>()
        NovelTranslationFactory { scope ->
            if (!koinScope.available()) return@NovelTranslationFactory null
            readers.removeAll { it.isCompleted }
            val earlier = readers.toList()
            NovelTranslationController(
                translator = koinScope.get(),
                packs = koinScope.getOrNull<LanguagePacks>() ?: NoLanguagePacks,
                diskStore = koinScope.get(),
                diskPrefs = koinScope.get(),
                defaultTarget = koinScope.get<NewSettingsHandling>().translationTargetLanguage.asFlow(),
                translateNext = novelTranslateNext.asFlow(),
                engineReady = { koinScope.engineReady() },
                onWifi = { koinScope.onWifi() },
                readerScope = scope,
                beforeOpen = {
                    // A reader that just closed may still be saving the same chapter
                    withTimeoutOrNull(CLOSING_LIMIT) { earlier.filter { it.isCancelled }.joinAll() }
                },
            ).also { readers += it.job }
        }
    }
}
