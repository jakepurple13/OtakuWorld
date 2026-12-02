package com.programmersbox.kmpuiviews.presentation.settings.notifications

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ns_check_less_often
import otakuworld.kmpuiviews.generated.resources.ns_check_more_often
import otakuworld.kmpuiviews.generated.resources.ns_checks_per_day
import otakuworld.kmpuiviews.generated.resources.ns_every_hours
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Angle in degrees for an hour of the day, 0 h at the top, clockwise. */
private fun hourAngle(hour: Float): Float = hour / 24f * 360f - 90f

@Composable
fun CheckDial(
    intervalHours: Long,
    firstHour: Float,
    running: CheckProgress?,
    onStep: (up: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val hours = dialHours(firstHour, intervalHours)
    val perDay = checksPerDay(intervalHours)
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)

    val sweepTarget = running
        ?.let { r -> if (r.progress != null && r.max != null && r.max > 0) r.progress.toFloat() / r.max else 0f }
        ?.let { it * intervalHours / 24f * 360f }
        ?: 0f
    val sweep by animateFloatAsState(sweepTarget, MaterialTheme.motionScheme.slowSpatialSpec())

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth().padding(12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.widthIn(max = 250.dp).fillMaxWidth().aspectRatio(1f),
        ) {
            // New interval → new dot set; each dot pops in after the previous one.
            key(intervalHours) {
                val scales = remember { List(hours.size) { Animatable(0f) } }
                LaunchedEffect(Unit) {
                    scales.forEachIndexed { i, a ->
                        launch {
                            delay(40L * i)
                            a.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                        }
                    }
                }
                Canvas(Modifier.fillMaxSize()) {
                    val ring = size.minDimension * 0.4f
                    val stroke = size.minDimension * 0.05f
                    val center = Offset(size.width / 2, size.height / 2)
                    fun point(hour: Float, r: Float): Offset {
                        val a = hourAngle(hour) * PI.toFloat() / 180f
                        return Offset(center.x + r * cos(a), center.y + r * sin(a))
                    }

                    drawCircle(colors.outlineVariant, ring, center, style = Stroke(stroke))
                    if (sweep > 0f) {
                        drawArc(
                            color = colors.primary,
                            startAngle = hourAngle(firstHour),
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = Offset(center.x - ring, center.y - ring),
                            size = Size(ring * 2, ring * 2),
                            style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                    }
                    listOf(0, 6, 12, 18).forEach { h ->
                        val layout = textMeasurer.measure(if (h == 0) "24" else h.toString(), labelStyle)
                        val p = point(h.toFloat(), ring * 0.72f)
                        drawText(layout, topLeft = Offset(p.x - layout.size.width / 2, p.y - layout.size.height / 2))
                    }
                    hours.forEachIndexed { i, hour ->
                        val scale = scales.getOrNull(i)?.value ?: 1f
                        val big = i == 0
                        val r = (if (big) stroke * 0.8f else stroke * 0.6f) * scale
                        val p = point(hour, ring)
                        drawCircle(if (big) colors.primary else colors.surfaceContainer, r, p)
                        drawCircle(colors.primary, r, p, style = Stroke(stroke * 0.3f * scale))
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(perDay.toString(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    pluralStringResource(Res.plurals.ns_checks_per_day, perDay),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FilledTonalIconButton(onClick = { onStep(false) }, enabled = intervalHours > IntervalSteps.first()) {
                Icon(Icons.Default.Remove, stringResource(Res.string.ns_check_more_often))
            }
            Text(
                pluralStringResource(Res.plurals.ns_every_hours, intervalHours.toInt(), intervalHours.toInt()),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.widthIn(min = 110.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            FilledTonalIconButton(onClick = { onStep(true) }, enabled = intervalHours < IntervalSteps.last()) {
                Icon(Icons.Default.Add, stringResource(Res.string.ns_check_less_often))
            }
        }
    }
}
