package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion

/** What the selection bar's translate button does for the current selection. */
enum class SelectionTranslateMode { Hidden, Translate, Cancel }

private val CancelTranslateContainer = Color(0xFF3A3524)

/**
 * Lemon 文A; becomes a close icon when every selected chapter is already running.
 * A tap calls [onClick]. Holding fills a ring around the button over the long-press timeout, then
 * calls [onLongClick]. A hold does nothing in [SelectionTranslateMode.Cancel].
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TranslateActionButton(
    mode: SelectionTranslateMode,
    count: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cancel = mode == SelectionTranslateMode.Cancel
    val container by animateColorAsState(
        if (cancel) CancelTranslateContainer else TranslateLemon,
        label = "translateContainer"
    )
    val content by animateColorAsState(
        if (cancel) TranslateLemon else TranslateLemonInk,
        label = "translateContent"
    )
    val label = when {
        cancel -> "Cancel translation"
        count > 1 -> "Translate $count chapters"
        else -> "Translate chapter"
    }
    val tooltip = if (cancel) "Cancel translation"
    else if (count == 1) "Translate 1 chapter"
    else "Translate $count chapters"

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberReducedMotion()
    val holdMillis = LocalViewConfiguration.current.longPressTimeoutMillis.toInt()
    val ringProgress by animateFloatAsState(
        targetValue = if (pressed && !cancel && !reducedMotion) 1f else 0f,
        animationSpec = if (pressed) tween(holdMillis, easing = LinearEasing) else tween(120),
        label = "translateHoldRing",
    )

    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .drawBehind {
                    if (ringProgress > 0f) {
                        // Ring sits 4dp outside the button and fills clockwise from the top
                        val stroke = 3.dp.toPx()
                        val inset = -4.dp.toPx() + stroke / 2
                        drawArc(
                            color = TranslateLemon,
                            startAngle = -90f,
                            sweepAngle = 360f * ringProgress,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - inset * 2, size.height - inset * 2),
                            style = Stroke(stroke),
                        )
                    }
                }
                .clip(CircleShape)
                .background(container)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onLongClick = if (cancel) null else onLongClick,
                    onClick = onClick,
                )
                .semantics(mergeDescendants = true) { contentDescription = label },
        ) {
            AnimatedContent(
                targetState = cancel,
                transitionSpec = {
                    // Cancel rises in from below; Translate drops back from above
                    val direction = if (targetState) 1 else -1
                    slideInVertically { direction * it } + fadeIn() togetherWith
                        slideOutVertically { -direction * it } + fadeOut()
                },
                label = "translateMode",
            ) { isCancel ->
                if (isCancel) Icon(Icons.Default.Close, null, tint = content)
                else Text("文A", color = content, fontWeight = FontWeight.Bold)
            }
        }
    }
}
