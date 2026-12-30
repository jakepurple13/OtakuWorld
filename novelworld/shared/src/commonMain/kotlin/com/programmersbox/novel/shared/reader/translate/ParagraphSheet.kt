package com.programmersbox.novel.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemon
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemonInk
import com.programmersbox.kmpuiviews.translation.languageName
import com.programmersbox.novel.shared.reader.ReaderPage
import com.programmersbox.novel.shared.translate.BlockState
import com.programmersbox.novel.shared.translate.NovelTranslation
import com.programmersbox.novel.shared.translate.translatableText
import com.programmersbox.shared.platform
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val PARAGRAPH_SHEET_TAG = "paragraphSheet"

/** "Copied" shows on a copy button this long. */
private const val COPIED_MILLIS = 2_000L
private const val COPIED_SWAP_MILLIS = 150

private const val ORIGINAL = "Original"

/** The paragraph the sheet is about: block [index] of the chapter at [chapter] and [url]. */
internal data class HeldParagraph(val chapter: Int, val url: String, val index: Int)

/** Keeps the sheet through a rotation or a theme change. */
internal val HeldParagraphSaver = Saver<HeldParagraph?, ArrayList<Any>>(
    save = { held -> held?.let { arrayListOf(it.chapter, it.url, it.index) } },
    restore = { (chapter, url, index) -> HeldParagraph(chapter as Int, url as String, index as Int) },
)

/**
 * The sheet of the [held] paragraph. It goes when the chapter changes, translation turns off or the block isn't
 * translated any more, except that a changed draft stays while the block is translated again. After a restore it
 * waits for the page. [held] is read here, so that opening composes nothing of the page.
 */
@Composable
internal fun HeldParagraphSheet(
    held: MutableState<HeldParagraph?>,
    translation: NovelTranslation,
    page: ReaderPage,
    isOpenChapter: (HeldParagraph) -> Boolean,
    asDialog: Boolean = platform() == "Desktop",
) {
    val paragraph = held.value ?: return
    key(paragraph) {
        val enabled by translation.enabled.collectAsState()
        val state by remember(translation) { translation.block(paragraph.index) }.collectAsState()
        val languages by translation.languages.collectAsState()
        val editor = rememberSaveable(saver = Editor.Saver) { Editor() }
        val blocks = when (page) {
            is ReaderPage.Blocks -> page.blocks
            is ReaderPage.Plain -> page.paragraphs
            else -> emptyList()
        }
        val isLoading = page is ReaderPage.Loading || (page is ReaderPage.Plain && page.text.isEmpty())
        val original = blocks.getOrNull(paragraph.index)?.translatableText()
        val done = state as? BlockState.Done
        // Saving the draft beats the translation that is on its way
        val isKept = done != null || (state == BlockState.Working && editor.isChanged)
        when {
            !enabled || !isOpenChapter(paragraph) -> LaunchedEffect(Unit) { held.value = null }
            isLoading -> Unit
            original == null || !isKept -> LaunchedEffect(Unit) { held.value = null }
            else -> ParagraphSheet(
                original = original,
                translation = done?.text ?: editor.before.orEmpty(),
                sourceName = (languages?.source ?: languages?.detected)?.let(::languageName) ?: ORIGINAL,
                targetName = languages?.let { languageName(it.target ?: it.globalTarget) }.orEmpty(),
                // The sheet may still be on its way out when the chapter has changed
                onEdit = { if (isOpenChapter(paragraph)) translation.edit(paragraph.index, it) },
                onRetranslate = { if (isOpenChapter(paragraph)) translation.retranslate(paragraph.index) },
                onDismiss = { held.value = null },
                asDialog = asDialog,
                editor = editor,
            )
        }
    }
}

/** The editor, while it is open: [before] is the text it opened with. */
internal class Editor {
    var before by mutableStateOf<String?>(null)
    var draft by mutableStateOf("")

    /** Something was typed that a dismiss from outside would lose. */
    val isChanged get() = before != null && draft != before

    companion object {
        /** Nothing is saved while the editor is closed. */
        val Saver = Saver<Editor, ArrayList<String>>(
            save = { editor -> editor.before?.let { arrayListOf(it, editor.draft) } },
            restore = { (before, draft) ->
                Editor().also {
                    it.before = before
                    it.draft = draft
                }
            },
        )
    }
}

/**
 * A paragraph's original and translation, with copy, edit and retranslate: a bottom sheet, or a dialog [asDialog].
 * While an edit has changes, only Save and Cancel close it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
internal fun ParagraphSheet(
    original: String,
    translation: String,
    sourceName: String,
    targetName: String,
    onEdit: (String) -> Unit,
    onRetranslate: () -> Unit,
    onDismiss: () -> Unit,
    asDialog: Boolean = platform() == "Desktop",
    editor: Editor = rememberSaveable(saver = Editor.Saver) { Editor() },
) {
    // A lambda, not a local function: the compiler names one of those in a way the JVM refuses
    val content: @Composable (close: (then: () -> Unit) -> Unit, modifier: Modifier) -> Unit = { close, modifier ->
        ParagraphContent(original, translation, sourceName, targetName, editor, onEdit, onRetranslate, close, modifier)
    }

    if (asDialog) {
        BasicAlertDialog(onDismissRequest = { if (!editor.isChanged) onDismiss() }) {
            Surface(shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor) {
                content(
                    { then ->
                        then()
                        onDismiss()
                    },
                    Modifier.padding(top = 24.dp),
                )
            }
        }
    } else {
        var leaving by remember { mutableStateOf(false) }
        @Suppress("DEPRECATION") // Its replacement is only in newer Material 3, and this one vetoes a swipe
        val sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || leaving || !editor.isChanged },
        )
        val scope = rememberCoroutineScope()
        ModalBottomSheet(
            onDismissRequest = {
                // Not every way out asks confirmValueChange first
                if (editor.isChanged) scope.launch { sheetState.show() } else onDismiss()
            },
            sheetState = sheetState,
            // A predictive back that is vetoed leaves the sheet shrunken, so with a draft it must not start
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !editor.isChanged),
        ) {
            BackHandler(enabled = editor.isChanged) {}
            content(
                { then ->
                    if (!leaving) {
                        leaving = true
                        scope.launch {
                            try {
                                sheetState.hide()
                            } finally {
                                // Also when something cuts the slide short
                                then()
                                onDismiss()
                            }
                        }
                    }
                },
                Modifier.navigationBarsPadding().imePadding(),
            )
        }
    }
}

/** The texts scroll and the buttons stay below them, clear of the keyboard. [close] closes the sheet and runs its argument. */
@Composable
private fun ParagraphContent(
    original: String,
    translation: String,
    sourceName: String,
    targetName: String,
    editor: Editor,
    onEdit: (String) -> Unit,
    onRetranslate: () -> Unit,
    close: (then: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val copy = rememberCopyText()
    val editing = editor.before != null
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .testTag(PARAGRAPH_SHEET_TAG)
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        ) {
            Text(
                if (editing) "Edit translation" else "Paragraph",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            if (editing) {
                OutlinedTextField(
                    value = editor.draft,
                    onValueChange = { editor.draft = it },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Translation" },
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(
                        // Only "Original" when the language isn't known
                        listOf(ORIGINAL, sourceName).distinct().joinToString(" · "),
                        Modifier.weight(1f),
                    )
                    var copied by copiedState()
                    IconButton(
                        onClick = {
                            copy(original)
                            copied = true
                        },
                        modifier = Modifier.size(48.dp).announced(copied),
                    ) {
                        Icon(
                            if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = if (copied) "Copied" else "Copy the original",
                        )
                    }
                }
                Quote(original)
                Label(
                    listOf("Translation", targetName).filter { it.isNotEmpty() }.joinToString(" · "),
                    Modifier.padding(top = 8.dp),
                )
                Quote(translation)
            }
        }
        if (editing) {
            Column {
                Button(
                    onClick = {
                        val text = editor.draft.trim()
                        if (text == editor.before?.trim()) editor.before = null else close { onEdit(text) }
                    },
                    enabled = editor.draft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = TranslateLemon, contentColor = TranslateLemonInk),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).description("Save translation"),
                ) { Text("Save") }
                TextButton(
                    onClick = { editor.before = null },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).description("Cancel editing"),
                ) { Text("Cancel") }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                var copied by copiedState()
                Action(
                    description = if (copied) "Copied" else "Copy the translation",
                    onClick = {
                        copy(translation)
                        copied = true
                    },
                    modifier = Modifier.weight(1f).announced(copied),
                ) {
                    AnimatedContent(
                        targetState = copied,
                        transitionSpec = { fadeIn(tween(COPIED_SWAP_MILLIS)) togetherWith fadeOut(tween(COPIED_SWAP_MILLIS)) },
                        label = "paragraphCopied",
                    ) { done -> Text(if (done) "Copied" else "Copy", maxLines = 1) }
                }
                Action(
                    description = "Edit translation",
                    onClick = {
                        editor.draft = translation
                        editor.before = translation
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Edit", maxLines = 1) }
                Action(
                    description = "Retranslate this paragraph",
                    onClick = { close(onRetranslate) },
                    modifier = Modifier.weight(1f),
                ) { Text("Retranslate", maxLines = 1) }
            }
        }
    }
}

@Composable
private fun Action(description: String, onClick: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) =
    OutlinedButton(
        onClick = onClick,
        // Room for three side by side on a narrow phone
        contentPadding = ButtonDefaults.TextButtonContentPadding,
        modifier = modifier.heightIn(min = 48.dp).description(description),
    ) { content() }

private fun Modifier.description(text: String) = semantics { contentDescription = text }

/** A screen reader says the new description while [isNews], without moving to it. */
private fun Modifier.announced(isNews: Boolean) = if (isNews) semantics { liveRegion = LiveRegionMode.Polite } else this

/** True for a moment after it is set. */
@Composable
private fun copiedState(): MutableState<Boolean> {
    val copied = remember { mutableStateOf(false) }
    LaunchedEffect(copied.value) {
        if (copied.value) {
            delay(COPIED_MILLIS)
            copied.value = false
        }
    }
    return copied
}

@Composable
private fun rememberCopyText(): (String) -> Unit {
    @Suppress("DEPRECATION") // LocalClipboard's ClipEntry has no common constructor yet.
    val clipboard = LocalClipboardManager.current
    return remember(clipboard) { { text -> clipboard.setText(AnnotatedString(text)) } }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) = Text(
    text,
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier,
)

@Composable
private fun Quote(text: String) = SelectionContainer { Text(text, style = MaterialTheme.typography.bodyLarge) }
