package com.programmersbox.kmpuiviews.presentation.settings.general.blur

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt

private fun snap(value: Float, step: Float): Float {
    val snapped = (value / step).roundToInt() * step
    return (snapped * 10000f).roundToInt() / 10000f
}

@Composable
private fun rowColors() = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer)

@Composable
private fun RowLabel(label: String, badge: String?, trailing: @Composable () -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (badge != null) Badge { Text(badge) }
        Box(Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun ResetButton(label: String, visible: Boolean, onReset: () -> Unit) {
    AnimatedVisibility(visible, enter = scaleIn(spring())) {
        IconButton(
            onClick = onReset,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                Icons.Default.Refresh,
                contentDescription = "Reset $label",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BlurSliderRow(
    label: String,
    value: Float,
    default: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    format: (Float) -> String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
    badge: String? = null,
    shapes: ListItemShapes? = null,
) {
    SegmentedListItem(
        onClick = {},
        colors = rowColors(),
        shapes = shapes ?: ListItemDefaults.segmentedShapes(0, 1),
        modifier = modifier,
        supportingContent = help?.let { { Text(it) } },
        content = {
            Column {
                RowLabel(label, badge) {
                    Text(
                        format(value),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    ResetButton(label, value != default) { onValueChange(default) }
                }
                var trackWidth by remember { mutableIntStateOf(0) }
                val density = LocalDensity.current
                val fraction = ((default - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                Box(Modifier.onSizeChanged { trackWidth = it.width }) {
                    Slider(
                        value = value.coerceIn(range),
                        onValueChange = { onValueChange(snap(it, step).coerceIn(range)) },
                        valueRange = range,
                    )
                    // 10 dp thumb inset each side; dot sits under the track at the default value.
                    val inset = with(density) { 10.dp.toPx() }
                    val x = inset + (trackWidth - 2 * inset) * fraction
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .offset { androidx.compose.ui.unit.IntOffset((x - 2.dp.toPx()).roundToInt(), 0) }
                            .size(4.dp)
                            .background(MaterialTheme.colorScheme.outline, CircleShape)
                    )
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> BlurSegmentedRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    default: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
    warning: String? = null,
    badge: String? = null,
    shapes: ListItemShapes? = null,
) {
    SegmentedListItem(
        onClick = {},
        colors = rowColors(),
        shapes = shapes ?: ListItemDefaults.segmentedShapes(0, 1),
        modifier = modifier,
        supportingContent = help?.let { { Text(it) } },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RowLabel(label, badge) {
                    ResetButton(label, selected != default) { onSelect(default) }
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, (option, text) ->
                        SegmentedButton(
                            selected = option == selected,
                            onClick = { onSelect(option) },
                            shape = SegmentedButtonDefaults.itemShape(index, options.size),
                            // 3 options leave no room for the check at 360 dp
                            icon = if (options.size > 2) {
                                {}
                            } else {
                                { SegmentedButtonDefaults.Icon(option == selected) }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp),
                        ) {
                            Text(
                                text,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                AnimatedVisibility(warning != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                MaterialTheme.shapes.large
                            )
                            .padding(12.dp)
                    ) {
                        Icon(
                            Icons.Default.Info,
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            warning.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BlurSwitchRow(
    label: String,
    checked: Boolean,
    default: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes? = null,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = rowColors(),
        shapes = shapes ?: ListItemDefaults.segmentedShapes(0, 1),
        modifier = modifier,
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ResetButton(label, checked != default) { onCheckedChange(default) }
                Switch(checked = checked, onCheckedChange = null)
            }
        },
        content = { Text(label) }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MoreOptionsSection(
    expanded: Boolean,
    count: Int,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f)
    Column(modifier = modifier) {
        OutlinedButton(
            onClick = onToggle,
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (expanded) "Fewer options ($count)" else "More options ($count)",
                fontWeight = FontWeight.SemiBold
            )
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(18.dp)
                    .rotate(rotation)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = slideInVertically { -it } + expandVertically(expandFrom = Alignment.Top),
            exit = slideOutVertically { -it } + shrinkVertically(shrinkTowards = Alignment.Top),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier.padding(top = 10.dp),
                content = content
            )
        }
    }
}

@Composable
fun BlurGroupHeader(title: String, badge: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        if (badge != null) Badge { Text(badge) }
    }
}

@Composable
fun BlurNote(text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Icon(
            Icons.Default.Info,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Value labels for slider rows. Inputs are never negative. */
internal object BlurFormat {
    fun dp(value: Float) = "${value.roundToInt()} dp"
    fun dp1(value: Float) = "${oneDecimal(value)} dp"
    fun percent(value: Float) = "${(value * 100).roundToInt()}%"
    fun whole(value: Float) = value.roundToInt().toString()
    fun times(value: Float) = "${twoDecimals(value)}×"

    fun oneDecimal(value: Float): String {
        val tenths = (value * 10).roundToInt()
        return "${tenths / 10}.${tenths % 10}"
    }

    fun twoDecimals(value: Float): String {
        val hundredths = (value * 100).roundToInt()
        return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
    }
}
