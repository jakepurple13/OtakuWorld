package com.programmersbox.manga.shared.translate.readers

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.plus
import com.programmersbox.manga.pagetranslate.readers.CheckResult
import com.programmersbox.manga.pagetranslate.readers.LinkLookup
import com.programmersbox.manga.pagetranslate.readers.RemoteFile
import com.programmersbox.manga.shared.reader.translate.fileSize
import com.programmersbox.manga.shared.reader.translate.languageName
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import kotlinx.coroutines.launch

/** Check rows, in order; a failed check stops the later ones. */
internal val CheckTitles = listOf("Model opens", "Dictionary matches the model", "Reads sample text")

private val CheckHints = listOf(
    "The app opens the .onnx file as a text reader",
    "The dictionary has one entry per character the model reads",
    "The app letters a line from the dictionary and reads it back",
)

internal const val LINK_FIELD_TAG = "readerLink"
internal const val STEP_PRIMARY_TAG = "readerStepPrimary"

/**
 * The phone add flow: the "Add a reader" sheet, then each step full screen over the page.
 * Steps slide forward, and back on Back.
 */
@Composable
fun AddReaderFlow(state: UserReadersState, vm: UserReadersViewModel) {
    if (state.flow == AddStep.Choose) AddReaderSheet(onLink = vm::startLink, onFiles = vm::startFiles, onDismiss = vm::cancel)

    val step = state.flow?.takeIf { it != AddStep.Choose }
    // Keeps the last step on screen while the page slides away.
    var shown by remember { mutableStateOf(step) }
    if (step != null) shown = step
    AnimatedVisibility(
        visible = step != null,
        enter = slideInHorizontally { it / 5 } + fadeIn(),
        exit = slideOutHorizontally { it / 5 } + fadeOut(),
    ) {
        shown?.let { AddReaderSteps(it, vm) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddReaderSheet(onLink: () -> Unit, onFiles: () -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val pick: (() -> Unit) -> Unit = { then -> scope.launch { sheetState.hide() }.invokeOnCompletion { then() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Add a reader", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 4.dp))
            SheetOption(Icons.Default.Link, "From a link", "A Hugging Face folder or file link, or any direct link") { pick(onLink) }
            SheetOption(Icons.Default.Folder, "From files", "An .onnx model and its dictionary already on this device") { pick(onFiles) }
        }
    }
}

@Composable
private fun SheetOption(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(14.dp)) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(8.dp))
            }
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Forward order of the steps; a lower target slides back. */
internal fun AddStep.order(): Int = when (this) {
    AddStep.Choose -> 0
    is AddStep.Link -> if (lookup == null) 1 else 2
    is AddStep.Files -> 2
    is AddStep.Progress -> 3
    is AddStep.Checks -> 4
    is AddStep.Languages -> 5
}

internal fun AddStep.title(): String = when (this) {
    AddStep.Choose -> "Add a reader"
    is AddStep.Link -> "Add from a link"
    is AddStep.Files -> "Add from files"
    is AddStep.Progress -> "Adding the reader"
    is AddStep.Checks -> "Check the reader"
    is AddStep.Languages -> name.ifBlank { "New reader" }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun AddReaderSteps(step: AddStep, vm: UserReadersViewModel) {
    BackHandler { vm.back() }
    OtakuScaffold(
        topBar = {
            TopAppBar(
                title = { Text(step.title()) },
                navigationIcon = { IconButton(onClick = vm::cancel) { Icon(Icons.Default.Close, contentDescription = "Cancel") } },
            )
        },
        bottomBar = { AddReaderButtons(step, vm, Modifier.navigationBarsPadding()) },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AnimatedContent(
            targetState = step,
            contentKey = { it.order() },
            transitionSpec = {
                val forward = targetState.order() >= initialState.order()
                val sign = if (forward) 1 else -1
                (slideInHorizontally { sign * it / 5 } + fadeIn()) togetherWith (slideOutHorizontally { -sign * it / 5 } + fadeOut())
            },
            label = "addReaderStep",
        ) { s ->
            AddReaderStepContent(s, vm, padding + PaddingValues(horizontal = 16.dp))
        }
    }
}

/** One step's content, [contentPadding] around its list; the desktop dialog hosts the same steps. */
@Composable
fun AddReaderStepContent(step: AddStep, vm: UserReadersViewModel, contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    when (step) {
        AddStep.Choose -> Unit
        is AddStep.Link -> LinkStep(step, vm::lookUp, vm::pick, vm::dictionaryLink, vm::dictionaryFile, contentPadding, modifier)
        is AddStep.Files -> FilesStep(step, vm::pickModelFile, vm::pickDictionaryFile, contentPadding, modifier)
        is AddStep.Progress -> ProgressStep(step, contentPadding, modifier)
        is AddStep.Checks -> ChecksStep(step, contentPadding, modifier)
        is AddStep.Languages -> LanguagesStep(step, vm::setName, vm::toggleLanguage, contentPadding, modifier)
    }
}

/** The step's buttons: Cancel or Back, then its main action. */
@Composable
fun AddReaderButtons(step: AddStep, vm: UserReadersViewModel, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        val primary: @Composable (String, Boolean, () -> Unit) -> Unit = { text, enabled, onClick ->
            Button(onClick = onClick, enabled = enabled, modifier = Modifier.testTag(STEP_PRIMARY_TAG)) { Text(text) }
        }
        when (step) {
            AddStep.Choose -> Unit
            is AddStep.Link -> if (step.lookup == null || step.lookup is LinkLookup.Failed) {
                TextButton(onClick = vm::cancel) { Text("Cancel") }
            } else {
                TextButton(onClick = vm::back) { Text("Back") }
                val size = listOfNotNull(step.model?.bytes, step.dictionary?.bytes)
                    .takeIf { it.size == 2 }?.sum()?.let { " ${fileSize(it)}" }.orEmpty()
                primary("Download$size", step.model != null && step.dictionary != null && !step.loading, vm::download)
            }

            is AddStep.Files, is AddStep.Progress -> TextButton(onClick = vm::cancel) { Text("Cancel") }
            is AddStep.Checks -> {
                TextButton(onClick = vm::cancel) { Text("Cancel") }
                val r = step.results
                when {
                    step.running -> Unit
                    step.updating && r.allPassed() -> primary("Use new file", true, vm::save)
                    step.updating && r.usable() -> primary("Use anyway", true, vm::saveAnyway)
                    r.allPassed() -> primary("Next", true, vm::saveAnyway)
                    r.usable() -> primary("Save anyway", true, vm::saveAnyway)
                    !step.updating && r.size == 2 -> primary("Pick another dictionary", true, vm::back)
                    !step.updating -> OutlinedButton(onClick = vm::back) { Text("Back") }
                }
            }

            is AddStep.Languages -> {
                TextButton(onClick = vm::back) { Text("Back") }
                primary("Save", step.name.isNotBlank() && step.languages.isNotEmpty(), vm::save)
            }
        }
    }
}

@Composable
private fun StepList(contentPadding: PaddingValues, modifier: Modifier, content: LazyListScope.() -> Unit) =
    LazyColumn(contentPadding = contentPadding, modifier = modifier.fillMaxSize(), content = content)

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) = Text(
    text,
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.primary,
    modifier = modifier.padding(start = 4.dp, top = 14.dp, bottom = 8.dp),
)

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)

@Composable
fun LinkStep(
    step: AddStep.Link,
    onLookUp: (String) -> Unit,
    onPick: (RemoteFile, RemoteFile?) -> Unit,
    onDictionaryLink: (String) -> Unit,
    onDictionaryFile: (PlatformFile) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    var url by remember { mutableStateOf(step.url) }
    StepList(contentPadding, modifier) {
        item("url") {
            Column(Modifier.animateItem()) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Hugging Face or direct link") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (url.isNotBlank()) onLookUp(url) }),
                    trailingIcon = { if (step.loading && step.lookup == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
                    modifier = Modifier.fillMaxWidth().testTag(LINK_FIELD_TAG),
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Muted("A folder link lists its files. A file link downloads that file.", Modifier.weight(1f).padding(start = 4.dp))
                    TextButton(onClick = { onLookUp(url) }, enabled = url.isNotBlank() && !step.loading) { Text("Look up") }
                }
            }
        }
        step.error?.let { error ->
            item("error") { Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.animateItem()) }
        }
        when (val lookup = step.lookup) {
            is LinkLookup.Folder -> {
                item("modelsLabel") { Label("Model", Modifier.animateItem()) }
                items(lookup.models, key = { "model:${it.url}" }) { file ->
                    FileChoice(file, null, file == step.model, { onPick(file, step.dictionary) }, Modifier.animateItem())
                }
                item("dictionariesLabel") { Label("Dictionary", Modifier.animateItem()) }
                items(lookup.dictionaries, key = { "dict:${it.url}" }) { file ->
                    val why = if (file == lookup.suggestedDictionary) "picked because it sits next to the model" else null
                    FileChoice(file, why, file == step.dictionary, { onPick(step.model ?: return@FileChoice, file) }, Modifier.animateItem())
                }
            }

            is LinkLookup.SingleModel -> {
                item("modelLabel") { Label("Model", Modifier.animateItem()) }
                item("model") { FileChoice(lookup.model, null, true, {}, Modifier.animateItem()) }
                item("dictionaryLabel") { Label("Dictionary", Modifier.animateItem()) }
                item("dictionary") { DictionaryForModel(step.dictionary, step.loading, onDictionaryLink, onDictionaryFile, Modifier.animateItem()) }
            }

            is LinkLookup.Failed, null -> Unit
        }
    }
}

@Composable
private fun FileChoice(file: RemoteFile, why: String?, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().padding(bottom = 3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 14.dp, top = 4.dp, bottom = 4.dp)) {
            RadioButton(selected = selected, onClick = onClick)
            Column {
                Text(file.name, style = MaterialTheme.typography.bodyMedium)
                Muted(listOfNotNull(file.bytes?.let(::fileSize), why).joinToString(" · ").ifEmpty { "Size unknown" })
            }
        }
    }
}

/** A single-model link's dictionary: another link, or a file on the device. */
@Composable
private fun DictionaryForModel(
    picked: RemoteFile?,
    loading: Boolean,
    onLink: (String) -> Unit,
    onFile: (PlatformFile) -> Unit,
    modifier: Modifier = Modifier,
) {
    var link by remember { mutableStateOf("") }
    val pickFile = rememberFilePickerLauncher(type = FileKitType.File("txt", "json")) { file -> if (file != null) onFile(file) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (picked != null) FileChoice(picked, null, true, {})
        OutlinedTextField(
            value = link,
            onValueChange = { link = it },
            label = { Text("Dictionary link (.txt or .json)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { if (link.isNotBlank()) onLink(link) }),
            trailingIcon = { if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onLink(link) }, enabled = link.isNotBlank() && !loading) { Text("Use link") }
            Muted("or")
            OutlinedButton(onClick = { pickFile.launch() }, enabled = !loading) { Text("Pick a file") }
        }
    }
}

@Composable
fun FilesStep(
    step: AddStep.Files,
    onPickModel: (PlatformFile) -> Unit,
    onPickDictionary: (PlatformFile) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    // Any file: Android has no MIME type for .onnx; the installer refuses other extensions.
    val pickModel = rememberFilePickerLauncher(type = FileKitType.File()) { file -> if (file != null) onPickModel(file) }
    val pickDictionary = rememberFilePickerLauncher(type = FileKitType.File("txt", "json")) { file -> if (file != null) onPickDictionary(file) }
    StepList(contentPadding, modifier) {
        item("modelLabel") { Label("1. Model", Modifier.animateItem()) }
        item("model") {
            PickCard(step.model, "Pick the .onnx model", enabled = true, onClick = { pickModel.launch() }, modifier = Modifier.animateItem())
        }
        item("dictionaryLabel") { Label("2. Dictionary", Modifier.animateItem()) }
        item("dictionary") {
            PickCard(
                step.dictionary,
                "Pick the .txt or .json dictionary that came with the model",
                enabled = step.model != null,
                onClick = { pickDictionary.launch() },
                modifier = Modifier.animateItem(),
            )
        }
        item("note") {
            Muted("The files are copied into the app. The originals stay where they are.", Modifier.animateItem().padding(4.dp, 12.dp))
        }
    }
}

@Composable
private fun PickCard(picked: String?, hint: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = if (picked != null) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (picked != null) {
                Text(picked, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Muted("Picked · tap to change")
            } else {
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.5f))
            }
        }
    }
}

@Composable
fun ProgressStep(step: AddStep.Progress, contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    StepList(contentPadding, modifier) {
        item("progress") {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.animateItem().fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(step.file.ifEmpty { "Starting…" }, style = MaterialTheme.typography.bodyMedium)
                    val total = step.total
                    if (total != null && total > 0) {
                        LinearProgressIndicator(progress = { (step.done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        Muted("${fileSize(step.done)} of ${fileSize(total)}")
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Muted(fileSize(step.done))
                    }
                }
            }
        }
    }
}

@Composable
fun ChecksStep(step: AddStep.Checks, contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    StepList(contentPadding, modifier) {
        items(CheckTitles.indices.toList(), key = { "check:$it" }) { i ->
            val result = step.results.getOrNull(i)
            CheckRow(
                title = CheckTitles[i],
                result = result,
                running = step.running && i == step.results.size,
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun CheckRow(title: String, result: CheckResult?, running: Boolean, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp)) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when {
                result != null -> {
                    // Pops in with a spring when the result arrives.
                    val scale = remember(result) { Animatable(0.2f) }
                    LaunchedEffect(result) { scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
                    Surface(
                        shape = CircleShape,
                        color = if (result.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(24.dp).graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        },
                    ) {
                        Icon(
                            if (result.passed) Icons.Default.Check else Icons.Default.PriorityHigh,
                            contentDescription = if (result.passed) "Passed" else "Failed",
                            modifier = Modifier.padding(4.dp),
                        )
                    }
                }

                running -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp)
                else -> Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.size(24.dp)) {}
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Muted(result?.detail?.ifBlank { null } ?: CheckHints[CheckTitles.indexOf(title)])
        }
    }
}

@Composable
fun LanguagesStep(
    step: AddStep.Languages,
    onName: (String) -> Unit,
    onToggle: (String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    StepList(contentPadding, modifier) {
        item("name") {
            OutlinedTextField(
                value = step.name,
                onValueChange = onName,
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.animateItem().fillMaxWidth(),
            )
        }
        item("languagesLabel") { Label("Languages it reads", Modifier.animateItem()) }
        item("guess") {
            Muted(
                if (step.guessedFrom.isNotEmpty()) "Guessed from the file name ${step.guessedFrom}. Change if it's wrong."
                else "Add the languages this reader reads.",
                Modifier.animateItem().padding(horizontal = 4.dp),
            )
        }
        item("chips") { LanguageChips(step.languages, onToggle, Modifier.animateItem().padding(vertical = 8.dp)) }
        item("note") {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.animateItem().fillMaxWidth()) {
                Text(
                    "Titles in these languages use this reader. Auto-detect keeps using the built-in readers.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
    }
}

/**
 * Chips for [languages] (on) plus any switched off here (off, so they can be switched back), and
 * "Add language", which picks from every translation language but Japanese (always the built-in reader).
 */
@Composable
internal fun LanguageChips(languages: List<String>, onToggle: (String) -> Unit, modifier: Modifier = Modifier) {
    // Every chip shown so far, in order; a chip switched off stays so it can be switched back.
    val seen = remember { mutableStateListOf(*languages.toTypedArray()) }
    val shown = (seen + languages).distinct()
    var picking by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        shown.forEach { code ->
            FilterChip(
                selected = code in languages,
                onClick = { onToggle(code) },
                label = { Text(languageName(code)) },
                leadingIcon = if (code in languages) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else null,
            )
        }
        AssistChip(
            onClick = { picking = true },
            label = { Text("Add language") },
            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
    }
    if (picking) {
        LanguagePickerSheet(
            exclude = shown + "ja",
            onPick = { code ->
                picking = false
                seen += code
                onToggle(code)
            },
            onDismiss = { picking = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguagePickerSheet(exclude: List<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("Add language", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
        LazyColumn {
            items(TranslationLanguages.all.filter { it.code !in exclude }, key = { it.code }) { language ->
                ListItem(
                    headlineContent = { Text(language.englishName) },
                    supportingContent = { Text(language.nativeName) },
                    modifier = Modifier.animateItem().clickable { onPick(language.code) },
                )
            }
        }
    }
}
