package com.programmersbox.kmpuiviews.utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// The heat map library has no iOS build.
actual val hasHeatMap: Boolean = false

@Composable
actual fun HeatMapWrapper(
    data: List<KmpHeat<Int>>,
    onHeatClick: (KmpHeat<Int>) -> Unit,
    modifier: Modifier,
) {
}
