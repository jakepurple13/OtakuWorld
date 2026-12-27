package com.programmersbox.animeworldtv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.details.PanelText
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.presentation.components.ai.Spark
import kotlinx.coroutines.delay

/** How long a model may take to begin. The shared code does nothing, and doesn't say so, when there is none anymore. */
private const val BEGIN_MILLIS = 10_000L

/** What a model wrote, with the sign that the phone has for it too. */
@Composable
internal fun AiText(text: String, modifier: Modifier = Modifier, busy: Boolean = false) = Row(
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    modifier = modifier,
) {
    Spark(spinning = busy, modifier = Modifier.padding(top = 4.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** [state], but an error when nothing has begun some time after [run] changed. */
@Composable
internal fun rememberBegun(state: AiTextState, run: Any?): AiTextState {
    var isLate by remember(run) { mutableStateOf(false) }
    val isIdle = state == AiTextState.Idle
    LaunchedEffect(run, isIdle) {
        isLate = false
        if (isIdle) {
            delay(BEGIN_MILLIS)
            isLate = true
        }
    }
    return if (isIdle && isLate) AiTextState.Error("Nothing began") else state
}

/**
 * A text that a model writes while the panel is open.
 *
 * @param onStart when it opens, and to try again
 * @param onStop when it closes, or its page goes
 */
@Composable
internal fun AiPanel(
    visible: Boolean,
    title: String,
    subtitle: String?,
    state: AiTextState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    val start by rememberUpdatedState(onStart)
    val stop by rememberUpdatedState(onStop)
    var tries by remember(visible) { mutableIntStateOf(0) }
    DisposableEffect(visible) {
        if (visible) start()
        onDispose { if (visible) stop() }
    }
    val shown = rememberBegun(state, run = visible to tries)
    TvPanelFrame(visible, title, subtitle, onDismiss) {
        // One line for all states, or a screen reader wouldn't notice that it changes. It is above the text, which can be long.
        AiText(
            text = when (shown) {
                AiTextState.Idle, AiTextState.Loading -> "Writing…"
                is AiTextState.Error -> "That didn't work this time."
                is AiTextState.Streaming, is AiTextState.Done -> "Written by AI on this TV"
            },
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            busy = shown !is AiTextState.Done && shown !is AiTextState.Error,
        )
        when (shown) {
            AiTextState.Idle, AiTextState.Loading -> Unit

            is AiTextState.Error -> {
                Spacer(Modifier.height(16.dp))
                TvButton(
                    text = "Try again",
                    icon = Icons.Default.Refresh,
                    onClick = {
                        tries++
                        start()
                    },
                )
            }

            is AiTextState.Streaming, is AiTextState.Done -> {
                val text = if (shown is AiTextState.Done) shown.text else (shown as AiTextState.Streaming).text
                Spacer(Modifier.height(12.dp))
                PanelText(text, Modifier.weight(1f), bottomPadding = TvSizes.SafeY)
            }
        }
    }
}
