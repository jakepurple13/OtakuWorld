package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/** Renders and encodes off Main. */
suspend fun exportPage(
    image: ImageBitmap,
    ops: List<EditOp>,
    crop: Rect,
    format: PageImageFormat,
    textMeasurer: TextMeasurer,
    density: Density,
): ByteArray = withContext(Dispatchers.Default) {
    encodePageImage(renderEdited(image, ops, crop, textMeasurer, density), format)
}

/** Commits a pending crop draft, then returns what to render. Safe to call repeatedly. */
fun PageEditorState.prepareExport(): Pair<List<EditOp>, Rect> {
    if (tool == EditorTool.Crop) applyCrop()
    return ops.toList() to crop
}

/**
 * Post-picker step. A null [file] (picker cancelled) touches nothing and returns false.
 * Encode runs on Default, write on IO. Exceptions propagate to the caller.
 */
internal suspend fun handlePickedFile(
    file: PlatformFile?,
    format: PageImageFormat,
    encode: suspend (PageImageFormat) -> ByteArray,
    saveTo: suspend (ByteArray, PlatformFile) -> Unit,
    onSaved: (String) -> Unit,
): Boolean {
    if (file == null) return false
    val bytes = withContext(Dispatchers.Default) { encode(format) }
    withContext(Dispatchers.IO) { saveTo(bytes, file) }
    onSaved(file.name)
    return true
}
