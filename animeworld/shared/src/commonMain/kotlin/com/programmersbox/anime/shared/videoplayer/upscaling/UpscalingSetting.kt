package com.programmersbox.anime.shared.videoplayer.upscaling

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.anime.shared.videoplayer.videoPlayerUpscaling
import com.programmersbox.datastore.asState
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import otakuworld.animeworld.shared.generated.resources.Res
import otakuworld.animeworld.shared.generated.resources.upscaling_sample_anime4k
import otakuworld.animeworld.shared.generated.resources.upscaling_sample_fsr
import otakuworld.animeworld.shared.generated.resources.upscaling_sample_off
import kotlin.math.roundToInt

private const val PHONE_WARNING = "Uses more battery and can drop frames on older phones."

/** Player settings "Upscaling" block. [support] is null while the device is still being probed. */
@Composable
fun UpscalingSetting(
    support: UpscalingSupport?,
    isPhone: Boolean,
    modifier: Modifier = Modifier,
) {
    var mode by videoPlayerUpscaling.asState()
    UpscalingSettingContent(
        mode = mode,
        support = support,
        isPhone = isPhone,
        onModeChange = { mode = it },
        // Same inner padding as the neighbouring settings rows (ListItem).
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
internal fun UpscalingSettingContent(
    mode: Upscaling,
    support: UpscalingSupport?,
    isPhone: Boolean,
    onModeChange: (Upscaling) -> Unit,
    modifier: Modifier = Modifier,
) {
    val unsupported = support == UpscalingSupport.None
    // The saved value is never rewritten; an unsupported device just shows Off.
    val shown = if (support == null) mode else mode.effective(support)

    Column(
        modifier = modifier.alpha(if (unsupported) 0.38f else 1f),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Upscaling", style = MaterialTheme.typography.titleMedium)
            Text(
                "Makes low-resolution video look sharper while it plays.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Upscaling.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == shown,
                    onClick = { onModeChange(option) },
                    enabled = support != null && !unsupported && option.isAllowed(support),
                    shape = SegmentedButtonDefaults.itemShape(index, Upscaling.entries.size),
                    label = { Text(option.label) },
                )
            }
        }

        CompareBox(shown, grayscale = unsupported)

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "Sample frame, 180p shown at 3×",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Drag to compare",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        InfoCard(shown, isPhone)

        if (unsupported) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Info, null, Modifier.size(18.dp))
                Text(
                    if (isPhone) "This phone can't run upscaling, so it stays off."
                    else "This computer can't run upscaling, so it stays off.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private fun sampleFor(mode: Upscaling): DrawableResource = when (mode) {
    Upscaling.Off -> Res.drawable.upscaling_sample_off
    Upscaling.Fsr -> Res.drawable.upscaling_sample_fsr
    Upscaling.Anime4k -> Res.drawable.upscaling_sample_anime4k
}

@Composable
private fun CompareBox(mode: Upscaling, grayscale: Boolean) {
    val split = remember { Animatable(0.5f) }
    val scope = rememberCoroutineScope()
    // Keep the last real mode so the overlay can fade out when going back to Off.
    var overlayMode by remember { mutableStateOf(mode.takeIf { it != Upscaling.Off } ?: Upscaling.Fsr) }
    if (mode != Upscaling.Off) overlayMode = mode
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(mode) {
        if (started && mode != Upscaling.Off) {
            split.snapTo(0.02f)
            split.animateTo(0.5f, spring(dampingRatio = 0.8f))
        }
        started = true
    }
    val overlayAlpha by animateFloatAsState(if (mode == Upscaling.Off) 0f else 1f, tween(200))
    val filter = if (grayscale) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null
    val tagShape = RoundedCornerShape(6.dp)

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .pointerInput(mode, grayscale) {
                if (mode == Upscaling.Off || grayscale) return@pointerInput
                detectHorizontalDragGestures { change, _ ->
                    val x = (change.position.x / size.width).coerceIn(0f, 1f)
                    scope.launch { split.snapTo(x) }
                }
            }
    ) {
        val width = maxWidth
        Image(
            painterResource(sampleFor(Upscaling.Off)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = filter,
            modifier = Modifier.matchParentSize(),
        )
        Image(
            painterResource(sampleFor(overlayMode)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = filter,
            modifier = Modifier
                .matchParentSize()
                .alpha(overlayAlpha)
                .drawWithContent {
                    clipRect(left = split.value * size.width) {
                        this@drawWithContent.drawContent()
                    }
                },
        )
        Box(Modifier.matchParentSize().alpha(overlayAlpha).clearAndSetSemantics {}) {
            Box(
                Modifier
                    .offset { IntOffset((split.value * width.toPx()).roundToInt() - 1.dp.roundToPx(), 0) }
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(Color.White)
            )
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset((split.value * width.toPx()).roundToInt() - 14.dp.roundToPx(), 0) }
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
            Text(
                "Original",
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(tagShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Text(
                overlayMode.label,
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(tagShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun InfoCard(mode: Upscaling, isPhone: Boolean) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 6 }) togetherWith fadeOut(tween(120))
            },
            label = "upscalingInfo",
        ) { m ->
            Column(
                Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CostBars(m.cost)
                    Text(costLabel(m.cost), style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    m.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isPhone && m == Upscaling.Anime4k) {
                    Text(
                        PHONE_WARNING,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

private fun costLabel(cost: Int): String = when (cost) {
    0 -> "No GPU cost"
    1 -> "Light GPU cost"
    else -> "Heavy GPU cost"
}

@Composable
private fun CostBars(cost: Int) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val filled = if (cost >= 3) {
        if (dark) Color(0xFFFFB870) else Color(0xFF8A5100)
    } else MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..3) {
            val color by animateColorAsState(if (i <= cost) filled else empty, tween(220))
            Box(
                Modifier
                    .width(16.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}
