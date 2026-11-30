package com.programmersbox.anime.shared.videoplayer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember as rememberState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val MinZoomPercent = 50f
private const val MaxZoomPercent = 300f
private val PanelWidth = 320.dp
private val DismissClickWindow = 300.milliseconds

/**
 * An icon button that toggles a [PictureSizePanel] popup anchored to it. The popup is right-aligned
 * to the button and opens above it when there is room, otherwise below.
 *
 * @param level the drawn picture's width relative to Fit, for the slider and the percent label.
 * @param remember the "Remember for this show" switch state, or null to hide the switch.
 * @param hint a short line of gesture help shown in the panel.
 * @param onOpenChange reports when the popup opens or closes.
 */
@Composable
fun PictureSizeButton(
    size: PictureSize,
    level: Float,
    presets: List<PicturePreset>,
    remember: Boolean?,
    hint: String,
    onSizeChange: (PictureSize) -> Unit,
    onRememberChange: (Boolean) -> Unit,
    onOpenChange: (Boolean) -> Unit = {},
) {
    val visibleState = rememberState { MutableTransitionState(false) }
    var origin by rememberState { mutableStateOf(TransformOrigin(1f, 1f)) }
    val positionProvider = rememberState {
        AnchoredAbovePositionProvider { origin = it }
    }

    // The button sits outside the popup, so a press on it while open also fires an outside-dismiss.
    // Event order differs per platform: after a recent dismiss the button click is ignored so the
    // popup stays closed; if the click comes first it closes and the dismiss is a no-op.
    var lastDismiss by rememberState { mutableStateOf<TimeMark?>(null) }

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

    Box {
        IconButton(
            onClick = { toggle() },
            colors = IconButtonDefaults.iconButtonColors(
                contentColor = if (size != PictureSize.Default) {
                    MaterialTheme.colorScheme.primary
                } else {
                    LocalContentColor.current
                },
            ),
        ) {
            Icon(Icons.Default.AspectRatio, contentDescription = "Picture size")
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
                    PictureSizePanel(
                        size = size,
                        level = level,
                        presets = presets,
                        remember = remember,
                        hint = hint,
                        onSizeChange = onSizeChange,
                        onRememberChange = onRememberChange,
                    )
                }
            }
        }
    }
}


/**
 * Right-aligns the popup to the anchor and opens above it when it fits, otherwise below.
 * [onOrigin] receives the corner nearest the anchor for the scale animation.
 */
private class AnchoredAbovePositionProvider(
    private val onOrigin: (TransformOrigin) -> Unit,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val above = anchorBounds.top - popupContentSize.height >= 0
        val x = (anchorBounds.right - popupContentSize.width)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = if (above) anchorBounds.top - popupContentSize.height else anchorBounds.bottom
        onOrigin(TransformOrigin(1f, if (above) 1f else 0f))
        return IntOffset(x, y)
    }
}

/**
 * The popup content: title with the current level, preset picker, zoom slider, hint, remember
 * switch (when [remember] is non-null) and a reset button. The slider and percent label show
 * [level] (relative to Fit), so Fill and 1:1 sit where they are drawn; moving it sets a Fit zoom.
 */
@Composable
internal fun PictureSizePanel(
    size: PictureSize,
    level: Float,
    presets: List<PicturePreset>,
    remember: Boolean?,
    hint: String,
    onSizeChange: (PictureSize) -> Unit,
    onRememberChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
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
                Text("Picture size", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (size.zoom != 1f) "${(level * 100).roundToInt()}%" else size.preset.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                presets.forEachIndexed { index, preset ->
                    SegmentedButton(
                        selected = size.preset == preset,
                        onClick = { onSizeChange(PictureSize(preset)) },
                        shape = SegmentedButtonDefaults.itemShape(index, presets.size),
                    ) { Text(preset.label) }
                }
            }

            Slider(
                value = (level * 100).coerceIn(MinZoomPercent, MaxZoomPercent),
                onValueChange = { onSizeChange(PictureSize(PicturePreset.Fit, it / 100f)) },
                valueRange = MinZoomPercent..MaxZoomPercent,
                steps = 49,
                enabled = size.preset != PicturePreset.Stretch,
                modifier = Modifier.semantics { contentDescription = "Zoom" },
            )

            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (remember != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = remember, role = Role.Switch, onValueChange = onRememberChange),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Remember for this show", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = remember, onCheckedChange = null)
                }
            }

            TextButton(
                onClick = { onSizeChange(PictureSize.Default) },
                modifier = Modifier.align(Alignment.End),
            ) { Text("Reset to Fit") }
        }
    }
}
