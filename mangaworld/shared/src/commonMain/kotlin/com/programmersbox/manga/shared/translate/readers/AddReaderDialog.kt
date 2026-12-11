package com.programmersbox.manga.shared.translate.readers

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.programmersbox.manga.pagetranslate.readers.LinkLookup
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher

/**
 * The desktop add flow: one dialog. Its first step takes a link, or the files dropped on (or
 * browsed into) its drop zone; the later steps are the phone's step content and buttons.
 * Enters with a scale + fade; steps slide forward, and back on Back.
 */
@Composable
fun AddReaderDialog(state: UserReadersState, vm: UserReadersViewModel, onDismiss: () -> Unit) {
    val step = state.flow ?: return
    // Survives the link lookup and Back from its file list.
    var url by remember { mutableStateOf((step as? AddStep.Link)?.url.orEmpty()) }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(300, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.width(460.dp).graphicsLayer {
                alpha = appear.value
                val scale = 0.96f + 0.04f * appear.value
                scaleX = scale
                scaleY = scale
            },
        ) {
            Column(Modifier.padding(top = 20.dp, start = 20.dp, end = 20.dp, bottom = 8.dp)) {
                Text(
                    if (step.isStart()) "Add a reader" else step.title(),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                AnimatedContent(
                    targetState = step,
                    contentKey = { it.dialogOrder() },
                    transitionSpec = {
                        val sign = if (targetState.dialogOrder() >= initialState.dialogOrder()) 1 else -1
                        (slideInHorizontally { sign * it / 5 } + fadeIn()) togetherWith (slideOutHorizontally { -sign * it / 5 } + fadeOut())
                    },
                    label = "addReaderDialogStep",
                ) { s ->
                    if (s.isStart()) {
                        StartStep(s, url, onUrl = { url = it }, onLookUp = vm::lookUp, onFiles = vm::dropFiles)
                    } else {
                        Box(Modifier.fillMaxWidth().height(380.dp)) {
                            AddReaderStepContent(s, vm, PaddingValues(vertical = 4.dp))
                        }
                    }
                }
                if (step.isStart()) {
                    StartButtons(enabled = url.isNotBlank() && !step.loading(), onCancel = onDismiss, onNext = { vm.lookUp(url) })
                } else {
                    AddReaderButtons(step, vm)
                }
            }
        }
    }
}

/** Takes dropped or browsed files: a model and dictionary import both; a model alone waits for its dictionary. */
internal fun UserReadersViewModel.dropFiles(files: List<PlatformFile>) {
    val model = files.firstOrNull { it.extension() == "onnx" }
    val dictionary = files.firstOrNull { it.extension() == "txt" || it.extension() == "json" }
    when {
        model != null && dictionary != null -> import(model, dictionary)
        model != null -> pickModelFile(model)
        dictionary != null -> pickDictionaryFile(dictionary)
    }
}

private fun PlatformFile.extension(): String = name.substringAfterLast('.', "").lowercase()

/** The link field and drop zone: before a link is looked up, while it is, or when it failed. */
private fun AddStep.isStart(): Boolean =
    this == AddStep.Choose || this is AddStep.Files || (this is AddStep.Link && (lookup == null || lookup is LinkLookup.Failed))

private fun AddStep.loading(): Boolean = this is AddStep.Link && loading

private fun AddStep.dialogOrder(): Int = if (isStart()) 0 else order()

@Composable
private fun StartStep(
    step: AddStep,
    url: String,
    onUrl: (String) -> Unit,
    onLookUp: (String) -> Unit,
    onFiles: (List<PlatformFile>) -> Unit,
) {
    val link = step as? AddStep.Link
    val loading = step.loading()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = url,
            onValueChange = onUrl,
            label = { Text("Link") },
            placeholder = { Text("Paste a Hugging Face or direct link") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { if (url.isNotBlank() && !loading) onLookUp(url) }),
            trailingIcon = { if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
            modifier = Modifier.fillMaxWidth().testTag(LINK_FIELD_TAG),
        )
        link?.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        Text(
            "or",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        // A lookup in flight would replace the files' step when it lands.
        DropZone((step as? AddStep.Files)?.model, enabled = !loading, onFiles = onFiles)
        Text(
            "The files are copied into the app. The originals stay where they are.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

/** Takes the .onnx model and its dictionary, dropped together or one at a time, or picked with Browse…. */
@Composable
private fun DropZone(model: String?, enabled: Boolean, onFiles: (List<PlatformFile>) -> Unit) {
    var hot by remember { mutableStateOf(false) }
    val browse = rememberFilePickerLauncher(type = FileKitType.File("onnx", "txt", "json"), mode = FileKitMode.Multiple()) { files ->
        if (files != null) onFiles(files)
    }
    val colors = MaterialTheme.colorScheme
    val border = if (hot) colors.primary else colors.outline
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = when {
            hot -> colors.primaryContainer
            model != null -> colors.secondaryContainer
            else -> colors.surfaceContainerHigh
        },
        modifier = Modifier
            .fillMaxWidth()
            .readerFilesDrop(onHover = { hot = it && enabled }, onFiles = { if (enabled) onFiles(it) })
            .drawBehind {
                val stroke = 2.dp.toPx()
                drawRoundRect(
                    color = border,
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))),
                )
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            if (model != null) Text(model, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                if (model == null) "Drop the .onnx model and its .txt dictionary here" else "Pick the .txt dictionary that came with the model",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = { browse.launch() }, enabled = enabled) { Text("Browse…") }
        }
    }
}

@Composable
private fun StartButtons(enabled: Boolean, onCancel: () -> Unit, onNext: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        TextButton(onClick = onCancel) { Text("Cancel") }
        Button(onClick = onNext, enabled = enabled, modifier = Modifier.testTag(STEP_PRIMARY_TAG)) { Text("Next") }
    }
}
