package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.kmpuiviews.utils.LocalSystemDateTimeFormat
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeFormat
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.worker_timeline_ahead
import otakuworld.kmpuiviews.generated.resources.worker_timeline_description
import otakuworld.kmpuiviews.generated.resources.worker_timeline_hint
import otakuworld.kmpuiviews.generated.resources.worker_timeline_now
import kotlin.math.floor
import com.programmersbox.kmpuiviews.workers.WorkerState
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel

private const val WINDOW_BACK_HOURS = 2
private const val WINDOW_HOURS = 24
private const val GRID_STEP_HOURS = 6
private val LaneHeight = 24.dp
private val TopPad = 4.dp
private val BottomPad = 18.dp
private val LabelWidth = 86.dp

private class LaneColors(val accent: Color, val track: Color, val surface: Color)

/**
 * Today's schedule: 2 h back to 22 h ahead, one lane per live worker. A filled dot per future run,
 * a bar from start to now for running work, a dashed line to the next run for waiting work and a
 * red "now" line. Tapping a lane (label or track) reports that worker.
 */
@Composable
fun WorkerTimeline(
    lanes: List<WorkerInfoModel>,
    nowMillis: () -> Long,
    onLaneClick: (WorkerInfoModel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val muted = scheme.onSurfaceVariant
    val textMeasurer = rememberTextMeasurer()
    val timeFormat = LocalSystemDateTimeFormat.current
    val currentLanes by rememberUpdatedState(lanes)
    val currentOnClick by rememberUpdatedState(onLaneClick)
    val laneColors = lanes.map {
        LaneColors(workerAccent(it.workerKey), scheme.onSurface.copy(alpha = 0.1f), scheme.surfaceContainer)
    }
    val nowLabel = stringResource(Res.string.worker_timeline_now)
    val description = stringResource(Res.string.worker_timeline_description)

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 10.dp)
        ) {
            Row {
                Column(
                    modifier = Modifier
                        .width(LabelWidth)
                        .padding(top = TopPad)
                ) {
                    lanes.forEach { lane ->
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .height(LaneHeight)
                                .fillMaxWidth()
                                .clickable { onLaneClick(lane) }
                        ) {
                            Text(
                                lane.title,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(TopPad + LaneHeight * lanes.size + BottomPad)
                        .semantics { contentDescription = description }
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                // floor, not toInt: taps in the top pad give a negative index and hit no lane
                                val index = floor((offset.y - TopPad.toPx()) / LaneHeight.toPx()).toInt()
                                if (index >= 0) currentLanes.getOrNull(index)?.let(currentOnClick)
                            }
                        }
                ) {
                    drawTimeline(lanes, laneColors, nowMillis(), textMeasurer, timeFormat, muted, scheme.error, nowLabel)
                }
            }
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(Res.string.worker_timeline_hint), style = MaterialTheme.typography.labelSmall, color = muted)
                Text(stringResource(Res.string.worker_timeline_ahead), style = MaterialTheme.typography.labelSmall, color = muted)
            }
        }
    }
}

private fun DrawScope.drawTimeline(
    lanes: List<WorkerInfoModel>,
    colors: List<LaneColors>,
    now: Long,
    textMeasurer: TextMeasurer,
    timeFormat: DateTimeFormat<LocalDateTime>,
    muted: Color,
    nowColor: Color,
    nowLabel: String,
) {
    val start = now - WINDOW_BACK_HOURS * HOUR
    val end = start + WINDOW_HOURS * HOUR
    val right = size.width - 4.dp.toPx()
    fun x(t: Long): Float = ((t - start).toFloat() / (end - start)) * right
    val top = TopPad.toPx()
    val laneH = LaneHeight.toPx()
    val labelStyle = TextStyle(fontSize = 9.sp, color = muted)

    for (i in 0..WINDOW_HOURS step GRID_STEP_HOURS) {
        val t = start + i * HOUR
        drawLine(
            muted.copy(alpha = 0.15f),
            Offset(x(t), top),
            Offset(x(t), size.height - 16.dp.toPx()),
            strokeWidth = 1.dp.toPx()
        )
        if (i == 0) continue
        val layout = textMeasurer.measure(formatClock(t, timeFormat), labelStyle)
        val left = if (i == WINDOW_HOURS) x(t) - layout.size.width else x(t) - layout.size.width / 2f
        drawText(layout, topLeft = Offset(left, size.height - layout.size.height))
    }

    lanes.forEachIndexed { i, lane ->
        val c = colors[i]
        val y = top + i * laneH + laneH / 2
        val thick = 6.dp.toPx()
        drawLine(c.track, Offset(0f, y), Offset(right, y), thick, StrokeCap.Round)
        if (lane.state == WorkerState.Running) {
            val from = (lane.startedAtMillis ?: now).coerceAtLeast(start)
            drawLine(c.accent, Offset(x(from), y), Offset(x(now), y), thick, StrokeCap.Round)
        }
        val next = lane.nextRunAtMillis
        if (lane.state == WorkerState.Waiting && next != null && next > now) {
            val dash = 3.dp.toPx()
            drawLine(
                c.accent,
                Offset(x(now), y),
                Offset(x(next.coerceAtMost(end)), y),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))
            )
        }
        if (next != null) {
            val interval = lane.repeatIntervalMillis?.takeIf { lane.isPeriodic && it > 0 }
            var t = next
            if (interval != null && t <= start) t += ((start - t) / interval + 1) * interval
            while (t < end) {
                if (t > start) {
                    drawCircle(c.surface, radius = 6.dp.toPx(), center = Offset(x(t), y))
                    drawCircle(c.accent, radius = 4.dp.toPx(), center = Offset(x(t), y))
                }
                if (interval == null) break
                t += interval
            }
        }
    }

    drawLine(nowColor, Offset(x(now), 0f), Offset(x(now), size.height - 14.dp.toPx()), 1.5.dp.toPx())
    val nowLayout = textMeasurer.measure(nowLabel, labelStyle.copy(color = nowColor, fontWeight = FontWeight.SemiBold))
    drawText(nowLayout, topLeft = Offset(x(now) - nowLayout.size.width / 2f, size.height - nowLayout.size.height))
}
