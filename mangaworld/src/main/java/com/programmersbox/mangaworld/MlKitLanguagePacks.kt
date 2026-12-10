package com.programmersbox.mangaworld

import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.manga.pagetranslate.LanguagePacks
import com.programmersbox.sharedutils.TranslatorUtils

/**
 * ML Kit's language packs for page translation. English is built in. Languages ML Kit doesn't
 * know are never reported missing: translating them fails with its own message.
 */
class MlKitLanguagePacks(private val models: TranslationModelHandler) : LanguagePacks {
    override suspend fun missing(source: String, target: String): List<String> {
        if (!TranslatorUtils.isAvailable) return emptyList()
        val wanted = listOf(source, target).distinct()
            .filter { it != "en" && TranslationLanguages.byCode(it) != null }
        if (wanted.isEmpty()) return emptyList()
        val downloaded = TranslatorUtils.downloadedCodes()
        return wanted.filter { it !in downloaded }
    }

    /** One look at the downloaded packs for the whole list. */
    override suspend fun missingOf(codes: List<String>): Set<String> {
        if (!TranslatorUtils.isAvailable) return emptySet()
        val downloaded = TranslatorUtils.downloadedCodes()
        return codes.filterTo(mutableSetOf()) { it != "en" && TranslationLanguages.byCode(it) != null && it !in downloaded }
    }

    /** The same Wi-Fi-only download the Translation models screen uses; then that screen's list is refreshed. */
    override suspend fun download(code: String) {
        TranslatorUtils.download(code)
        models.refresh()
    }
}
