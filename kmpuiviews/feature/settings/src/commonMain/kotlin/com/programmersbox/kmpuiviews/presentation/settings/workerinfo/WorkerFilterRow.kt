package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.worker_filter_all
import otakuworld.kmpuiviews.generated.resources.worker_filter_done
import otakuworld.kmpuiviews.generated.resources.worker_filter_failed
import otakuworld.kmpuiviews.generated.resources.worker_filter_scheduled
import otakuworld.kmpuiviews.generated.resources.worker_filter_waiting

internal val WorkerFilter.label: StringResource
    get() = when (this) {
        WorkerFilter.All -> Res.string.worker_filter_all
        WorkerFilter.Scheduled -> Res.string.worker_filter_scheduled
        WorkerFilter.Waiting -> Res.string.worker_filter_waiting
        WorkerFilter.Done -> Res.string.worker_filter_done
        WorkerFilter.Failed -> Res.string.worker_filter_failed
    }

/** All / Scheduled / Waiting / Done / Failed chips with counts; the Failed count is red above zero. */
@Composable
fun WorkerFilterRow(
    selected: WorkerFilter,
    counts: Map<WorkerFilter, Int>,
    onSelect: (WorkerFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
    ) {
        items(WorkerFilter.entries, key = { it.name }) { filter ->
            val isSelected = filter == selected
            val count = counts[filter] ?: 0
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(filter) },
                leadingIcon = if (isSelected) {
                    { Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                } else null,
                label = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(filter.label))
                        Text(
                            count.toString(),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = if (filter == WorkerFilter.Failed && count > 0) {
                                MaterialTheme.colorScheme.error
                            } else {
                                Color.Unspecified
                            },
                        )
                    }
                },
                modifier = Modifier.animateItem()
            )
        }
    }
}
