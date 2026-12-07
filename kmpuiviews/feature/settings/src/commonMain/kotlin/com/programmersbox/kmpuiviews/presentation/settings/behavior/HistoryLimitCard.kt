package com.programmersbox.kmpuiviews.presentation.settings.behavior

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.asState
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.history_default_label
import otakuworld.kmpuiviews.generated.resources.history_items_kept
import otakuworld.kmpuiviews.generated.resources.history_max_label
import otakuworld.kmpuiviews.generated.resources.history_no_limit

internal fun historyLabel(value: Int): String = if (value == -1) "∞" else value.toString()

@Composable
fun HistoryLimitCard(dataStoreHandling: DataStoreHandling) {
    var historySave by dataStoreHandling.historySave.asState()
    // Only persist when the drag ends, not on every frame.
    var sliderValue by remember(historySave) { mutableFloatStateOf(historySave.toFloat()) }

    ElevatedCard(Modifier.padding(horizontal = 16.dp)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    historyLabel(sliderValue.toInt()),
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(Res.string.history_items_kept),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { historySave = sliderValue.toInt() },
                valueRange = -1f..100f,
                steps = 100,
            )
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                val style = MaterialTheme.typography.labelSmall
                val color = MaterialTheme.colorScheme.onSurfaceVariant
                Text(stringResource(Res.string.history_no_limit), style = style, color = color)
                Text(stringResource(Res.string.history_default_label), style = style, color = color)
                Text(stringResource(Res.string.history_max_label), style = style, color = color)
            }
        }
    }
}
