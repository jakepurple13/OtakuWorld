package com.programmersbox.animeworldtv.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.BreakIterator

private val CodeSize = 230.dp

/** The white border that scanners need. With it the code is as wide as the panel's content. */
private val CodeBorder = 19.dp

private const val QR_CHARACTERS = 1_200

/**
 * What a code of [LONG_VERSION] holds: [QR_CHARACTERS] letters, or fewer characters of most other scripts. Codes go up to
 * 2,953 bytes, but with modules that are hard to read for a camera.
 */
private const val QR_BYTES = 1_465

/**
 * Has 125 modules in a row, of 1.8 dp each. All texts of more than [SHORT_BYTES] get this one: some of the versions between
 * have bigger modules, but the reader in the tests, zxing, misses them in most pictures.
 */
private const val LONG_VERSION = 27

/** What version 21 holds. */
private const val SHORT_BYTES = 929

private const val DONE = "done"

/**
 * One code, and how to scan it.
 *
 * @param label what it is called next to others
 * @param text what it holds. A text that [fitsInQr].
 * @param address shown below the code, for whoever would rather type it
 */
class QrChoice(val label: String, val hint: String, val text: String, val address: String? = null)

private class QrPanelState {
    var selected by mutableIntStateOf(0)
    val memory = TvFocusMemory(null)
}

private sealed interface QrCode {
    data object InTheMaking : QrCode
    data object Failed : QrCode
    class Ready(val image: ImageBitmap) : QrCode
}

/** One code, or a choice of codes above it. Done has the focus. See [TvPanelFrame] for how it opens and closes. */
@Composable
fun TvQrPanel(visible: Boolean, title: String, choices: List<QrChoice>, onDismiss: () -> Unit) {
    // Both stay while it slides away, when the caller's are often gone
    val shown = rememberWhile(visible, choices)
    val state = rememberWhile(visible, remember(visible) { QrPanelState() })
    val selected = state.selected.coerceIn(0, shown.lastIndex.coerceAtLeast(0))

    TvPanelFrame(visible, title, subtitle = shown.getOrNull(selected)?.hint, onDismiss = onDismiss) {
        // All of them at once, so that another choice shows without a wait
        val codes = shown.map { key(it.text) { rememberQrCode(it.text) } }
        val chips = remember(shown) { shown.indices.map { "choice:$it" }.takeIf { it.size > 1 }.orEmpty() }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (chips.isNotEmpty()) Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    // Passing over another one would choose it
                    .focusProperties { onEnter = { state.memory.moveTo(chips[selected]) } }
                    .focusGroup(),
            ) {
                shown.forEachIndexed { index, choice ->
                    TvChip(
                        text = choice.label,
                        selected = index == selected,
                        onClick = { state.selected = index },
                        modifier = Modifier
                            .onFocusChanged { if (it.isFocused) state.selected = index }
                            .focusMemory(state.memory, chips[index]),
                    )
                }
            }
            CodeBox(codes.getOrNull(selected))
            shown.getOrNull(selected)?.address?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            TvButton("Done", onDismiss, Modifier.focusMemory(state.memory, DONE))
        }
        RestoreFocus(state.memory, keys = remember(chips) { chips + DONE }, first = DONE)
    }
}

/** As big without a code as with one. [code] is null when there is nothing to make one of. */
@Composable
private fun CodeBox(code: QrCode?) = Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
        .background(if (code is QrCode.Ready) Color.White else Color.White.copy(alpha = .07f), RoundedCornerShape(12.dp))
        .padding(CodeBorder)
        .size(CodeSize),
) {
    when (code) {
        is QrCode.Ready -> Image(
            bitmap = code.image,
            contentDescription = "QR code",
            // Sharp edges
            filterQuality = FilterQuality.None,
            modifier = Modifier.size(CodeSize),
        )

        QrCode.InTheMaking -> Unit
        QrCode.Failed, null -> Text(
            if (code == null) "This is too long for a code" else "This code couldn't be made",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun rememberQrCode(text: String): QrCode {
    val code by produceState<QrCode>(QrCode.InTheMaking, text) {
        value = withContext(Dispatchers.Default) {
            try {
                QrCode.Ready(qrImage(text))
            } catch (_: Exception) {
                // Not logged, because the message can have the text in it
                QrCode.Failed
            }
        }
    }
    return code
}

/** With one pixel for each module. */
private fun qrImage(text: String): ImageBitmap {
    val bytes = text.encodeToByteArray()
    val modules = Encoder.encode(
        // One character for each byte of the UTF-8, which is what zxing writes by default. With UTF-8 as its charset, it
        // would add an ECI header, and ML Kit, which the scanner of the phone uses, doesn't read codes with one.
        String(bytes, Charsets.ISO_8859_1),
        ErrorCorrectionLevel.L,
        if (bytes.size > SHORT_BYTES) mapOf(EncodeHintType.QR_VERSION to LONG_VERSION) else emptyMap(),
    ).matrix
    val size = modules.width
    val pixels = IntArray(size * size) { if (modules[it % size, it / size] == 1.toByte()) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}

internal fun fitsInQr(text: String) = text.length <= QR_CHARACTERS && text.encodeToByteArray().size <= QR_BYTES

/** At most 1,200 characters, or fewer when they take more than a byte each. Ends with "…" if it was cut. */
fun cutForQr(text: String): String {
    if (fitsInQr(text)) return text
    val end = "…"
    val bytesLeft = QR_BYTES - end.encodeToByteArray().size
    var length = 0
    var bytes = 0
    while (length < text.length) {
        val codePoint = text.codePointAt(length)
        bytes += when {
            codePoint < 0x80 -> 1
            codePoint < 0x800 -> 2
            codePoint < 0x10000 -> 3
            else -> 4
        }
        val next = length + Character.charCount(codePoint)
        if (bytes > bytesLeft || next > QR_CHARACTERS - end.length) break
        length = next
    }
    // An emoji can be many code points
    val characters = BreakIterator.getCharacterInstance().apply { setText(text) }
    val whole = if (characters.isBoundary(length)) length else characters.preceding(length)
    return text.take(whole) + end
}

/** The code of a [text] for any camera, which holds [cut]. Says so if that isn't all of it. */
internal fun textForPhone(label: String, text: String, cut: String) = QrChoice(
    label = label,
    hint = if (cut == text) "Scan with any camera" else "Scan with any camera. The end is cut off.",
    text = cut,
)
