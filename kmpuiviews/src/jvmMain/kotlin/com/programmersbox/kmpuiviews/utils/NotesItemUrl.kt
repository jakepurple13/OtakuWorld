package com.programmersbox.kmpuiviews.utils

import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.presentation.Screen
import net.thauvin.erik.urlencoder.UrlEncoderUtil

/** Details notes are stored under the item's own URL; the key carries it URL-encoded. */
fun notesItemUrl(key: NavKey): String? = (key as? Screen.DetailsScreen.Details)?.url?.let {
    runCatching { UrlEncoderUtil.decode(it) }.getOrDefault(it)
}
