package com.programmersbox.anime.shared.videoplayer.upscaling

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val PanelWidth = 320.dp
private val DismissClickWindow = 300.milliseconds

/**
 * Sparkle icon button that toggles an upscaling popover anchored to it. Renders nothing when
 * [support] is [UpscalingSupport.None]. The popover is right-aligned to the button and drops
 * below it ([popoverBelow]) or opens above it.
 */
@Composable
fun UpscalingButton(
    mode: Upscaling,
    support: UpscalingSupport,
    isPhone: Boolean,
    onModeChange: (Upscaling) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    popoverBelow: Boolean = true,
) {
    if (support == UpscalingSupport.None) return

    val visibleState = remember { MutableTransitionState(false) }
    var origin by remember { mutableStateOf(TransformOrigin(1f, 0f)) }
    val positionProvider = remember(popoverBelow) {
        AnchoredPositionProvider(popoverBelow) { origin = it }
    }

    // A press on the button while open also fires an outside-dismiss; ignore the button click
    // right after a dismiss so the popover stays closed.
    var lastDismiss by remember { mutableStateOf<TimeMark?>(null) }

    fun setOpen(open: Boolean) {
        if (visibleState.targetState == open) return
        visibleState.targetState = open
        onOpenChange(open)
    }

    fun dismiss() {
        lastDismiss = TimeSource.Monotonic.markNow()
        setOpen(false)
    }

    fun toggle() {
        if (visibleState.targetState) {
            setOpen(false)
        } else if (lastDismiss?.let { it.elapsedNow() < DismissClickWindow } != true) {
            setOpen(true)
        }
    }

    val on = mode != Upscaling.Off
    Box(modifier) {
        IconButton(
            onClick = { toggle() },
            colors = IconButtonDefaults.iconButtonColors(
                contentColor = if (on) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            ),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.AutoAwesome,
                    contentDescription = "Upscaling",
                    modifier = if (on) Modifier else Modifier.alpha(0.55f),
                )
                if (on) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(6.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    )
                } else {
                    val line = LocalContentColor.current
                    Canvas(Modifier.size(24.dp)) {
                        drawLine(
                            color = line,
                            start = Offset(size.width * 0.15f, size.height * 0.15f),
                            end = Offset(size.width * 0.85f, size.height * 0.85f),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }

        if (visibleState.currentState || visibleState.targetState) {
            Popup(
                popupPositionProvider = positionProvider,
                onDismissRequest = { dismiss() },
                properties = PopupProperties(focusable = true, dismissOnClickOutside = true),
            ) {
                AnimatedVisibility(
                    visibleState = visibleState,
                    enter = fadeIn() + scaleIn(transformOrigin = origin),
                    exit = fadeOut() + scaleOut(transformOrigin = origin),
                ) {
                    UpscalingPanel(
                        mode = mode,
                        support = support,
                        isPhone = isPhone,
                        onModeChange = onModeChange,
                        onOpenSettings = {
                            setOpen(false)
                            onOpenSettings()
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun UpscalingPanel(
    mode: Upscaling,
    support: UpscalingSupport,
    isPhone: Boolean,
    onModeChange: (Upscaling) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val note = when {
        support == UpscalingSupport.FsrOnly ->
            if (isPhone) "This phone can't run Anime4K." else "This computer can't run Anime4K."
        isPhone -> "Anime4K uses more battery."
        else -> "Anime4K needs a stronger GPU."
    }
    Surface(
        modifier = modifier.width(PanelWidth),
        shape = MaterialTheme.shapes.large,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Upscaling", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                Upscaling.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = mode == option,
                        onClick = { onModeChange(option) },
                        enabled = option.isAllowed(support),
                        shape = SegmentedButtonDefaults.itemShape(index, Upscaling.entries.size),
                        icon = {
                            SegmentedButtonDefaults.Icon(active = mode == option) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
                                )
                            }
                        },
                    ) { Text(option.label) }
                }
            }

            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpenSettings) { Text("Upscaling settings ›") }
                if (!isPhone) {
                    Text(
                        text = "Press U to cycle",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Right-aligns the popup to the anchor; below it or above it. [onOrigin] gets the nearest corner. */
private class AnchoredPositionProvider(
    private val below: Boolean,
    private val onOrigin: (TransformOrigin) -> Unit,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = (anchorBounds.right - popupContentSize.width)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = if (below) anchorBounds.bottom else anchorBounds.top - popupContentSize.height
        onOrigin(TransformOrigin(1f, if (below) 0f else 1f))
        return IntOffset(x, y.coerceAtLeast(0))
    }
}
