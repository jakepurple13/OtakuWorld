package com.programmersbox.kmpuiviews.translation

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.sharedcomponents.notifier.InAppNotifier

/** iOS has no translator yet. A request for one says so and leaves the text as it was. */
class IosTranslationHandler(private val notifier: InAppNotifier) : TranslationHandler {
    override fun translateDescription(
        textToTranslate: String,
        progress: (Boolean) -> Unit,
        translatedText: (String) -> Unit,
    ) {
        notifyUnavailable()
        progress(false)
    }

    override suspend fun translate(textToTranslate: String): String {
        notifyUnavailable()
        return textToTranslate
    }

    override suspend fun translate(text: String, source: String, target: String): String =
        throw UnsupportedOperationException(UNAVAILABLE)

    override suspend fun detectLanguage(text: String): String? = null

    override fun clear() = Unit

    private fun notifyUnavailable() = notifier.error(title = "Couldn't translate", subtitle = UNAVAILABLE)

    private companion object {
        const val UNAVAILABLE = "Translation isn't available on iOS yet"
    }
}
