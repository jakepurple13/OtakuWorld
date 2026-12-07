package com.programmersbox.kmpuiviews.presentation.components.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.translation_cancel
import kotlin.math.roundToLong

/** One decimal for MB, two for GB (decimal units), prefixed "about " when [estimate]. */
fun formatModelSize(bytes: Long, estimate: Boolean = false): String {
    val tenthsOfMb = (bytes / 100_000.0).roundToLong()
    val text = if (tenthsOfMb >= 10_000) {
        val hundredthsOfGb = (bytes / 10_000_000.0).roundToLong()
        "${hundredthsOfGb / 100}.${(hundredthsOfGb % 100).toString().padStart(2, '0')} GB"
    } else {
        "${tenthsOfMb / 10}.${tenthsOfMb % 10} MB"
    }
    return if (estimate) "about $text" else text
}

/** Corner shape for row [index] of [count] in a grouped list: big outer corners, small inner ones. */
fun groupShape(index: Int, count: Int): Shape {
    val big = 20.dp
    val small = 6.dp
    val top = if (index == 0) big else small
    val bottom = if (index == count - 1) big else small
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun SmallChip(text: String, container: Color, content: Color) {
    Surface(shape = RoundedCornerShape(6.dp), color = container, contentColor = content) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier,
    )
}

@Composable
fun ConfirmActions(confirmText: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        modifier = Modifier.fillMaxWidth(),
    ) {
        TextButton(
            onClick = onCancel,
            colors = ButtonDefaults.textButtonColors(contentColor = colors.onErrorContainer),
        ) { Text(stringResource(Res.string.translation_cancel)) }
        Button(
            onClick = onConfirm,
            colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
        ) { Text(confirmText) }
    }
}
