package com.programmersbox.manga.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.translation.packLanguageName
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.lettering
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation
import kotlinx.coroutines.delay

internal const val BUBBLE_SHEET_TAG = "bubbleSheet"
internal const val BUBBLE_EDIT_FIELD_TAG = "bubbleEditField"

/** "Copied" shows on the Copy button this long. */
private const val COPIED_MILLIS = 2_000L
private const val COPIED_SWAP_MILLIS = 150

/** The bubble the sheet is about: bubble [index] of the page at [url]. */
internal data class BubbleRef(val url: String, val index: Int)

/** The clipboard, as the sheet's Copy uses it. */
@Composable
internal fun rememberCopyText(): (String) -> Unit {
    @Suppress("DEPRECATION") // LocalClipboard's ClipEntry has no common constructor yet.
    val clipboard = LocalClipboardManager.current
    return remember(clipboard) { { text -> clipboard.setText(AnnotatedString(text)) } }
}

/** The tapped bubble's sheet: original, translation, Edit / Retranslate / Copy. Closes when translation turns off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BubbleSheet(
    translation: ReaderTranslation,
    bubble: BubbleRef,
    onDismiss: () -> Unit,
    copyText: (String) -> Unit = rememberCopyText(),
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        BubbleSheetContent(
            translation = translation,
            bubble = bubble,
            onClose = onDismiss,
            copyText = copyText,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

/**
 * Bubble N, its original (selectable) and its lettering. Edit swaps the lettering for a field:
 * Save re-letters the bubble (an empty field restores the machine translation). Save and
 * Retranslate close the sheet so the bubble's change shows on the page.
 */
@Composable
internal fun BubbleSheetContent(
    translation: ReaderTranslation,
    bubble: BubbleRef,
    onClose: () -> Unit,
    copyText: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled by translation.enabled.collectAsState()
    val stage by remember(translation, bubble.url) { translation.pageState(bubble.url) }.collectAsState()
    // The last finished page: it stays while the page is briefly worked on again.
    val last = remember(bubble.url) { arrayOfNulls<PageStage.Done>(1) }
    (stage as? PageStage.Done)?.let { last[0] = it }
    val result = last[0]?.result
    val item = result?.bubbles?.getOrNull(bubble.index)
    LaunchedEffect(enabled, item == null) { if (!enabled || item == null) onClose() }
    if (result == null || item == null) return

    var editing by remember(bubble) { mutableStateOf(false) }
    var draft by remember(bubble) { mutableStateOf("") }
    var copied by remember(bubble) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_MILLIS)
            copied = false
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .testTag(BUBBLE_SHEET_TAG)
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
    ) {
        Text("Bubble ${bubble.index + 1}", style = MaterialTheme.typography.titleLarge)
        SheetLabel("Original · ${packLanguageName(result.sourceLang)}")
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            SelectionContainer {
                Text(item.source, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(12.dp))
            }
        }
        SheetLabel(packLanguageName(result.targetLang) + if (item.edit != null) " · edited" else "")
        if (editing) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text(item.translation) },
                supportingText = { Text("Leave it empty to go back to the translation.") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(BUBBLE_EDIT_FIELD_TAG),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = { editing = false }) { Text("Cancel") }
                Button(
                    onClick = {
                        saveBubbleEdit(translation, bubble, item, draft)
                        onClose()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Lemon, contentColor = OnLemon),
                ) { Text("Save") }
            }
        } else {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Text(item.lettering, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(12.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        draft = item.lettering
                        editing = true
                    },
                ) { Text("Edit") }
                OutlinedButton(
                    onClick = {
                        translation.retranslateBubble(bubble.url, bubble.index)
                        onClose()
                    },
                ) { Text("Retranslate") }
                OutlinedButton(
                    onClick = {
                        copyText(item.lettering)
                        copied = true
                    },
                ) {
                    AnimatedContent(
                        targetState = copied,
                        transitionSpec = { fadeIn(tween(COPIED_SWAP_MILLIS)) togetherWith fadeOut(tween(COPIED_SWAP_MILLIS)) },
                        label = "bubbleCopied",
                    ) { done -> Text(if (done) "Copied" else "Copy") }
                }
            }
        }
    }
}

/** The sheet's and the panel's save rule: null text restores; unchanged text calls nothing. */
internal fun saveBubbleEdit(translation: ReaderTranslation, ref: BubbleRef, bubble: Bubble, draft: String) {
    val text = draft.trim().ifEmpty { null }
    val unchanged = if (text == null) bubble.edit == null else text == bubble.lettering
    if (!unchanged) translation.editBubble(ref.url, ref.index, text)
}

@Composable
private fun SheetLabel(text: String) =
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
