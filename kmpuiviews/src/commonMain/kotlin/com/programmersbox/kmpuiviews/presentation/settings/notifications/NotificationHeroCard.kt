package com.programmersbox.kmpuiviews.presentation.settings.notifications

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeFormat
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ns_check_now
import otakuworld.kmpuiviews.generated.resources.ns_headline_off
import otakuworld.kmpuiviews.generated.resources.ns_headline_on
import otakuworld.kmpuiviews.generated.resources.ns_headline_running
import otakuworld.kmpuiviews.generated.resources.ns_next_at
import otakuworld.kmpuiviews.generated.resources.ns_next_unknown
import otakuworld.kmpuiviews.generated.resources.ns_off_sub
import otakuworld.kmpuiviews.generated.resources.ns_running_progress
import otakuworld.kmpuiviews.generated.resources.ns_stat_failed
import otakuworld.kmpuiviews.generated.resources.ns_stat_new
import otakuworld.kmpuiviews.generated.resources.ns_view_errors

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NotificationHeroCard(
    state: NotificationSettingsState,
    dateFormat: DateTimeFormat<LocalDateTime>,
    onToggle: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
    onViewErrors: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (state.checksOn) colors.surfaceContainerHigh else colors.surfaceContainer,
        MaterialTheme.motionScheme.slowEffectsSpec(),
    )
    val content by animateColorAsState(
        if (state.checksOn) colors.onSurface else colors.onSurfaceVariant,
        MaterialTheme.motionScheme.slowEffectsSpec(),
    )
    val failed = state.checksOn && (state.failedSources ?: 0) > 0

    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(28.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(18.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WigglingBell(checksOn = state.checksOn)
                Column(Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = when {
                            state.running != null -> stringResource(Res.string.ns_headline_running)
                            state.checksOn -> stringResource(Res.string.ns_headline_on, state.intervalHours.toInt())
                            else -> stringResource(Res.string.ns_headline_off)
                        },
                        transitionSpec = { rollTransition() },
                    ) { Text(it, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) }
                    Text(
                        text = heroSubline(state, dateFormat),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                Switch(checked = state.checksOn, onCheckedChange = onToggle)
            }

            AnimatedVisibility(
                visible = state.running != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                val running = state.running
                val max = running?.max
                val progress = running?.progress
                if (max != null && progress != null && max > 0) {
                    val animated by animateFloatAsState(progress.toFloat() / max)
                    LinearWavyProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Stat(
                    value = state.newCount,
                    label = stringResource(Res.string.ns_stat_new),
                    container = if (state.checksOn) colors.primaryContainer else colors.surfaceContainerHighest,
                    content = if (state.checksOn) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Stat(
                    value = state.failedSources,
                    label = stringResource(Res.string.ns_stat_failed),
                    container = if (failed) colors.errorContainer else colors.surfaceContainerHighest,
                    content = if (failed) colors.onErrorContainer else colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onCheckNow,
                    enabled = state.running == null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                    Text(stringResource(Res.string.ns_check_now), Modifier.padding(start = 8.dp))
                }
                FilledTonalButton(
                    onClick = onViewErrors,
                    enabled = state.hasReport,
                    colors = if (state.checksOn) {
                        ButtonDefaults.filledTonalButtonColors()
                    } else {
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.surfaceContainerHighest,
                            contentColor = colors.onSurfaceVariant,
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(Res.string.ns_view_errors))
                    if (state.failedSources != null) {
                        Badge(
                            containerColor = if (state.failedSources > 0) colors.error else colors.surface,
                            contentColor = if (state.failedSources > 0) colors.onError else colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp),
                        ) { Text(state.failedSources.toString()) }
                    }
                }
            }
        }
    }
}

@Composable
private fun heroSubline(state: NotificationSettingsState, dateFormat: DateTimeFormat<LocalDateTime>): String {
    val running = state.running
    return when {
        running != null && running.progress != null && running.max != null ->
            stringResource(Res.string.ns_running_progress, running.label, running.progress, running.max)
        running != null -> running.label
        !state.checksOn -> stringResource(Res.string.ns_off_sub)
        state.nextCheck != null -> stringResource(Res.string.ns_next_at, dateFormat.format(state.nextCheck))
        else -> stringResource(Res.string.ns_next_unknown)
    }
}

@Composable
private fun WigglingBell(checksOn: Boolean) {
    val rotation = remember { Animatable(0f) }
    // The bell only wiggles when checks turn on, not when the screen first shows them on.
    var previous by remember { mutableStateOf(checksOn) }
    LaunchedEffect(checksOn) {
        val turnedOn = checksOn && !previous
        previous = checksOn
        if (turnedOn) {
            rotation.animateTo(0f, keyframes {
                durationMillis = 900
                18f at 135
                -14f at 270
                9f at 405
                -5f at 540
                2f at 675
            })
        }
    }
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (checksOn) colors.primaryContainer else colors.surfaceContainerHighest,
        MaterialTheme.motionScheme.slowEffectsSpec(),
    )
    val content by animateColorAsState(
        if (checksOn) colors.onPrimaryContainer else colors.onSurfaceVariant,
        MaterialTheme.motionScheme.slowEffectsSpec(),
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .background(container, RoundedCornerShape(16.dp)),
    ) {
        Icon(
            if (checksOn) Icons.Default.Notifications else Icons.Default.NotificationsOff,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(26.dp).rotate(rotation.value),
        )
    }
}

@Composable
private fun Stat(
    value: Int?,
    label: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    val animatedContainer by animateColorAsState(container, MaterialTheme.motionScheme.slowEffectsSpec())
    val animatedContent by animateColorAsState(content, MaterialTheme.motionScheme.slowEffectsSpec())
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .background(animatedContainer, RoundedCornerShape(12.dp))
            .padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        AnimatedContent(targetState = value?.toString() ?: "–", transitionSpec = { rollTransition() }) {
            Text(it, color = animatedContent, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        Text(label, color = animatedContent, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
    }
}

private fun <S> androidx.compose.animation.AnimatedContentTransitionScope<S>.rollTransition() =
    (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
