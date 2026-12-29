package com.programmersbox.uiviews.translation

import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.packLanguageName
import com.programmersbox.sharedutils.TranslatorUtils

/**
 * ML Kit's language packs for page translation. English is built in. Languages ML Kit doesn't
 * know are never reported missing: translating them fails with its own message.
 */
class MlKitLanguagePacks(private val models: TranslationModelHandler) : LanguagePacks {
    override suspend fun missing(source: String, target: String): List<TranslatorPack> {
        if (!TranslatorUtils.isAvailable) return emptyList()
        val wanted = listOf(source, target).distinct()
            .filter { it != "en" && TranslationLanguages.byCode(it) != null }
        if (wanted.isEmpty()) return emptyList()
        val downloaded = TranslatorUtils.downloadedCodes()
        return wanted.filter { it !in downloaded }.map { TranslatorPack(it, "${packLanguageName(it)} pack") }
    }

    /** One look at the downloaded packs for the whole list. */
    override suspend fun missingOf(codes: List<String>): Set<String> {
        if (!TranslatorUtils.isAvailable) return emptySet()
        val downloaded = TranslatorUtils.downloadedCodes()
        return codes.filterTo(mutableSetOf()) { it != "en" && TranslationLanguages.byCode(it) != null && it !in downloaded }
    }

    /** The same Wi-Fi-only download the Translation models screen uses; then that screen's list is refreshed. */
    override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) {
        TranslatorUtils.download(pack.id)
        models.refresh()
    }
}
