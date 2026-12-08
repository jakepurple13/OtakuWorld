package com.programmersbox.kmpuiviews.presentation.settings.security

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.lock_failure
import otakuworld.kmpuiviews.generated.resources.lock_scanning
import otakuworld.kmpuiviews.generated.resources.lock_success
import otakuworld.kmpuiviews.generated.resources.lock_tap_to_test
import otakuworld.kmpuiviews.generated.resources.lock_try_it
import otakuworld.kmpuiviews.generated.resources.lock_try_it_summary

private enum class TryState { Idle, Scanning, Success, Failure }

private val SuccessGreen = Color(0xFF1E8E3E)

/**
 * [onTest] starts the auth prompt and calls `onResult` once with the outcome.
 * A cancelled prompt counts as a failure.
 */
@Composable
fun TryLockCard(onTest: (onResult: (Boolean) -> Unit) -> Unit) {
    var state by remember { mutableStateOf(TryState.Idle) }
    val shake = remember { Animatable(0f) }

    LaunchedEffect(state) {
        if (state == TryState.Failure) {
            shake.animateTo(
                0f,
                keyframes {
                    durationMillis = 400
                    0f at 0
                    -7f at 80
                    7f at 160
                    -7f at 240
                    7f at 320
                    0f at 400
                }
            )
        } else {
            shake.snapTo(0f)
        }
    }
    LaunchedEffect(state) {
        if (state == TryState.Success || state == TryState.Failure) {
            delay(1600)
            state = TryState.Idle
        }
    }

    val container by animateColorAsState(
        when (state) {
            TryState.Success -> SuccessGreen
            TryState.Failure -> MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.secondaryContainer
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "tryContainer"
    )
    val content = when (state) {
        TryState.Success -> Color.White
        TryState.Failure -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(stringResource(Res.string.lock_try_it), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.lock_try_it_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .offset(x = shake.value.dp)
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(container)
                    .clickable(enabled = state == TryState.Idle) {
                        state = TryState.Scanning
                        onTest { ok -> state = if (ok) TryState.Success else TryState.Failure }
                    }
            ) {
                val motion = MaterialTheme.motionScheme
                AnimatedContent(
                    state,
                    transitionSpec = {
                        fadeIn(motion.defaultEffectsSpec()) togetherWith
                                fadeOut(motion.fastEffectsSpec())
                    },
                    label = "tryIcon"
                ) { s ->
                    Icon(
                        when (s) {
                            TryState.Success -> Icons.Default.Check
                            TryState.Failure -> Icons.Default.Close
                            else -> Icons.Default.Fingerprint
                        },
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(48.dp)
                    )
                }
                // The infinite transition only exists while scanning, so Idle has no running animation.
                if (state == TryState.Scanning) ScanLine(MaterialTheme.colorScheme.primary)
            }
            Text(
                stringResource(
                    when (state) {
                        TryState.Idle -> Res.string.lock_tap_to_test
                        TryState.Scanning -> Res.string.lock_scanning
                        TryState.Success -> Res.string.lock_success
                        TryState.Failure -> Res.string.lock_failure
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.height(18.dp)
            )
        }
    }
}

@Composable
private fun BoxScope.ScanLine(color: Color, modifier: Modifier = Modifier) {
    val scanProgress by rememberInfiniteTransition(label = "scan").animateFloat(
        initialValue = 0.1f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "scanLine"
    )
    Box(
        modifier
            .matchParentSize()
            .drawBehind {
                drawRect(
                    color = color,
                    topLeft = Offset(0f, size.height * scanProgress),
                    size = Size(size.width, 3.dp.toPx())
                )
            }
    )
}
