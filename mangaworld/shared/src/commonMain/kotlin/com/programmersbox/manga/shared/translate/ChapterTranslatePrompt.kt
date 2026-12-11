package com.programmersbox.manga.shared.translate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Surface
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

/** [requests]' prompt while one is pending: a bottom sheet on phone, a dialog ([asDialog]) on desktop. */
@Composable
internal fun ChapterTranslatePromptHost(
    requests: ChapterTranslateRequests,
    asDialog: Boolean,
    onOpenTranslationSettings: () -> Unit,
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
        )
    }
}

/**
 * "Translate Chapter 22 · Downloads the chapter and translates it · Japanese → English", with
 * what is missing: no target or translator (a link to settings) or page models (Download rows).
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
                    PromptBody(prompt, progress, error, onDownload, onOpenTranslationSettings)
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
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp),
            ) {
                PromptTitle(prompt)
                PromptBody(prompt, progress, error, onDownload, onOpenTranslationSettings)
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
    val name = chapters.singleOrNull()?.name ?: "${chapters.size} chapters"
    // Lemon reads on dark surfaces only; light ones get the darker amber, as the Details ring.
    val mark = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Lemon else Color(0xFF8A6A00)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Default.Translate, contentDescription = null, tint = mark)
        Text("Translate $name", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun PromptBody(
    prompt: ChapterPrompt,
    progress: Map<String, Float>,
    error: String?,
    onDownload: (ModelFile) -> Unit,
    onOpenTranslationSettings: () -> Unit,
) {
    Text(
        "Downloads the chapter and translates it.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val pair = prompt.pair
    if (pair == null) {
        Need(
            title = "No language to translate to",
            body = "Pick one in Translation models.",
            button = "Open Translation models",
            onClick = onOpenTranslationSettings,
        )
        return
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                "${pair.source?.let(::languageName) ?: "Auto-detect"} → ${languageName(pair.target)}",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                "From this title's settings",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (!prompt.engineReady) {
        Need(
            title = "No translator set up",
            body = "Pick Ollama or a custom server on the Translation page. Page text is sent there; images stay on this device.",
            button = "Open Translation settings",
            onClick = onOpenTranslationSettings,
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
private fun Need(title: String, body: String, button: String, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    OutlinedButton(onClick = onClick) { Text(button) }
}
