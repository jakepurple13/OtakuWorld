package com.programmersbox.anime.shared.link

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.cast.NetworkText
import com.programmersbox.anime.shared.cast.TvPanel
import com.programmersbox.anime.shared.cast.TvPanelPopup
import kotlinx.coroutines.flow.drop

/** As high as the toolbar that this is in, so that the panel opens below it. */
private val TOOLBAR_HEIGHT = 44.dp

/**
 * The TV's text field, for as long as it is open there. It belongs into the toolbar of every window, and opens only in the one
 * where **Type** was pressed.
 *
 * @param isHere whether that was in this window. Asked at that moment
 */
@Composable
fun TypeOnTvPanel(typeOnTv: TypeOnTv, isHere: () -> Boolean) {
    val currentIsHere by rememberUpdatedState(isHere)
    // Still shown while the panel fades out
    var field by remember { mutableStateOf<TvTextField?>(null) }
    var isOpen by remember { mutableStateOf(false) }
    LaunchedEffect(typeOnTv) {
        // Not what was open before this window was there
        typeOnTv.sheet.drop(1).collect { new ->
            isOpen = new != null && currentIsHere()
            if (isOpen) field = new
        }
    }
    DisposableEffect(typeOnTv) {
        onDispose { if (isOpen) typeOnTv.close() }
    }
    Box(Modifier.height(TOOLBAR_HEIGHT)) {
        TvPanelPopup(isOpen, onDismissRequest = typeOnTv::close) {
            field?.let { key(it) { Panel(it, isOpen, typeOnTv::close) } }
        }
    }
}

@Composable
private fun Panel(field: TvTextField, isOpen: Boolean, onClose: () -> Unit) {
    val input = remember { FocusRequester() }
    LaunchedEffect(input) { input.requestFocus() }
    val enter = remember { HeldEnter() }
    TvPanel(remember { FocusRequester() }, onClose, Modifier.onPreviewKeyEvent { field.isSingleLine && enter.isRepeated(it) }) {
        NetworkText("Type on ${field.tvName}", MaterialTheme.typography.titleMedium)
        // The field tells the screen reader what it shows, and also what is behind the dots
        val hidden = if (field.isPassword) Modifier.semantics { inputText = AnnotatedString("") } else Modifier
        TvInput(field, Modifier.fillMaxWidth().focusRequester(input).then(hidden), readOnly = !isOpen) {
            NetworkText(field.label, LocalTextStyle.current)
        }
        Button(onClick = { if (isOpen) field.done() }, modifier = Modifier.align(Alignment.End)) { Text("Done") }
    }
}

/** Holding the key down would press the TV's button again and again. */
private class HeldEnter {
    private var isHeld = false

    fun isRepeated(event: KeyEvent): Boolean {
        if (event.key != Key.Enter && event.key != Key.NumPadEnter) return false
        val wasHeld = isHeld
        isHeld = event.type != KeyEventType.KeyUp
        return isHeld && wasHeld
    }
}
