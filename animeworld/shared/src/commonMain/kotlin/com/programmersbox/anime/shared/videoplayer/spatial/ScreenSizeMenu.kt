package com.programmersbox.anime.shared.videoplayer.spatial

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** For a [SpatialMenu], which is about as wide as the upscaling menu that this looks like. */
@Composable
internal fun ScreenSizeMenu(size: ScreenSize, onSizeChange: (ScreenSize) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(16.dp),
    ) {
        Text("Screen size", style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ScreenSize.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == size,
                    onClick = { onSizeChange(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, ScreenSize.entries.size),
                ) { Text(option.name, maxLines = 1) }
            }
        }
    }
}
