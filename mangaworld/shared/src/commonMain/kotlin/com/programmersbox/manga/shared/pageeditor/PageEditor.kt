package com.programmersbox.manga.shared.pageeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val WideLayoutMinWidth = 840.dp

sealed interface EditorKeyAction {
    data class SelectTool(val tool: EditorTool) : EditorKeyAction
    data object Undo : EditorKeyAction
    data object Redo : EditorKeyAction
    data object Save : EditorKeyAction
    data object ApplyCrop : EditorKeyAction
    data object Close : EditorKeyAction
}

/** Maps a key press to an editor action. [meta] means Cmd on macOS or Ctrl elsewhere. */
fun editorKeyAction(key: Key, meta: Boolean, shift: Boolean): EditorKeyAction? = when {
    meta && key == Key.Z -> if (shift) EditorKeyAction.Redo else EditorKeyAction.Undo
    meta && key == Key.S -> EditorKeyAction.Save
    meta -> null
    key == Key.Enter || key == Key.NumPadEnter -> EditorKeyAction.ApplyCrop
    key == Key.Escape -> EditorKeyAction.Close
    else -> when (key) {
        Key.C -> EditorTool.Crop
        Key.P -> EditorTool.Pen
        Key.M -> EditorTool.Marker
        Key.X -> EditorTool.Eraser
        Key.T -> EditorTool.Text
        Key.A -> EditorTool.Arrow
        Key.B -> EditorTool.Blur
        else -> null
    }?.let { EditorKeyAction.SelectTool(it) }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PageEditor(
    image: ImageBitmap,
    pageNumber: Int,
    onSave: (PageEditorState) -> Unit,
    onShare: (PageEditorState) -> Unit,
    shareLabel: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    state: PageEditorState = remember(image) { PageEditorState(IntSize(image.width, image.height)) },
) {
    var showDiscard by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    val requestClose = {
        if (state.editCount == 0) onClose() else showDiscard = true
    }
    val save = {
        if (state.tool == EditorTool.Crop) state.applyCrop()
        onSave(state)
    }
    val share = {
        if (state.tool == EditorTool.Crop) state.applyCrop()
        onShare(state)
    }

    // Re-take focus whenever the tool changes (the text field may have held it and then left composition),
    // so the root's key handler keeps receiving shortcuts.
    LaunchedEffect(state.tool) {
        if (state.tool != EditorTool.Text) {
            typing = false
            focusRequester.requestFocus()
        }
    }
    BackHandler(enabled = !showDiscard) { requestClose() }

    BoxWithConstraints(
        modifier = modifier
            .testTag("page_editor")
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val action = editorKeyAction(
                    key = event.key,
                    meta = event.isMetaPressed || event.isCtrlPressed,
                    shift = event.isShiftPressed,
                ) ?: return@onPreviewKeyEvent false
                when (action) {
                    // Letters and Enter belong to the text field while typing.
                    is EditorKeyAction.SelectTool -> if (typing) return@onPreviewKeyEvent false else state.selectTool(action.tool)
                    EditorKeyAction.ApplyCrop -> if (typing) return@onPreviewKeyEvent false else state.applyCrop()
                    EditorKeyAction.Undo -> state.undo()
                    EditorKeyAction.Redo -> state.redo()
                    EditorKeyAction.Save -> save()
                    EditorKeyAction.Close -> requestClose()
                }
                true
            }
            .safeDrawingPadding()
    ) {
        val wide = maxWidth >= WideLayoutMinWidth
        Column(Modifier.fillMaxSize()) {
            EditorTopBar(
                state = state,
                pageNumber = pageNumber,
                shareLabel = shareLabel,
                onClose = requestClose,
                onSave = save,
                onShare = share,
            )
            if (wide) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    EditorToolBar(state = state, vertical = true, modifier = Modifier.fillMaxHeight())
                    EditorCanvas(image = image, state = state, modifier = Modifier.weight(1f).fillMaxHeight())
                    EditorOptions(
                        state = state,
                        vertical = true,
                        onTypingChange = { typing = it },
                        modifier = Modifier.width(240.dp).fillMaxHeight(),
                    )
                }
            } else {
                EditorCanvas(image = image, state = state, modifier = Modifier.weight(1f).fillMaxWidth())
                EditorOptions(
                    state = state,
                    vertical = false,
                    onTypingChange = { typing = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                EditorToolBar(state = state, vertical = false, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    if (showDiscard) {
        val count = state.editCount
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Discard edits?") },
            text = { Text("Your ${editsLabel(count)} on page $pageNumber won't be kept.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscard = false
                        onClose()
                    },
                    modifier = Modifier.testTag("discard_confirm"),
                ) { Text("Discard") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDiscard = false },
                    modifier = Modifier.testTag("discard_keep"),
                ) { Text("Keep editing") }
            },
        )
    }
}

private fun editsLabel(count: Int) = if (count == 1) "1 edit" else "$count edits"

@Composable
private fun EditorTopBar(
    state: PageEditorState,
    pageNumber: Int,
    shareLabel: String,
    onClose: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        IconButton(onClick = onClose, modifier = Modifier.testTag("editor_close")) {
            Icon(Icons.Default.Close, contentDescription = "Close editor")
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text("Page $pageNumber", style = MaterialTheme.typography.titleMedium, maxLines = 1)
            val count = state.editCount
            val subtitle = if (count == 0) {
                "No edits"
            } else {
                val crop = state.crop
                "${editsLabel(count)} · ${crop.width.roundToInt()}×${crop.height.roundToInt()}"
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(
            onClick = state::undo,
            enabled = state.canUndo,
            modifier = Modifier.testTag("editor_undo"),
        ) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo") }
        IconButton(
            onClick = state::redo,
            enabled = state.canRedo,
            modifier = Modifier.testTag("editor_redo"),
        ) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo") }
        IconButton(onClick = onShare, modifier = Modifier.testTag("editor_share")) {
            Icon(Icons.Default.Share, contentDescription = shareLabel)
        }
        Box(Modifier.padding(start = 4.dp, end = 4.dp)) {
            Button(onClick = onSave, modifier = Modifier.testTag("editor_save")) { Text("Save") }
        }
    }
}
