package com.programmersbox.manga.shared.reader.translate

import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation

/** Page translation's highlight, from the approved mockup (`--lemon`). Text on it uses [OnLemon]. */
internal val Lemon = Color(0xFFFFD93B)
internal val OnLemon = Color(0xFF1D1800)

internal const val TRANSLATE_BUTTON_TAG = "translateButton"
internal const val TRANSLATE_LABEL = "文A"

/**
 * Whether translation is on, or null when the 文A button is hidden: no controller, or Android
 * without a translator. [alwaysShow] (desktop) keeps it so setup can link to Translation settings.
 */
@Composable
internal fun translateButtonState(translation: ReaderTranslation?, alwaysShow: Boolean): Boolean? {
    if (translation == null || !(translation.available || alwaysShow)) return null
    return translation.enabled.collectAsState().value
}

/** 文A; filled lemon while translation is on. [keyHint] goes in the description (desktop `T`). */
@Composable
internal fun TranslateIconButton(
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    keyHint: String? = null,
) {
    val description = buildString {
        append(if (on) "Turn off page translation" else "Translate page")
        if (keyHint != null) append(" ($keyHint)")
    }
    val buttonModifier = modifier
        .testTag(TRANSLATE_BUTTON_TAG)
        .semantics { contentDescription = description }
    if (on) {
        FilledIconButton(
            onClick = onClick,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Lemon, contentColor = OnLemon),
            modifier = buttonModifier,
        ) { Text(TRANSLATE_LABEL, fontWeight = FontWeight.Bold) }
    } else {
        IconButton(onClick = onClick, modifier = buttonModifier) { Text(TRANSLATE_LABEL) }
    }
}
