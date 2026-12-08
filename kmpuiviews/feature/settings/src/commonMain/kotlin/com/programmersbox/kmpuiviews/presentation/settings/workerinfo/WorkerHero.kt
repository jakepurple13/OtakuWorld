package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.kmpuiviews.repository.WorkRun
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.worker_details
import otakuworld.kmpuiviews.generated.resources.worker_keep_running
import otakuworld.kmpuiviews.generated.resources.worker_next_due_now
import otakuworld.kmpuiviews.generated.resources.worker_next_in
import otakuworld.kmpuiviews.generated.resources.worker_nothing_running
import otakuworld.kmpuiviews.generated.resources.worker_run_now
import otakuworld.kmpuiviews.generated.resources.worker_started_ago
import otakuworld.kmpuiviews.generated.resources.worker_stop
import otakuworld.kmpuiviews.generated.resources.worker_stop_confirm_once
import otakuworld.kmpuiviews.generated.resources.worker_stop_confirm_periodic
import otakuworld.kmpuiviews.generated.resources.worker_stop_confirm_run_now
import otakuworld.kmpuiviews.generated.resources.worker_stop_options
import kotlin.math.roundToInt
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel

private val HeroShape = RoundedCornerShape(24.dp)

/**
 * One running worker: title, progress label, elapsed time, big animated count with a wavy bar
 * (indeterminate without progress). ⋮ opens an inline stop confirm; Details expands the same
 * block an expanded card shows. [onStop] only fires from the confirm row.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WorkerHero(
    model: WorkerInfoModel,
    nowMillis: () -> Long,
    expanded: Boolean,
    onToggleDetails: () -> Unit,
    onStop: () -> Unit,
    onRunClick: (WorkRun) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var confirming by rememberSaveable(model.id) { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, tween(300))
    val growStrip = rememberGrowOnOpen(expanded)
    val progress = model.workerProgress

    Surface(
        shape = HeroShape,
        color = scheme.primaryContainer,
        contentColor = scheme.onPrimaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .animateContentSize()
                .padding(16.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WorkerIconBox(model.icon)
                Column(Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(model.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (model.isRunNow) RunNowTag()
                    }
                    HeroSubtitle(progress?.label, model.startedAtMillis, nowMillis)
                }
                IconButton(onClick = { confirming = !confirming }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(Res.string.worker_stop_options))
                }
            }

            if (progress != null && progress.max > 0) {
                val fraction = (progress.current.toFloat() / progress.max).coerceIn(0f, 1f)
                val animated by animateFloatAsState(fraction, tween(500))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        AnimatedContent(
                            targetState = progress.current,
                            transitionSpec = {
                                (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                            },
                        ) { count ->
                            Text(
                                count.toString(),
                                fontSize = 32.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        Text(
                            " / ${progress.max}",
                            fontSize = 16.sp,
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                    Text(
                        "${(fraction * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceVariant,
                    )
                }
                LinearWavyProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            AnimatedVisibility(
                visible = confirming,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                ConfirmPanel(
                    message = AnnotatedString(
                        stringResource(
                            when {
                                model.isRunNow -> Res.string.worker_stop_confirm_run_now
                                model.isPeriodic -> Res.string.worker_stop_confirm_periodic
                                else -> Res.string.worker_stop_confirm_once
                            }
                        )
                    ),
                    dismissText = stringResource(Res.string.worker_keep_running),
                    confirmText = stringResource(Res.string.worker_stop),
                    onDismiss = { confirming = false },
                    onConfirm = {
                        confirming = false
                        onStop()
                    },
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    if (model.description.isNotEmpty()) {
                        Text(model.description, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                    WorkerDetails(model, animateStrip = growStrip, onRunClick = onRunClick)
                }
            }

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(scheduleText(model), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                TextButton(onClick = onToggleDetails) {
                    Text(stringResource(Res.string.worker_details))
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.rotate(chevron)
                    )
                }
            }
        }
    }
}

@Composable
private fun RunNowTag() {
    Text(
        stringResource(Res.string.worker_run_now),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** "<source> · started 4m 05s ago"; own restart scope so the 1 s tick only recomposes this line. */
@Composable
private fun HeroSubtitle(label: String?, startedAtMillis: Long?, nowMillis: () -> Long) {
    val subtitle = listOfNotNull(
        label,
        startedAtMillis?.let { stringResource(Res.string.worker_started_ago, formatDuration(nowMillis() - it)) }
    ).joinToString(" · ")
    if (subtitle.isNotEmpty()) {
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One-line hero when nothing runs: "Nothing running · next: <title> in <countdown>". */
@Composable
fun IdleHero(
    nextUp: WorkerInfoModel?,
    nowMillis: () -> Long,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = HeroShape,
        color = scheme.surfaceContainer,
        contentColor = scheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = scheme.surfaceContainerHighest,
            ) {
                Icon(Icons.Default.Bedtime, contentDescription = null, modifier = Modifier.padding(9.dp))
            }
            IdleText(nextUp, nowMillis)
        }
    }
}

/** Own restart scope so the 1 s countdown tick only recomposes this text. */
@Composable
private fun IdleText(nextUp: WorkerInfoModel?, nowMillis: () -> Long) {
    val scheme = MaterialTheme.colorScheme
    val nothing = stringResource(Res.string.worker_nothing_running)
    val nextAt = nextUp?.nextRunAtMillis
    val now = nowMillis()
    val next = when {
        nextUp == null || nextAt == null -> null
        nextAt <= now -> stringResource(Res.string.worker_next_due_now, nextUp.title)
        else -> stringResource(Res.string.worker_next_in, nextUp.title, formatDuration(nextAt - now))
    }
    Text(
        buildAnnotatedString {
            append(nothing)
            if (next != null && nextUp != null) {
                append(" · ")
                val titleAt = next.indexOf(nextUp.title)
                if (titleAt < 0) {
                    append(next)
                } else {
                    append(next.substring(0, titleAt))
                    withStyle(SpanStyle(color = scheme.onSurface, fontWeight = FontWeight.SemiBold)) {
                        append(nextUp.title)
                    }
                    append(next.substring(titleAt + nextUp.title.length))
                }
            }
        },
        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
    )
}
