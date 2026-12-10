package com.programmersbox.kmpuiviews.translation

import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

class DesktopTranslationHandler(
    private val engines: Map<EngineKind, TranslationEngine>,
    private val detector: LanguageDetector,
    private val settings: DesktopTranslationSettings,
    private val appSettings: NewSettingsHandling,
    private val notifier: InAppNotifier,
) : TranslationHandler {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun translateDescription(
        textToTranslate: String,
        progress: (Boolean) -> Unit,
        translatedText: (String) -> Unit,
    ) {
        scope.launch {
            progress(true)
            try {
                translatedText(translate(textToTranslate))
            } finally {
                progress(false)
            }
        }
    }

    override suspend fun translate(textToTranslate: String): String {
        return try {
            // Detection and settings reads can throw too (profile load, disk); keep them inside the catch.
            val target = appSettings.translationTargetLanguage.get()
            val source = withContext(Dispatchers.Default) { detector.detect(textToTranslate) }
            if (source == null || source == target) return textToTranslate
            selectedEngine().translate(textToTranslate, source, target)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e)
            textToTranslate
        }
    }

    override suspend fun translate(text: String, source: String, target: String): String =
        selectedEngine().translate(text, source, target)

    override suspend fun detectLanguage(text: String): String? =
        withContext(Dispatchers.Default) { detector.detect(text) }

    private suspend fun selectedEngine(): TranslationEngine {
        val kind = runCatching { EngineKind.valueOf(settings.engine.get()) }
            .getOrDefault(EngineKind.Ollama)
        return engines[kind]
            ?: throw TranslationUnavailable("Pick a translation engine in Settings → Translation")
    }

    private fun fail(e: Exception) {
        notifier.error(title = "Couldn't translate", subtitle = e.message ?: "Something went wrong")
    }

    override fun clear() {
        scope.coroutineContext.cancelChildren()
    }
}
