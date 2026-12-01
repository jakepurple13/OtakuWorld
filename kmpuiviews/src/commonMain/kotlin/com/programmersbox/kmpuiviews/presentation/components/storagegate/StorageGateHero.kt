package com.programmersbox.kmpuiviews.presentation.components.storagegate

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

data class StorageGateCopy(
    val headline: String,
    val ask: String,
    val denied: String,
    val blocked: String,
    val selectedOnly: String,
    val settingsGroup: String = "",
)

data class FrameOffset(val x: Dp, val y: Dp, val rotation: Float)

enum class FrameStyle(
    val width: Dp,
    val height: Dp,
    val corner: Dp,
    val offsets: List<FrameOffset>,
) {
    Wide(
        width = 132.dp,
        height = 74.dp,
        corner = 10.dp,
        offsets = listOf(
            FrameOffset((-46).dp, (-22).dp, -9f),
            FrameOffset(46.dp, (-4).dp, 7f),
            FrameOffset(0.dp, 18.dp, -1f),
        ),
    ),
    Page(
        width = 84.dp,
        height = 118.dp,
        corner = 6.dp,
        offsets = listOf(
            FrameOffset((-52).dp, (-4).dp, -12f),
            FrameOffset(52.dp, (-4).dp, 12f),
            FrameOffset(0.dp, 4.dp, 0f),
        ),
    ),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageGateHero(
    access: StorageAccess,
    copy: StorageGateCopy,
    unlocking: Boolean,
    onPrimary: () -> Unit,
    onStackPositioned: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    navigationInsets: WindowInsets = WindowInsets.navigationBars,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        if (!access.isLocked) return@Box
        val body = when (access) {
            StorageAccess.Denied -> copy.denied
            StorageAccess.Blocked -> copy.blocked
            else -> copy.ask
        }
        val primaryLabel = when (access) {
            StorageAccess.Denied -> "Try again"
            StorageAccess.Blocked -> "Open Settings"
            else -> "Allow access"
        }
        val slidePx = with(LocalDensity.current) { 8.dp.roundToPx() }
        // The copy scrolls above the button, so the button never covers it on short screens.
        // Side navigation bars (landscape) pad the copy as well as the button.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(navigationInsets.only(WindowInsetsSides.Horizontal))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(top = 24.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .onGloballyPositioned { onStackPositioned(it.boundsInRoot()) }
                )
                AnimatedVisibility(
                    visible = !unlocking,
                    exit = fadeOut(tween(250)) + slideOutVertically(tween(250)) { slidePx },
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 16.dp),
                    ) {
                        Text(
                            copy.headline,
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (access == StorageAccess.Blocked) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                StepLabel("Permissions")
                                Text("›")
                                StepLabel(copy.settingsGroup)
                                Text("›")
                                StepLabel("Allow")
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = !unlocking,
                exit = fadeOut(tween(250)) + slideOutVertically(tween(250)) { slidePx },
                // Only the part of the inset the parent padding has not consumed.
                modifier = Modifier
                    .windowInsetsPadding(
                        navigationInsets.only(WindowInsetsSides.Bottom)
                    ),
            ) {
                Button(
                    onClick = onPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                ) { Text(primaryLabel) }
            }
        }
    }
}

/** Looks like a suggestion chip, but it is a plain label, so screen readers don't announce a button. */
@Composable
private fun StepLabel(text: String) {
    Surface(
        shape = SuggestionChipDefaults.shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .heightIn(min = SuggestionChipDefaults.Height)
                .padding(SuggestionChipDefaults.ContentPadding),
        ) {
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun UnlockBadge(open: Float, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    Canvas(
        modifier = modifier
            .size(54.dp)
            .shadow(4.dp, CircleShape)
            .background(surface, CircleShape)
    ) {
        val w = size.width
        val bodySize = Size(w * 0.4f, w * 0.3f)
        val bodyTopLeft = Offset((w - bodySize.width) / 2f, w * 0.48f)
        val shackleLeft = bodyTopLeft.x + bodySize.width * 0.18f
        val shackleRight = bodyTopLeft.x + bodySize.width * 0.82f
        val shackleTop = w * 0.26f
        val shackleWidth = shackleRight - shackleLeft
        val shackle = Path().apply {
            moveTo(shackleLeft, bodyTopLeft.y)
            lineTo(shackleLeft, shackleTop + shackleWidth / 2f)
            arcTo(
                Rect(shackleLeft, shackleTop, shackleRight, shackleTop + shackleWidth),
                180f, 180f, false,
            )
            lineTo(shackleRight, bodyTopLeft.y)
        }
        translate(top = -3.5.dp.toPx() * open) {
            rotate(28f * open, pivot = Offset(shackleRight, bodyTopLeft.y)) {
                drawPath(shackle, primary, style = Stroke(width = w * 0.055f))
            }
        }
        drawRoundRect(primary, bodyTopLeft, bodySize, CornerRadius(w * 0.06f))
    }
}
