package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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

/** The button's label: the title's target code (e.g. "ES") when it isn't the global target, else null for 文A. */
@Composable
internal fun translateTargetLabel(translation: ReaderTranslation?): String? {
    val languages = translation?.languages?.collectAsState()?.value ?: return null
    val target = languages.target ?: return null
    return if (target == languages.globalTarget) null else target.uppercase()
}

/**
 * 文A; filled lemon while translation is on. [keyHint] goes in the description (desktop `T`).
 * [label] replaces 文A (the title's own target, e.g. "ES"). Holding it calls [onHold] instead of [onClick].
 */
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
    val buttonModifier = modifier
        .testTag(TRANSLATE_BUTTON_TAG)
        .onHold(onHold)
        .semantics { contentDescription = description }
    val text = label ?: TRANSLATE_LABEL
    if (on) {
        FilledIconButton(
            onClick = onClick,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Lemon, contentColor = OnLemon),
            modifier = buttonModifier,
        ) { Text(text, fontWeight = FontWeight.Bold) }
    } else {
        IconButton(onClick = onClick, modifier = buttonModifier) { Text(text) }
    }
}

/** The 文A button with its options popover, which [popover] places (it anchors to this box). */
@Composable
internal fun TranslateAnchor(popover: @Composable () -> Unit, content: @Composable () -> Unit) = Box {
    content()
    popover()
}

/**
 * Press and hold: [onHold] runs after the long-press timeout and the rest of the press is
 * swallowed, so the button's own click doesn't fire too. A short press is left alone.
 */
@Composable
internal fun Modifier.onHold(onHold: (() -> Unit)?): Modifier {
    if (onHold == null) return this
    val hold by rememberUpdatedState(onHold)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                waitForUpOrCancellation(PointerEventPass.Initial)
                true
            }
            if (released == null) {
                hold()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    }
}
