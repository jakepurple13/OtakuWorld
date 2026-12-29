package com.programmersbox.animeworldtv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.link.replaceText
import com.programmersbox.animeworldtv.link.LocalLinkTyping
import com.programmersbox.animeworldtv.link.typedFromPhone

/** More lines than this scroll, so that the button stays on screen. */
private const val MAX_LINES = 8

private class TextDraft(initial: String) {
    val text = TextFieldState(initial)
    var error by mutableStateOf<String?>(null)

    /** The text that [TvTextPanel]'s onDone is busy with. */
    var submitted by mutableStateOf<String?>(null)
}

/**
 * One text field with a button. See [TvPanelFrame] for how it opens and closes.
 *
 * @param initial the text it opens with. Every time it opens it starts with this again.
 * @param onDone gets the text without spaces around it. Returns what is wrong with it, or null to close. Closing the
 * panel or changing the text cancels it.
 * @param placeholder shows while there is no text
 * @param busyButton what the button says while [onDone] runs
 * @param extra more below the button. It can put another text in the field.
 * @param closeKeyboard closes the on-screen keyboard. False if it wasn't open.
 */
@Composable
fun TvTextPanel(
    visible: Boolean,
    title: String,
    subtitle: String?,
    initial: String,
    button: String,
    singleLine: Boolean,
    keyboard: KeyboardType,
    onDone: suspend (String) -> String?,
    onDismiss: () -> Unit,
    placeholder: String = "",
    icon: ImageVector? = null,
    busyButton: String = button,
    closeKeyboard: () -> Boolean = rememberCloseKeyboard(),
    extra: (@Composable ColumnScope.(fill: (String) -> Unit) -> Unit)? = null,
) {
    val draft = remember(visible) { TextDraft(initial) }

    val tracker = LocalTvFocusTracker.current
    if (visible) {
        DisposableEffect(tracker) {
            tracker.textPanels++
            onDispose { tracker.textPanels-- }
        }
    }

    // Out here, because the frame keeps its old content while it slides away, and closing has to stop this
    LaunchedEffect(draft, draft.submitted) {
        val text = draft.submitted ?: return@LaunchedEffect
        val error = onDone(text)
        draft.error = error
        draft.submitted = null
        if (error == null) onDismiss()
    }

    fun submit() {
        if (draft.submitted != null) return
        // It would cover the error
        closeKeyboard()
        draft.error = null
        val text = draft.text.text.toString()
        // A space can be a part of a password
        draft.submitted = if (keyboard == KeyboardType.Password) text else text.trim()
    }

    TvPanelFrame(visible, title, subtitle, onDismiss) {
        TextInput(
            state = draft.text,
            onChange = {
                draft.error = null
                draft.submitted = null
            },
            placeholder = placeholder,
            singleLine = singleLine,
            keyboardType = keyboard,
            label = title,
            onDone = ::submit,
        )
        draft.error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        TvButton(
            text = if (draft.submitted == null) button else busyButton,
            icon = icon,
            primary = true,
            onClick = ::submit,
        )
        extra?.invoke(this) {
            draft.error = null
            draft.submitted = null
            draft.text.setTextAndPlaceCursorAtEnd(it)
        }
        // Last, so that it moves nothing when it comes and goes
        PhoneHint()
    }

    // After the frame, so that it comes before the frame's own. Most keyboards take Back themselves, but not all.
    BackHandler(enabled = visible) { if (!closeKeyboard()) onDismiss() }
}

@Composable
private fun rememberCloseKeyboard(): () -> Boolean {
    val view = LocalView.current
    val keyboard = LocalSoftwareKeyboardController.current
    return remember(view, keyboard) {
        {
            val open = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
            if (open) keyboard?.hide()
            open
        }
    }
}

@Composable
private fun PhoneHint() {
    val typing = LocalLinkTyping.current ?: return
    val phones by typing.phoneIds.collectAsState()
    val field by typing.field.collectAsState()
    if (phones.isEmpty() || field == null) return
    Text(
        "Or type on a linked device",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp),
    )
}

private val HiddenText = OutputTransformation { replace(0, length, "•".repeat(length)) }

/** A text field in the look of the other controls. */
@Composable
private fun TextInput(
    state: TextFieldState,
    onChange: () -> Unit,
    placeholder: String,
    singleLine: Boolean,
    keyboardType: KeyboardType,
    label: String,
    onDone: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val contentColor = if (focused) colors.inverseOnSurface else colors.onSurface
    BasicTextField(
        state = state,
        // Runs before the key that follows, so a quick Done isn't taken back
        inputTransformation = { if (!originalText.contentEquals(asCharSequence())) onChange() },
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(maxHeightInLines = MAX_LINES),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = contentColor),
        cursorBrush = SolidColor(contentColor),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = if (keyboardType == KeyboardType.Uri) false else null,
            keyboardType = keyboardType,
            // With more lines this key starts a new one
            imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
        ),
        onKeyboardAction = { onDone() },
        outputTransformation = if (keyboardType == KeyboardType.Password) HiddenText else null,
        interactionSource = interactions,
        decorator = { field ->
            Box {
                if (state.text.isEmpty()) {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = .6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                field()
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .typedFromPhone(
                label = label,
                text = state.text.toString(),
                isPassword = keyboardType == KeyboardType.Password,
                isSingleLine = singleLine,
                isLink = keyboardType == KeyboardType.Uri,
                onText = {
                    if (!state.text.contentEquals(it)) {
                        onChange()
                        state.replaceText(it)
                    }
                },
                onDone = onDone,
            )
            // A text field keeps the arrows for its cursor
            .onPreviewKeyEvent {
                val action: () -> Unit = when (it.key) {
                    Key.DirectionDown -> { { focusManager.moveFocus(FocusDirection.Down) } }
                    // Back closed the keyboard, and focus never left the field
                    Key.DirectionCenter -> { { keyboard?.show() } }
                    else -> return@onPreviewKeyEvent false
                }
                if (it.type == KeyEventType.KeyDown) action()
                true
            }
            .background(if (focused) colors.inverseSurface else Color.White.copy(alpha = .07f), RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    )
}
