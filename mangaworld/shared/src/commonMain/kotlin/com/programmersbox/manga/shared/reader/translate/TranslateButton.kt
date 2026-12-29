package com.programmersbox.manga.shared.reader.translate

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.programmersbox.kmpuiviews.presentation.components.translate.TranslateIconButton as SharedTranslateIconButton
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation

/** Page translation's highlight, from the approved mockup (`--lemon`). Text on it uses [OnLemon]. */
internal val Lemon = Color(0xFFFFD93B)
internal val OnLemon = Color(0xFF1D1800)

/**
 * Whether translation is on, or null when the 文A button is hidden: no controller, or Android
 * without a translator. [alwaysShow] (desktop) keeps it so setup can link to Translation settings.
 */
@Composable
internal fun translateButtonState(translation: ReaderTranslation?, alwaysShow: Boolean): Boolean? {
    if (translation == null || !(translation.available || alwaysShow)) return null
    return translation.enabled.collectAsState().value
}

/** The button's label: the title's target code (e.g. "ES") when it isn't the global target, else null for 文A. */
@Composable
internal fun translateTargetLabel(translation: ReaderTranslation?): String? {
    val languages = translation?.languages?.collectAsState()?.value ?: return null
    val target = languages.target ?: return null
    return if (target == languages.globalTarget) null else target.uppercase()
}

/** The shared 文A button with page translation's wording. [keyHint] goes in the description (desktop `T`). */
@Composable
internal fun TranslateIconButton(
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    keyHint: String? = null,
    label: String? = null,
    onHold: (() -> Unit)? = null,
) {
    val description = buildString {
        append(if (on) "Turn off page translation" else "Translate page")
        if (label != null) append(" to $label")
        if (keyHint != null) append(" ($keyHint)")
    }
    SharedTranslateIconButton(on, onClick, description, modifier, label, onHold)
}
