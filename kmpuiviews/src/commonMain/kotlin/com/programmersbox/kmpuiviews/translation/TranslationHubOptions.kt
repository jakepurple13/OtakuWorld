package com.programmersbox.kmpuiviews.translation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey

/** One extra row on the Translation hub, contributed by an app. */
data class TranslationHubLink(
    val title: String,
    val subtitle: String,
    val key: NavKey,
)

/**
 * What an app adds to the Translation hub. Register one in Koin to change the hub;
 * without it the hub shows only the default target and the Translation models link.
 */
data class TranslationHubOptions(
    val chapterLanguageMode: Boolean = false,
    val links: List<TranslationHubLink> = emptyList(),
    /** The app's own settings, shown between the default target and "More". */
    val section: (@Composable () -> Unit)? = null,
)
