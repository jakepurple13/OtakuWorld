package com.programmersbox.kmpuiviews.translation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import org.koin.compose.getKoin

/**
 * App-provided sections at the end of the Translation models page, on both platforms (the phone
 * sheet and the desktop page). Bind each one in Koin; the pages read them with
 * [rememberTranslationSettingsSections].
 */
fun interface TranslationSettingsSection {
    @Composable
    fun Content(modifier: Modifier)
}

/** Every bound [TranslationSettingsSection]. */
@Composable
fun rememberTranslationSettingsSections(): List<TranslationSettingsSection> {
    // koinInject<List<…>> does not collect multi-bindings.
    val koin = getKoin()
    return remember(koin) { koin.getAll<TranslationSettingsSection>() }
}
