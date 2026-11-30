package com.programmersbox.manga.shared.pageeditor

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.math.roundToLong

private val WideSheetMinWidth = 840.dp
private const val KB = 1024L

/** "about N KB", or "about N.N MB" from 1024 KB up. */
fun sizeLabel(bytes: Long): String {
    val kb = (bytes / KB.toDouble()).roundToLong()
    if (kb < KB) return "about $kb KB"
    val tenths = (kb * 10 / KB.toDouble()).roundToLong()
    return "about ${tenths / 10}.${tenths % 10} MB"
}

/** Format sheet → system save dialog → write. [onSaved] gets the chosen file name; cancel leaves everything as is. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavePageSheet(
    preview: ImageBitmap,
    edited: Boolean,
    editCount: Int,
    suggestedName: String,
    encode: suspend (PageImageFormat) -> ByteArray,
    onSaved: (fileName: String) -> Unit,
    onDismiss: () -> Unit,
    saveTo: suspend (bytes: ByteArray, file: PlatformFile) -> Unit = { b, f -> f.write(b) },
) {
    var format by remember { mutableStateOf(PageImageFormat.Png) }
    val scope = rememberCoroutineScope()
    val notifier = koinInject<InAppNotifier>()
    var busy by remember { mutableStateOf(false) }
    var pendingFormat by remember { mutableStateOf(PageImageFormat.Png) }

    val launcher = rememberFileSaverLauncher(FileKitDialogSettings.createDefault()) { file ->
        if (file == null) {
            busy = false
        } else {
            scope.launch {
                try {
                    handlePickedFile(file, pendingFormat, encode, saveTo, onSaved)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    notifier.error("Couldn't save page", subtitle = e.message)
                } finally {
                    busy = false
                }
            }
        }
    }

    val content: @Composable () -> Unit = {
        SavePageContent(
            preview = preview,
            edited = edited,
            editCount = editCount,
            format = format,
            onFormat = { format = it },
            busy = busy,
            onCancel = { if (!busy) onDismiss() },
            onChoose = {
                if (!busy) {
                    busy = true
                    pendingFormat = format
                    launcher.launch(suggestedName = suggestedName, defaultExtension = format.extension)
                }
            },
        )
    }

    BoxWithConstraints {
        if (maxWidth >= WideSheetMinWidth) {
            Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
                Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) { content() }
            }
        } else {
            ModalBottomSheet(
                onDismissRequest = { if (!busy) onDismiss() },
                sheetState = rememberModalBottomSheetState(
                    skipPartiallyExpanded = true,
                    confirmValueChange = { !busy },
                ),
            ) { content() }
        }
    }
}

@Composable
private fun SavePageContent(
    preview: ImageBitmap,
    edited: Boolean,
    editCount: Int,
    format: PageImageFormat,
    onFormat: (PageImageFormat) -> Unit,
    busy: Boolean,
    onCancel: () -> Unit,
    onChoose: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Image(
            bitmap = preview,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .heightIn(max = 110.dp)
                .align(Alignment.CenterHorizontally),
        )
        Text("${preview.width} × ${preview.height}", style = MaterialTheme.typography.titleMedium)
        Text(
            "${format.label.uppercase()} · ${sizeLabel(estimateBytes(preview.width, preview.height, format))}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            if (edited) "$editCount edit${if (editCount == 1) "" else "s"} baked in" else "Original, no edits",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageImageFormat.entries.forEach { f ->
                FilterChip(
                    selected = f == format,
                    onClick = { onFormat(f) },
                    label = { Text(f.label) },
                    modifier = Modifier.testTag("format_${f.name}"),
                )
            }
        }
        Text(
            "Next you pick the folder and file name.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(onClick = onCancel, modifier = Modifier.testTag("save_cancel")) { Text("Cancel") }
            Button(onClick = onChoose, enabled = !busy, modifier = Modifier.testTag("choose_location")) {
                Text("Choose location…")
            }
        }
    }
}
