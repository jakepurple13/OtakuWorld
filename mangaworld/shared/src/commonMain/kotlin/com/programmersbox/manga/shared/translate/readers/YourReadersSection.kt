package com.programmersbox.manga.shared.translate.readers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.settings.SectionLabel
import com.programmersbox.kmpuiviews.presentation.components.settings.groupShape
import com.programmersbox.manga.pagetranslate.readers.ReaderSource
import com.programmersbox.manga.pagetranslate.readers.UserReader
import com.programmersbox.manga.shared.reader.translate.fileSize
import com.programmersbox.manga.shared.reader.translate.languageName
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher

internal const val ADD_READER_TAG = "addReader"
internal const val READER_MENU_TAG = "readerMenu:"

/**
 * The Your readers section of Manga page translation, as LazyColumn items: the label, the update
 * banner, then the readers (or the empty state) and Add reader.
 */
fun LazyListScope.yourReadersSection(state: UserReadersState, vm: UserReadersViewModel) {
    item("readers:label") {
        SectionLabel("Your readers", Modifier.animateItem().padding(start = 4.dp, top = 20.dp, bottom = 8.dp))
    }
    item("readers:banner") {
        UpdateBannerCard(state.banner, onUpdate = vm::useUpdate, onDismiss = vm::dismissBanner, modifier = Modifier.animateItem())
    }
    if (state.readers.isEmpty()) {
        item("readers:empty") { EmptyReaders(onAdd = vm::add, modifier = Modifier.animateItem()) }
    } else {
        itemsIndexed(state.readers, key = { _, row -> "reader:${row.reader.id}" }) { i, row ->
            ReaderRowItem(
                row = row,
                index = i,
                count = state.readers.size,
                onRename = { vm.rename(row.reader.id, it) },
                onLanguages = { vm.setLanguages(row.reader.id, it) },
                onCheckForUpdate = { vm.checkForUpdate(row.reader.id) },
                onReplaceFiles = { model, dictionary -> vm.replaceFiles(row.reader.id, model, dictionary) },
                onDelete = { vm.delete(row.reader.id) },
                modifier = Modifier.animateItem().padding(bottom = 3.dp),
            )
        }
        item("readers:add") {
            Box(Modifier.animateItem().padding(top = 8.dp)) {
                FilledTonalButton(onClick = vm::add, modifier = Modifier.testTag(ADD_READER_TAG)) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("Add reader", Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun EmptyReaders(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(18.dp),
        ) {
            Text("文", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                "Add a reader to read scripts the built-in ones can't, like Korean, Arabic or Cyrillic. " +
                    "Any PP-OCR text reader works: an .onnx model and its dictionary.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onAdd, modifier = Modifier.testTag(ADD_READER_TAG)) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("Add reader", Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Shows [banner] (kept through its exit animation) with Update. */
@Composable
private fun UpdateBannerCard(banner: UpdateBanner?, onUpdate: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    var last by remember { mutableStateOf(banner) }
    if (banner != null) last = banner
    AnimatedVisibility(
        visible = banner != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        val shown = last ?: return@AnimatedVisibility
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp, end = 4.dp)) {
                val size = shown.model.bytes?.let { " (${fileSize(it)})" }.orEmpty()
                Text(
                    "${shown.name}: the file at its link changed$size.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                )
                TextButton(onClick = onUpdate) { Text("Update") }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Dismiss") }
            }
        }
    }
}

/** "Korean · 13.4 MB · from huggingface.co" */
internal fun readerSummary(reader: UserReader): String {
    val from = when (val source = reader.source) {
        is ReaderSource.Link -> "from " + source.modelUrl.substringAfter("://").substringBefore('/')
        ReaderSource.Files -> "from files"
    }
    return listOf(reader.languages.joinToString(", ", transform = ::languageName), fileSize(reader.modelBytes + reader.dictionaryBytes), from)
        .filter { it.isNotEmpty() }
        .joinToString(" · ")
}

@Composable
private fun ReaderRowItem(
    row: ReaderRow,
    index: Int,
    count: Int,
    onRename: (String) -> Unit,
    onLanguages: (List<String>) -> Unit,
    onCheckForUpdate: () -> Unit,
    onReplaceFiles: (PlatformFile, PlatformFile) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var editingLanguages by remember { mutableStateOf(false) }
    var replaceModel by remember { mutableStateOf<PlatformFile?>(null) }
    val pickDictionary = rememberFilePickerLauncher(type = FileKitType.File("txt", "json")) { file ->
        val model = replaceModel
        replaceModel = null
        if (file != null && model != null) onReplaceFiles(model, file)
    }
    // Any file: Android has no MIME type for .onnx; the installer refuses other extensions.
    val pickModel = rememberFilePickerLauncher(type = FileKitType.File()) { file ->
        if (file != null) {
            replaceModel = file
            pickDictionary.launch()
        }
    }

    Surface(
        shape = groupShape(index, count),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.heightIn(min = 58.dp).padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(row.reader.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    readerSummary(row.reader),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (row.notUsedFor.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.notUsedFor.forEach { NotUsedChip("Not used for ${languageName(it)}") }
                    }
                }
            }
            if (row.inUse) {
                Text("In use", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.testTag(READER_MENU_TAG + row.reader.id)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Reader options")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    (row.reader.source as? ReaderSource.Link)?.let { link ->
                        // The full link the summary shortens to its host; selectable so it can be copied.
                        SelectionContainer {
                            Text(
                                link.modelUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 280.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                        HorizontalDivider()
                    }
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Languages") }, onClick = { menu = false; editingLanguages = true })
                    if (row.reader.source is ReaderSource.Link) {
                        DropdownMenuItem(text = { Text("Check for update") }, onClick = { menu = false; onCheckForUpdate() })
                    }
                    DropdownMenuItem(text = { Text("Replace files") }, onClick = { menu = false; pickModel.launch() })
                    DropdownMenuItem(
                        text = { Text("Delete", color = if (row.inUse) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error) },
                        enabled = !row.inUse,
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
    }

    if (renaming) RenameDialog(row.reader.name, onSave = { renaming = false; onRename(it) }, onDismiss = { renaming = false })
    if (editingLanguages) {
        LanguagesDialog(row.reader.languages, onSave = { editingLanguages = false; onLanguages(it) }, onDismiss = { editingLanguages = false })
    }
}

@Composable
private fun NotUsedChip(text: String) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun RenameDialog(name: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename") },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LanguagesDialog(languages: List<String>, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf(languages) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Languages") },
        text = {
            LanguageChips(
                languages = selected,
                onToggle = { code -> selected = if (code in selected) selected - code else selected + code },
            )
        },
        confirmButton = { TextButton(onClick = { onSave(selected) }, enabled = selected.isNotEmpty()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
