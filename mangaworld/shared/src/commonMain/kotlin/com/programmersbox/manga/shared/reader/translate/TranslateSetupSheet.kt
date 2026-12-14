package com.programmersbox.manga.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import com.programmersbox.manga.pagetranslate.TranslatorPack
import com.programmersbox.manga.pagetranslate.packLanguageName
import com.programmersbox.manga.pagetranslate.readers.READER_FILES_MISSING
import com.programmersbox.manga.pagetranslate.reader.PageLanguages
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation
import com.programmersbox.manga.pagetranslate.reader.SetupNeed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** What has to happen before translation can turn on: languages, models, or a translator. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TranslateSetupSheet(
    translation: ReaderTranslation,
    need: SetupNeed,
    onOpenTranslationSettings: () -> Unit,
    onOpenTranslationModels: () -> Unit,
    onAddReader: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = translation::dismissSetup,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        TranslateSetupContent(
            need = need,
            translation = translation,
            onOpenTranslationSettings = onOpenTranslationSettings,
            onOpenTranslationModels = onOpenTranslationModels,
            onAddReader = onAddReader,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

@Composable
internal fun TranslateSetupContent(
    need: SetupNeed,
    translation: ReaderTranslation,
    onOpenTranslationSettings: () -> Unit,
    onOpenTranslationModels: () -> Unit,
    /** Opens Manga page translation in Settings, where readers are added. */
    onAddReader: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
    ) {
        when (need) {
            is SetupNeed.FirstRun -> LanguageStep(need, translation, onAddReader)
            is SetupNeed.Models -> ModelsStep(need.missing, translation)
            SetupNeed.NoEngine -> TranslationSettingsStep(
                title = "No translator set up",
                body = "Pick Ollama or a custom server in Translation models. Page text is sent there; images stay on this device.",
                button = "Open Translation models",
                onClick = onOpenTranslationModels,
            )

            is SetupNeed.NoReader -> {
                SheetTitle("Translate pages")
                Text(
                    if (need.filesMissing) READER_FILES_MISSING else "No reader for ${packLanguageName(need.language)}",
                    style = MaterialTheme.typography.titleSmall,
                )
                LemonButton("Add a reader", onClick = onAddReader)
            }

            SetupNeed.Language -> TranslationSettingsStep(
                title = "No language to translate to",
                body = "Pick one on the Translation page.",
                button = "Open Translation settings",
                onClick = onOpenTranslationSettings,
            )
        }
    }
}

@Composable
private fun SheetTitle(text: String) = Text(text, style = MaterialTheme.typography.titleLarge)

@Composable
private fun LabelledField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Text(value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun LemonButton(text: String, onClick: () -> Unit, enabled: Boolean = true) = Button(
    onClick = onClick,
    enabled = enabled,
    colors = ButtonDefaults.buttonColors(containerColor = Lemon, contentColor = OnLemon),
    modifier = Modifier.fillMaxWidth(),
) { Text(text) }

/**
 * Step 1: From (tap to pick: auto-detect or a built-in reader language) and To (the global
 * target, changed elsewhere). A From pick is held here and goes through
 * [ReaderTranslation.setLanguages] (remembered) only on Start/Next: dismissing the sheet saves
 * nothing, so the next toggle asks again. Each pick asks [ReaderTranslation.pickFirstRunSource]
 * to list its downloads, which arrive as a new [need] with the same From.
 */
@Composable
private fun LanguageStep(need: SetupNeed.FirstRun, translation: ReaderTranslation, onAddReader: () -> Unit) {
    var source by remember(need.source) { mutableStateOf(need.source) }
    val readers by translation.fromRows.collectAsState()
    var picking by remember { mutableStateOf(false) }
    SheetTitle("Translate pages")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("From", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedCard(
            onClick = { picking = !picking },
            modifier = Modifier.fillMaxWidth().testTag(TRANSLATE_FROM_TAG),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                Text(
                    source?.let(::languageName) ?: "Auto-detect",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
        }
        AnimatedVisibility(picking) {
            FromList(PageLanguages(source, need.target, need.target, null, true), readers, onAddReader = onAddReader) { code ->
                source = code
                picking = false
                translation.pickFirstRunSource(code)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LabelledField("To", languageName(need.target))
        Text(
            "Change in Translation models",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    // The translator's packs fill in after the sheet opens and change with From and To.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.animateContentSize()) {
        FirstRunDownloads(need.missing, need.packs)
        AnimatedVisibility(need.detectedLanguagePacks) {
            Text(
                DETECTED_LANGUAGE_PACKS_NOTE,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    LemonButton(
        if (need.missing.isEmpty()) "Start" else "Next",
        onClick = {
            if (source != need.source) translation.setLanguages(source, need.target, remember = true)
            translation.start()
        },
    )
}

/**
 * What turning on downloads, with the total: the page models (fetched on Next), then the
 * translator's [packs] (fetched on the first page). A pack without a size shows its name only.
 */
@Composable
private fun FirstRunDownloads(missing: List<ModelFile>, packs: List<TranslatorPack>) {
    if (missing.isEmpty() && packs.isEmpty()) return
    val bytes = remember(missing, packs) { missing.sumOf { it.bytes } + packs.sumOf { it.bytes ?: 0L } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Only ML Kit packs (no sizes): no total to show.
        Text(if (bytes > 0) "Downloads · ${fileSize(bytes)}" else "Downloads", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        missing.groupBy { ModelManifest.groupOf(it)?.label ?: it.name }.forEach { (label, files) ->
            key(label) { DownloadRow(label, files.sumOf { it.bytes }) }
        }
        packs.forEach { pack -> key(pack.id) { DownloadRow(pack.label, pack.bytes) } }
    }
}

@Composable
private fun DownloadRow(label: String, bytes: Long?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (bytes != null) {
            Text(fileSize(bytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Step 2: one row per missing model with its size, licence and download progress. */
@Composable
private fun ModelsStep(missing: List<ModelFile>, translation: ReaderTranslation) {
    val total = remember(missing) { fileSize(missing.sumOf { it.bytes }) }
    val progress = remember { mutableStateMapOf<String, Float>() }
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    SheetTitle("Getting page models · $total")
    ModelRows(missing, progress)
    Text(
        "Downloaded once from Hugging Face and checked before use. Pages are read on this device.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    error?.let { Text("Couldn't download $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    LemonButton(
        text = if (error != null) "Try again" else "Download · $total",
        enabled = !running,
        onClick = {
            running = true
            error = null
            scope.launch {
                translation.downloadModels().throttled().collect {
                    when (it) {
                        is ModelDownload.Progress -> progress[it.file] = it.fraction
                        is ModelDownload.Failed -> error = "${it.file}: ${it.message}"
                        // The controller turns translation on and closes this sheet itself.
                        ModelDownload.Done -> missing.forEach { file -> progress[file.name] = 1f }
                    }
                }
                running = false
            }
        },
    )
}

/**
 * One row per missing model, named as Settings names it ("Text finder"; a file outside the
 * manifest is its own row), with its size, licence and download progress ([progress] by file
 * name, 0..1, weighted by size). With [onDownload] each row starts its own download (every
 * missing file of that model): a row not started yet shows a Download button, then its bar and
 * percent. Without it every row shows its bar (the reader's sheet downloads them all from one button).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ModelRows(
    missing: List<ModelFile>,
    progress: Map<String, Float>,
    onDownload: ((ModelFile) -> Unit)? = null,
) {
    missing.groupBy { ModelManifest.groupOf(it)?.label ?: it.name }.forEach { (label, files) ->
        key(label) {
            val bytes = files.sumOf { it.bytes }
            val fraction = if (files.none { progress[it.name] != null }) null
            else (files.sumOf { (progress[it.name] ?: 0f).toDouble() * it.bytes } / bytes).toFloat()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${fileSize(bytes)} · ${files.map { it.licence }.distinct().joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (onDownload != null) {
                        AnimatedContent(fraction == null, label = "modelRow") { notStarted ->
                            if (notStarted) {
                                OutlinedButton(
                                    onClick = { files.forEach(onDownload) },
                                    modifier = Modifier.testTag(MODEL_DOWNLOAD_TAG + files.first().name),
                                ) { Text("Download") }
                            } else {
                                Text(
                                    "${((fraction ?: 0f) * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (onDownload == null || fraction != null) {
                    LinearWavyProgressIndicator(
                        progress = { fraction ?: 0f },
                        color = Lemon,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

internal const val MODEL_DOWNLOAD_TAG = "modelDownload:"

/** Under the first-run downloads with Auto-detect, when more of the translator's packs follow for the language found. */
internal const val DETECTED_LANGUAGE_PACKS_NOTE = "Language models download for the detected language."

@Composable
private fun TranslationSettingsStep(title: String, body: String, button: String, onClick: () -> Unit) {
    SheetTitle("Translate pages")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    LemonButton(button, onClick = onClick)
}

/** Progress at most once per whole percent per file, so the sheet doesn't recompose per byte. */
internal fun Flow<ModelDownload>.throttled(): Flow<ModelDownload> =
    distinctUntilChanged { old, new ->
        old is ModelDownload.Progress && new is ModelDownload.Progress &&
            old.file == new.file && (old.fraction * 100).toInt() == (new.fraction * 100).toInt()
    }.conflate()

internal fun languageName(code: String): String =
    (TranslationLanguages.byCode(code) ?: TranslationLanguages.byCode(code.substringBefore('-')))?.englishName ?: code

/** Decimal size: "10.5 MB", or "49 KB" under 0.1 MB. */
internal fun fileSize(bytes: Long): String {
    if (bytes < 100_000) return "${(bytes + 500) / 1000} KB"
    val tenths = (bytes + 50_000) / 100_000
    return "${tenths / 10}.${tenths % 10} MB"
}
