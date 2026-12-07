package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.repository.WorkRun
import com.programmersbox.kmpuiviews.theme.Emerald
import com.programmersbox.kmpuiviews.theme.Sunflower
import com.programmersbox.kmpuiviews.utils.LocalSystemDateTimeFormat
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.worker_cancel
import otakuworld.kmpuiviews.generated.resources.worker_cancel_confirm_once
import otakuworld.kmpuiviews.generated.resources.worker_cancel_confirm_periodic
import otakuworld.kmpuiviews.generated.resources.worker_cancel_question
import otakuworld.kmpuiviews.generated.resources.worker_cancel_work
import otakuworld.kmpuiviews.generated.resources.worker_copy_details
import otakuworld.kmpuiviews.generated.resources.worker_filter_done
import otakuworld.kmpuiviews.generated.resources.worker_filter_failed
import otakuworld.kmpuiviews.generated.resources.worker_filter_scheduled
import otakuworld.kmpuiviews.generated.resources.worker_filter_waiting
import otakuworld.kmpuiviews.generated.resources.worker_keep
import otakuworld.kmpuiviews.generated.resources.worker_kv_id
import otakuworld.kmpuiviews.generated.resources.worker_kv_last_result
import otakuworld.kmpuiviews.generated.resources.worker_kv_next_run
import otakuworld.kmpuiviews.generated.resources.worker_kv_owner
import otakuworld.kmpuiviews.generated.resources.worker_kv_ran
import otakuworld.kmpuiviews.generated.resources.worker_kv_run_count
import otakuworld.kmpuiviews.generated.resources.worker_kv_schedule
import otakuworld.kmpuiviews.generated.resources.worker_kv_tags
import otakuworld.kmpuiviews.generated.resources.worker_kv_worker
import otakuworld.kmpuiviews.generated.resources.worker_due_now
import otakuworld.kmpuiviews.generated.resources.worker_next_at
import otakuworld.kmpuiviews.generated.resources.worker_next_run_in
import otakuworld.kmpuiviews.generated.resources.worker_ran_at
import otakuworld.kmpuiviews.generated.resources.worker_run_now
import otakuworld.kmpuiviews.generated.resources.worker_state_cancelled
import otakuworld.kmpuiviews.generated.resources.worker_state_running
import com.programmersbox.kmpuiviews.workers.WorkerState
import com.programmersbox.kmpuiviews.workers.WorkerIcon
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel

private val CardShape = RoundedCornerShape(20.dp)

/**
 * One worker in the "All work" list. Collapsed: lane bar, icon, title, one-line status, state chip,
 * chevron. Expanded: description, schedule and next/last-run chips, recent runs, details, and
 * Copy / Run now / Cancel… actions. Cancel only fires from the inline confirm row.
 */
@Composable
fun WorkerCard(
    model: WorkerInfoModel,
    nowMillis: () -> Long,
    expanded: Boolean,
    flash: Boolean,
    onToggle: () -> Unit,
    onCancel: () -> Unit,
    onRunNow: () -> Unit,
    onCopy: () -> Unit,
    onRunClick: (WorkRun) -> Unit,
    modifier: Modifier = Modifier,
    showChevron: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (expanded) scheme.surfaceContainerHigh else scheme.surfaceContainer,
        tween(200)
    )
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, tween(300))
    val flashRing = remember { Animatable(0f) }
    LaunchedEffect(flash) {
        if (flash) {
            flashRing.animateTo(1f, tween(300))
            flashRing.animateTo(0f, tween(700))
        }
    }
    var confirming by rememberSaveable(model.id) { mutableStateOf(false) }
    LaunchedEffect(expanded) { if (!expanded) confirming = false }
    val growStrip = rememberGrowOnOpen(expanded)

    Surface(
        shape = CardShape,
        color = container,
        modifier = modifier
            .fillMaxWidth()
            .border(3.dp, scheme.primary.copy(alpha = flashRing.value), CardShape)
    ) {
        Column(
            modifier = Modifier
                .animateContentSize()
                .padding(14.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClick = onToggle)
            ) {
                Box(
                    Modifier
                        .width(4.dp)
                        .height(38.dp)
                        .background(workerAccent(model.workerKey), RoundedCornerShape(4.dp))
                )
                WorkerIconBox(model.icon)
                Column(Modifier.weight(1f)) {
                    Text(model.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    StatusLine(model, nowMillis)
                }
                StateChip(model.state)
                if (showChevron) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.rotate(chevron)
                    )
                }
            }
            if (expanded) {
                if (model.description.isNotEmpty()) {
                    Text(
                        model.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                MetaChips(model, Modifier.padding(top = 10.dp))
                WorkerDetails(model, animateStrip = growStrip, onRunClick = onRunClick)
                AnimatedContent(
                    targetState = confirming,
                    transitionSpec = { (fadeIn(tween(200)) togetherWith fadeOut(tween(150))).using(SizeTransform(clip = false)) },
                ) { asking ->
                    if (asking) {
                        ConfirmPanel(
                            message = buildAnnotatedString {
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                    append(stringResource(Res.string.worker_cancel_question, model.title))
                                }
                                append(' ')
                                append(
                                    stringResource(
                                        if (model.isPeriodic) Res.string.worker_cancel_confirm_periodic
                                        else Res.string.worker_cancel_confirm_once
                                    )
                                )
                            },
                            dismissText = stringResource(Res.string.worker_keep),
                            confirmText = stringResource(Res.string.worker_cancel_work),
                            onDismiss = { confirming = false },
                            onConfirm = {
                                confirming = false
                                onCancel()
                            },
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                        ) {
                            TextButton(onClick = onCopy) { Text(stringResource(Res.string.worker_copy_details)) }
                            if (model.canRunNow && model.state == WorkerState.Scheduled) {
                                FilledTonalButton(onClick = onRunNow) { Text(stringResource(Res.string.worker_run_now)) }
                            }
                            if (model.isLive) {
                                TextButton(
                                    onClick = { confirming = true },
                                    colors = ButtonDefaults.textButtonColors(contentColor = scheme.error)
                                ) { Text(stringResource(Res.string.worker_cancel)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Own restart scope: the 1 s tick only recomposes this line, not the whole card. */
@Composable
private fun StatusLine(model: WorkerInfoModel, nowMillis: () -> Long) {
    Text(
        statusLine(model, nowMillis()),
        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

@Composable
private fun statusLine(model: WorkerInfoModel, now: Long): String {
    val next = model.nextRunAtMillis
    val nextText = next?.let {
        // Overdue work waits for the OS to start it; a "0m 00s" countdown would look stuck
        if (it <= now) stringResource(Res.string.worker_due_now)
        else stringResource(Res.string.worker_next_run_in, formatDuration(it - now))
    }
    return when (model.state) {
        WorkerState.Scheduled -> nextText ?: scheduleText(model)
        WorkerState.Waiting -> model.waitingReason ?: nextText ?: stateLabel(model.state)
        WorkerState.Running -> stateLabel(model.state)
        WorkerState.Succeeded, WorkerState.Failed, WorkerState.Cancelled ->
            model.lastResultMessage ?: model.history.lastOrNull()?.message ?: stateLabel(model.state)
    }
}

private fun WorkerInfoModel.lastEndedAt(): Long? = history.mapNotNull { it.endedAtMillis }.maxOrNull()

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetaChips(model: WorkerInfoModel, modifier: Modifier = Modifier) {
    val timeFormat = LocalSystemDateTimeFormat.current
    val whenText = if (model.isLive) {
        model.nextRunAtMillis?.let { stringResource(Res.string.worker_next_at, formatClock(it, timeFormat)) }
    } else {
        model.lastEndedAt()?.let { stringResource(Res.string.worker_ran_at, formatClock(it, timeFormat)) }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
    ) {
        MetaChip(scheduleText(model))
        whenText?.let { MetaChip(it) }
    }
}

@Composable
private fun MetaChip(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface, CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** Recent runs strip plus the key/value list; shared by expanded cards and the hero's Details. */
@Composable
internal fun WorkerDetails(
    model: WorkerInfoModel,
    animateStrip: Boolean,
    onRunClick: (WorkRun) -> Unit,
    modifier: Modifier = Modifier,
) {
    val timeFormat = LocalSystemDateTimeFormat.current
    Column(modifier) {
        if (model.history.isNotEmpty()) {
            RecentRunsStrip(
                runs = model.history,
                animate = animateStrip,
                onRunClick = onRunClick,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        val rows = buildList {
            add(stringResource(Res.string.worker_kv_schedule) to scheduleText(model))
            if (model.isLive) {
                model.nextRunAtMillis?.let { add(stringResource(Res.string.worker_kv_next_run) to formatDateTime(it, timeFormat)) }
            } else {
                model.lastEndedAt()?.let { add(stringResource(Res.string.worker_kv_ran) to formatDateTime(it, timeFormat)) }
            }
            add(stringResource(Res.string.worker_kv_worker) to model.workerKey)
            add(stringResource(Res.string.worker_kv_id) to model.id)
            if (model.tags.isNotEmpty()) add(stringResource(Res.string.worker_kv_tags) to model.tags.joinToString(", "))
            model.progress.forEach { (k, v) -> add(k to v.toString()) }
            model.owner?.let { add(stringResource(Res.string.worker_kv_owner) to it) }
            model.runCount?.let { add(stringResource(Res.string.worker_kv_run_count) to it.toString()) }
            model.lastResultMessage?.let { add(stringResource(Res.string.worker_kv_last_result) to it) }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 12.dp)
        ) {
            rows.forEach { (key, value) ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        key,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                    Text(
                        value,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Error-tinted inline confirm used by card Cancel and hero Stop. */
@Composable
internal fun ConfirmPanel(
    message: AnnotatedString,
    dismissText: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .background(scheme.error.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(message, style = MaterialTheme.typography.bodySmall)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            modifier = Modifier.fillMaxWidth()
        ) {
            TextButton(onClick = onDismiss) { Text(dismissText) }
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError)
            ) { Text(confirmText) }
        }
    }
}

@Composable
internal fun WorkerIconBox(icon: WorkerIcon, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(38.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp))
    ) {
        Icon(icon.imageVector(), contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun stateLabel(state: WorkerState): String = stringResource(
    when (state) {
        WorkerState.Running -> Res.string.worker_state_running
        WorkerState.Scheduled -> Res.string.worker_filter_scheduled
        WorkerState.Waiting -> Res.string.worker_filter_waiting
        WorkerState.Succeeded -> Res.string.worker_filter_done
        WorkerState.Failed -> Res.string.worker_filter_failed
        WorkerState.Cancelled -> Res.string.worker_state_cancelled
    }
)

/** Tinted pill with a dot; the Running dot pulses. */
@Composable
internal fun StateChip(state: WorkerState, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tint = when (state) {
        WorkerState.Running -> scheme.primary
        WorkerState.Scheduled -> scheme.onSurfaceVariant
        WorkerState.Waiting -> Sunflower
        WorkerState.Succeeded -> Emerald
        WorkerState.Failed, WorkerState.Cancelled -> scheme.error
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(tint.copy(alpha = 0.18f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        if (state == WorkerState.Running) PulsingDot(tint) else Box(Modifier.size(7.dp).background(tint, CircleShape))
        Text(
            stateLabel(state),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (state == WorkerState.Scheduled) scheme.onSurfaceVariant else tint,
        )
    }
}

@Composable
private fun PulsingDot(color: Color) {
    val pulse by rememberInfiniteTransition().animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse)
    )
    Box(
        Modifier
            .size(7.dp)
            .graphicsLayer {
                val scale = 1f + 0.7f * pulse
                scaleX = scale
                scaleY = scale
                alpha = 1f - 0.65f * pulse
            }
            .background(color, CircleShape)
    )
}
