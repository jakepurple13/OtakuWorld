package com.programmersbox.manga.shared.translate

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedCard
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.packLanguageName
import com.programmersbox.manga.pagetranslate.reader.PageLanguages
import com.programmersbox.manga.shared.reader.translate.FromList
import com.programmersbox.manga.shared.reader.translate.OptionRow
import com.programmersbox.manga.shared.reader.translate.TO_OPTION_TAG
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.shared.reader.translate.Lemon
import com.programmersbox.manga.shared.reader.translate.ModelRows
import com.programmersbox.manga.shared.reader.translate.OnLemon
import com.programmersbox.manga.shared.reader.translate.languageName

internal const val CHAPTER_PROMPT_SHEET_TAG = "chapterPrompt:sheet"
internal const val CHAPTER_PROMPT_DIALOG_TAG = "chapterPrompt:dialog"
internal const val CHAPTER_PROMPT_FROM_TAG = "chapterPromptFrom"
internal const val CHAPTER_PROMPT_TO_TAG = "chapterPromptTo"
internal const val CHAPTER_PROMPT_TO_LIST_TAG = "chapterPromptToList"
internal const val CHAPTER_PROMPT_CHECKING_TAG = "chapterPrompt:checking"

/** [requests]' prompt while one is pending: a bottom sheet on phone, a dialog ([asDialog]) on desktop. */
@Composable
internal fun ChapterTranslatePromptHost(
    requests: ChapterTranslateRequests,
    asDialog: Boolean,
    onOpenTranslationSettings: () -> Unit,
    onOpenTranslationModels: () -> Unit,
    /** Opens Manga page translation in Settings, where readers are added. */
    onAddReader: () -> Unit = {},
) {
    val prompt by requests.prompt.collectAsState()
    val progress by requests.modelProgress.collectAsState()
    val error by requests.modelError.collectAsState()
    prompt?.let {
        ChapterTranslatePrompt(
            prompt = it,
            progress = progress,
            error = error,
            asDialog = asDialog,
            onDownload = requests::download,
            onTranslate = requests::confirm,
            onCancel = requests::dismiss,
            onOpenTranslationSettings = {
                requests.dismiss()
                onOpenTranslationSettings()
            },
            onOpenTranslationModels = {
                requests.dismiss()
                onOpenTranslationModels()
            },
            onLanguages = requests::setLanguages,
            onAddReader = {
                requests.dismiss()
                onAddReader()
            },
        )
    }
}

/**
 * "Translate Chapter 22 · Downloads the chapter and translates it · Japanese → English", with
 * what is missing: no target (a link to the Translation page), no translator (a link to Translation
 * models) or page models (Download rows).
 * Translate stays disabled until nothing is missing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChapterTranslatePrompt(
    prompt: ChapterPrompt,
    progress: Map<String, Float>,
    error: String?,
    asDialog: Boolean,
    onDownload: (ModelFile) -> Unit,
    onTranslate: () -> Unit,
    onCancel: () -> Unit,
    onOpenTranslationSettings: () -> Unit,
    onOpenTranslationModels: () -> Unit,
    onLanguages: (source: String?, target: String) -> Unit,
    onAddReader: () -> Unit = {},
) {
    val translate = @Composable {
        Button(
            onClick = onTranslate,
            enabled = prompt.ready,
            colors = ButtonDefaults.buttonColors(containerColor = Lemon, contentColor = OnLemon),
        ) { Text("Translate") }
    }
    val cancel = @Composable { TextButton(onClick = onCancel) { Text("Cancel") } }
    if (asDialog) {
        AlertDialog(
            onDismissRequest = onCancel,
            title = { PromptTitle(prompt) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PromptBody(
                        prompt, progress, error, onDownload, onOpenTranslationSettings, onOpenTranslationModels, onLanguages, onAddReader,
                        listColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    )
                }
            },
            confirmButton = translate,
            dismissButton = cancel,
            modifier = Modifier.testTag(CHAPTER_PROMPT_DIALOG_TAG),
        )
    } else {
        ModalBottomSheet(
            onDismissRequest = onCancel,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .testTag(CHAPTER_PROMPT_SHEET_TAG)
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp),
            ) {
                PromptTitle(prompt)
                PromptBody(
                    prompt, progress, error, onDownload, onOpenTranslationSettings, onOpenTranslationModels, onLanguages, onAddReader,
                    listColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    cancel()
                    translate()
                }
            }
        }
    }
}

@Composable
private fun PromptTitle(prompt: ChapterPrompt) {
    val chapters = prompt.groups.flatMap { it.chapters }
    val title = when (prompt.chapterCount) {
        0 -> "Already translated"
        1 -> "Translate ${chapters.single().name}"
        else -> "Translate ${prompt.chapterCount} chapters"
    }
    // Lemon reads on dark surfaces only; light ones get the darker amber, as the Details ring.
    val mark = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Lemon else Color(0xFF8A6A00)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Default.Translate, contentDescription = null, tint = mark)
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun PromptBody(
    prompt: ChapterPrompt,
    progress: Map<String, Float>,
    error: String?,
    onDownload: (ModelFile) -> Unit,
    onOpenTranslationSettings: () -> Unit,
    onOpenTranslationModels: () -> Unit,
    onLanguages: (source: String?, target: String) -> Unit,
    onAddReader: () -> Unit,
    /** The surface behind the From list (the sheet's or the dialog's). */
    listColor: Color,
) {
    Text(
        if (prompt.downloaded) "Translates the downloaded pages." else "Downloads the chapter and translates it.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val pair = prompt.pair
    if (pair == null) {
        Need(
            title = "No language to translate to",
            body = "Pick one on the Translation page.",
            button = "Open Translation settings",
            onClick = onOpenTranslationSettings,
        )
        return
    }
    LanguagePair(prompt, pair, onLanguages, onAddReader, listColor)
    prompt.noReader?.let { language ->
        Need(
            title = "No reader for ${packLanguageName(language)}",
            body = null,
            button = "Add a reader",
            onClick = onAddReader,
        )
    }
    if (!prompt.engineReady) {
        Need(
            title = "No translator set up",
            body = "Pick Ollama or a custom server in Translation models. Page text is sent there; images stay on this device.",
            button = "Open Translation models",
            onClick = onOpenTranslationModels,
        )
    }
    if (prompt.missing.isNotEmpty()) {
        Text(
            "Download these first",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ModelRows(prompt.missing, progress, onDownload)
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun Need(title: String, body: String?, button: String, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        body?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    OutlinedButton(onClick = onClick) { Text(button) }
}

private enum class OpenList { From, To }

/** From → To fields; tapping one opens its list below. A pick applies to this run only. */
@Composable
private fun LanguagePair(
    prompt: ChapterPrompt,
    pair: ChapterPair,
    onLanguages: (source: String?, target: String) -> Unit,
    onAddReader: () -> Unit,
    listColor: Color,
) {
    var open by remember { mutableStateOf<OpenList?>(null) }
    // The list shown while closing, so the exit animation keeps the same list.
    var shown by remember { mutableStateOf(OpenList.From) }
    open?.let { shown = it }
    val mixed = prompt.groups.size > 1
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LanguageField(
            label = "From",
            value = pair.source?.let(::languageName) ?: "Auto-detect",
            tag = CHAPTER_PROMPT_FROM_TAG,
            onClick = { open = if (open == OpenList.From) null else OpenList.From },
            modifier = Modifier.weight(1f),
        )
        Text("→", style = MaterialTheme.typography.titleMedium)
        LanguageField(
            label = "To",
            value = languageName(pair.target),
            tag = CHAPTER_PROMPT_TO_TAG,
            onClick = { open = if (open == OpenList.To) null else OpenList.To },
            modifier = Modifier.weight(1f),
        )
    }
    AnimatedVisibility(open != null) {
        when (shown) {
            OpenList.From -> FromList(
                PageLanguages(pair.source, pair.target, pair.target, null, false, titleSource = prompt.titleSource()),
                prompt.fromRows,
                autoLabel = if (mixed) "Auto-detect (each chapter)" else "Auto-detect",
                headerColor = listColor,
                onAddReader = onAddReader,
            ) {
                open = null
                onLanguages(it, pair.target)
            }

            OpenList.To -> ToLanguages(pair.target) {
                open = null
                onLanguages(pair.source, it)
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (pair.target == prompt.defaultTarget) "To is your default (Settings › Translation)"
            else prompt.defaultTarget?.let { "Just this time · your default stays ${languageName(it)}" } ?: "Just this time",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (prompt.checking) {
            CircularProgressIndicator(Modifier.size(16.dp).testTag(CHAPTER_PROMPT_CHECKING_TAG), strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun LanguageField(label: String, value: String, tag: String, onClick: () -> Unit, modifier: Modifier) {
    OutlinedCard(onClick = onClick, modifier = modifier.testTag(tag)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
    }
}

@Composable
private fun ToLanguages(selected: String, onPick: (String) -> Unit) {
    LazyColumn(Modifier.heightIn(max = 240.dp).testTag(CHAPTER_PROMPT_TO_LIST_TAG)) {
        items(TranslationLanguages.all, key = { it.code }) { language ->
            OptionRow(
                text = language.englishName,
                selected = language.code == selected,
                tag = TO_OPTION_TAG + language.code,
                onClick = { onPick(language.code) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

/** The language the chapters' source states (primary subtag), when they all share one. */
private fun ChapterPrompt.titleSource(): String? =
    groups.flatMap { g -> g.chapters.map { it.source.language?.lowercase()?.replace('_', '-')?.substringBefore('-') } }
        .distinct()
        .singleOrNull()
        ?.ifEmpty { null }
