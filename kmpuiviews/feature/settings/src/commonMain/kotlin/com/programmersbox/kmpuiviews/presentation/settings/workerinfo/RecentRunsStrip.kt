package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.repository.WorkRun
import com.programmersbox.kmpuiviews.repository.WorkRunResult
import com.programmersbox.kmpuiviews.theme.Emerald
import com.programmersbox.kmpuiviews.theme.Sunflower
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.worker_latest
import otakuworld.kmpuiviews.generated.resources.worker_older
import otakuworld.kmpuiviews.generated.resources.worker_recent_runs
import otakuworld.kmpuiviews.generated.resources.worker_result_failed
import otakuworld.kmpuiviews.generated.resources.worker_result_stopped
import otakuworld.kmpuiviews.generated.resources.worker_result_succeeded
import otakuworld.kmpuiviews.generated.resources.worker_run_bar
import otakuworld.kmpuiviews.generated.resources.worker_state_running
import otakuworld.kmpuiviews.generated.resources.worker_succeeded_count

private val GrowEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private const val GROW_MILLIS = 400
private const val STAGGER_MILLIS = 30L
private const val MAX_BARS = 20

// Long enough for the last of 20 staggered bars to finish growing, plus a margin
private const val GROW_WINDOW_MILLIS = STAGGER_MILLIS * (MAX_BARS - 1) + GROW_MILLIS + 200L
private val BarShape = RoundedCornerShape(3.dp)

/**
 * Bars oldest to newest, newest outlined. Succeeded 100% green, Failed 62% red, Stopped 40% amber,
 * a still-open run full height in primary. Bars grow in (30 ms stagger) only while [animate] is true.
 */
@Composable
fun RecentRunsStrip(
    runs: List<WorkRun>,
    animate: Boolean,
    onRunClick: (WorkRun) -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                stringResource(Res.string.worker_recent_runs).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = muted,
            )
            Text(
                stringResource(
                    Res.string.worker_succeeded_count,
                    runs.count { it.result == WorkRunResult.Succeeded },
                    runs.size
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = muted,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            runs.forEachIndexed { index, run ->
                key(run.workId, run.startedAtMillis) {
                    RunBar(
                        run = run,
                        index = index,
                        total = runs.size,
                        newest = index == runs.lastIndex,
                        animate = animate,
                        onClick = { onRunClick(run) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(Res.string.worker_older), style = MaterialTheme.typography.labelSmall, color = muted)
            Text(stringResource(Res.string.worker_latest), style = MaterialTheme.typography.labelSmall, color = muted)
        }
    }
}

@Composable
private fun RunBar(
    run: WorkRun,
    index: Int,
    total: Int,
    newest: Boolean,
    animate: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) {
        if (animate) {
            scale.snapTo(0f)
            delay(index * STAGGER_MILLIS)
            scale.animateTo(1f, tween(GROW_MILLIS, easing = GrowEasing))
        } else {
            // The grow can be cut off mid-way when animate turns false; never leave a bar short
            scale.snapTo(1f)
        }
    }
    val label = run.resultLabel()
    val description = stringResource(Res.string.worker_run_bar, index + 1, total, label)
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .widthIn(min = 6.dp)
            .fillMaxHeight()
            .clip(BarShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(run.result.heightFraction())
                .graphicsLayer {
                    scaleY = scale.value
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
                .then(
                    if (newest) Modifier.border(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant, BarShape)
                    else Modifier
                )
                .background(run.result.barColor(), BarShape)
        )
    }
}

private fun WorkRunResult?.heightFraction(): Float = when (this) {
    WorkRunResult.Succeeded, null -> 1f
    WorkRunResult.Failed -> 0.62f
    WorkRunResult.Stopped -> 0.4f
}

@Composable
internal fun WorkRunResult?.barColor(): Color = when (this) {
    WorkRunResult.Succeeded -> Emerald
    WorkRunResult.Failed -> MaterialTheme.colorScheme.error
    WorkRunResult.Stopped -> Sunflower
    null -> MaterialTheme.colorScheme.primary
}

@Composable
internal fun WorkRun.resultLabel(): String = when (result) {
    WorkRunResult.Succeeded -> stringResource(Res.string.worker_result_succeeded)
    WorkRunResult.Failed -> stringResource(Res.string.worker_result_failed)
    WorkRunResult.Stopped -> stringResource(Res.string.worker_result_stopped)
    null -> stringResource(Res.string.worker_state_running)
}

/**
 * True only for about a second after [expanded] flips to true, and never on the first composition,
 * so the strip grows in when a card opens but not when an already open card scrolls back into view.
 */
@Composable
internal fun rememberGrowOnOpen(expanded: Boolean): Boolean {
    val firstComposition = remember { booleanArrayOf(true) }
    val openedNow = remember(expanded) {
        val first = firstComposition[0]
        firstComposition[0] = false
        expanded && !first
    }
    var expired by remember(expanded) { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        delay(GROW_WINDOW_MILLIS)
        expired = true
    }
    return openedNow && !expired
}
