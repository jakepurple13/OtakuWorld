package com.programmersbox.kmpuiviews.utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.datetime.LocalDate

data class KmpHeat<T>(
    val date: LocalDate,
    val value: Double,
    val data: T,
)

/** False where [HeatMapWrapper] draws nothing, so its section can be left out. */
expect val hasHeatMap: Boolean

@Composable
expect fun HeatMapWrapper(
    data: List<KmpHeat<Int>>,
    onHeatClick: (KmpHeat<Int>) -> Unit,
    modifier: Modifier = Modifier,
)
