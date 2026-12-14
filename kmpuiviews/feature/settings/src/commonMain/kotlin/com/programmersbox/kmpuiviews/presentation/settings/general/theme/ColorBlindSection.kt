package com.programmersbox.kmpuiviews.presentation.settings.general.theme

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.ColorVisionMode
import com.programmersbox.kmpuiviews.theme.colorvision.ColorVisionMatrix
import com.programmersbox.kmpuiviews.theme.colorvision.LocalColorVisionMatrix
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionSupported
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.theme_cb_deuteranopia
import otakuworld.kmpuiviews.generated.resources.theme_cb_needs_android_12
import otakuworld.kmpuiviews.generated.resources.theme_cb_none
import otakuworld.kmpuiviews.generated.resources.theme_cb_protanopia
import otakuworld.kmpuiviews.generated.resources.theme_cb_tritanopia
import otakuworld.kmpuiviews.generated.resources.theme_cb_video_note
import otakuworld.kmpuiviews.generated.resources.theme_color_blindness
import otakuworld.kmpuiviews.generated.resources.theme_cv_compare_position
import otakuworld.kmpuiviews.generated.resources.theme_cv_correct
import otakuworld.kmpuiviews.generated.resources.theme_cv_corrected
import otakuworld.kmpuiviews.generated.resources.theme_cv_original
import otakuworld.kmpuiviews.generated.resources.theme_cv_simulate
import otakuworld.kmpuiviews.generated.resources.theme_cv_simulated
import otakuworld.kmpuiviews.generated.resources.theme_cv_strength
import kotlin.math.roundToInt

private val SampleColors = listOf(
    Color(0xFFD93025),
    Color(0xFFF29900),
    Color(0xFF188038),
    Color(0xFF1A73E8),
    Color(0xFFA142F4),
    Color(0xFFE52592),
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ColorBlindSection(
    type: ColorBlindnessType,
    onTypeChange: (ColorBlindnessType) -> Unit,
    mode: ColorVisionMode,
    onModeChange: (ColorVisionMode) -> Unit,
    strength: Float,
    onStrengthChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val supported = remember { colorVisionSupported() }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(stringResource(Res.string.theme_color_blindness), style = MaterialTheme.typography.titleMedium)
            if (!supported) {
                Text(
                    stringResource(Res.string.theme_cb_needs_android_12),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = if (supported) Modifier else Modifier.alpha(0.38f),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorBlindnessType.entries.forEach {
                        FilterChip(
                            selected = it == type,
                            onClick = { onTypeChange(it) },
                            label = { Text(it.name) },
                            enabled = supported,
                        )
                    }
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ColorVisionMode.entries.forEachIndexed { index, it ->
                        SegmentedButton(
                            selected = it == mode,
                            onClick = { onModeChange(it) },
                            shape = SegmentedButtonDefaults.itemShape(index, ColorVisionMode.entries.size),
                            enabled = supported,
                            label = {
                                Text(
                                    when (it) {
                                        ColorVisionMode.Correct -> stringResource(Res.string.theme_cv_correct)
                                        ColorVisionMode.Simulate -> stringResource(Res.string.theme_cv_simulate)
                                    }
                                )
                            },
                        )
                    }
                }
                StrengthSlider(
                    strength = strength,
                    onStrengthChange = onStrengthChange,
                    enabled = supported && type != ColorBlindnessType.None,
                )
                ComparePreview(type = type, mode = mode)
                ColorStrip(type)
                Text(
                    when (type) {
                        ColorBlindnessType.None -> stringResource(Res.string.theme_cb_none)
                        ColorBlindnessType.Protanopia -> stringResource(Res.string.theme_cb_protanopia)
                        ColorBlindnessType.Deuteranopia -> stringResource(Res.string.theme_cb_deuteranopia)
                        ColorBlindnessType.Tritanopia -> stringResource(Res.string.theme_cb_tritanopia)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(Res.string.theme_cb_video_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * The thumb follows a local value so it never waits on the store. While dragging, the value is
 * saved at most every 50 ms (latest wins) so the screen re-tints live; the root animation smooths
 * the gaps. When the drag (or key press) ends, onValueChangeFinished saves the final value; a value
 * still buffered from the drag is dropped then, so it can never overwrite the final one.
 */
@Composable
private fun StrengthSlider(
    strength: Float,
    onStrengthChange: (Float) -> Unit,
    enabled: Boolean,
) {
    var dragging by remember { mutableStateOf(false) }
    var value by remember { mutableFloatStateOf(strength) }
    LaunchedEffect(strength) { if (!dragging) value = strength }
    val save by rememberUpdatedState(onStrengthChange)
    LaunchedEffect(Unit) {
        snapshotFlow { if (dragging) value else null }
            .filterNotNull()
            .conflate()
            .collect {
                // Released while this value waited in the buffer: the final save already covers it.
                if (dragging) save(it)
                delay(50)
            }
    }

    Column {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(Res.string.theme_cv_strength), style = MaterialTheme.typography.labelLarge)
            Text(
                "${(value * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value,
            onValueChange = {
                dragging = true
                value = it
            },
            onValueChangeFinished = {
                dragging = false
                onStrengthChange(value)
            },
            enabled = enabled,
            modifier = Modifier.testTag("cv_strength")
        )
    }
}

/**
 * Sample illustration under the root color vision filter. In Correct mode the left half is
 * pre-filtered with the inverse of the root matrix, so after the root it looks like the original.
 */
@Composable
private fun ComparePreview(type: ColorBlindnessType, mode: ColorVisionMode) {
    val matrix = LocalColorVisionMatrix.current
    val inverseFilter = remember(matrix) {
        matrix
            ?.let(ColorVisionMatrix::invert)
            ?.let { ColorFilter.colorMatrix(ColorVisionMatrix.toColorMatrix(it)) }
    }
    val showSplit = type != ColorBlindnessType.None && mode == ColorVisionMode.Correct && inverseFilter != null
    val rightLabel = when {
        type == ColorBlindnessType.None -> null
        mode == ColorVisionMode.Simulate -> stringResource(Res.string.theme_cv_simulated)
        showSplit -> stringResource(Res.string.theme_cv_corrected)
        else -> null
    }

    var split by rememberSaveable { mutableFloatStateOf(0.5f) }
    val shownSplit = remember { Animatable(split) }
    val scope = rememberCoroutineScope()
    var widthPx by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(14.dp))
            .onSizeChanged { widthPx = it.width.toFloat() }
            .then(
                if (showSplit) {
                    Modifier.pointerInput(Unit) {
                        fun moveTo(x: Float) {
                            split = (x / size.width).coerceIn(0f, 1f)
                            scope.launch { shownSplit.snapTo(split) }
                        }
                        detectHorizontalDragGestures(onDragStart = { moveTo(it.x) }) { change, _ ->
                            change.consume()
                            moveTo(change.position.x)
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Canvas(Modifier.fillMaxSize()) { drawScene(null) }

        AnimatedVisibility(visible = showSplit, enter = fadeIn(), exit = fadeOut()) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        clipRect(right = size.width * shownSplit.value) { this@drawWithContent.drawContent() }
                    }
            ) { drawScene(inverseFilter) }
        }

        AnimatedVisibility(
            visible = showSplit,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopStart),
        ) { PreviewLabel(stringResource(Res.string.theme_cv_original)) }

        AnimatedContent(
            targetState = rightLabel,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.align(Alignment.TopEnd),
        ) { label -> if (label != null) PreviewLabel(label) }

        AnimatedVisibility(
            visible = showSplit,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxHeight(),
        ) {
            SplitHandle(
                offsetPx = { (shownSplit.value * widthPx).roundToInt() },
                onStep = { step ->
                    split = (split + step).coerceIn(0f, 1f)
                    scope.launch { shownSplit.animateTo(split, spring(stiffness = Spring.StiffnessMediumLow)) }
                },
            )
        }
    }
}

@Composable
private fun PreviewLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        modifier = Modifier
            .padding(8.dp)
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** 44dp touch strip centered on the split line; arrow keys move it 5%. */
@Composable
private fun SplitHandle(offsetPx: () -> Int, onStep: (Float) -> Unit) {
    val halfWidth = with(LocalDensity.current) { 22.dp.roundToPx() }
    val description = stringResource(Res.string.theme_cv_compare_position)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .offset { IntOffset(offsetPx() - halfWidth, 0) }
            .width(44.dp)
            .fillMaxHeight()
            .testTag("cv_split_handle")
            .semantics { contentDescription = description }
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                val step = when (it.key) {
                    Key.DirectionLeft -> -0.05f
                    Key.DirectionRight -> 0.05f
                    else -> return@onKeyEvent false
                }
                onStep(step)
                true
            }
            .focusable()
    ) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(Color.White)
        )
        Box(
            Modifier
                .size(30.dp)
                .shadow(4.dp, CircleShape)
                .background(Color.White, CircleShape)
        )
    }
}

/** Drawn sample scene (sky, sun, hills, flowers, tree), 320x200 design units scaled to fit. */
private fun DrawScope.drawScene(filter: ColorFilter?) {
    val sx = size.width / 320f
    val sy = size.height / 200f
    fun p(x: Float, y: Float) = Offset(x * sx, y * sy)

    drawRect(
        Brush.verticalGradient(listOf(Color(0xFFFF5A3C), Color(0xFFFFB347))),
        colorFilter = filter,
    )
    drawCircle(Color(0xFFD81E2C), radius = 30f * sy, center = p(230f, 78f), colorFilter = filter)

    val hill = Path().apply {
        moveTo(0f, 130f * sy)
        quadraticTo(80f * sx, 95f * sy, 160f * sx, 125f * sy)
        quadraticTo(240f * sx, 155f * sy, 320f * sx, 115f * sy)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(
        hill,
        Brush.verticalGradient(listOf(Color(0xFF3FAE4A), Color(0xFF1F6B2A)), startY = 95f * sy, endY = size.height),
        colorFilter = filter,
    )
    val front = Path().apply {
        moveTo(0f, 160f * sy)
        quadraticTo(90f * sx, 140f * sy, 200f * sx, 165f * sy)
        quadraticTo(310f * sx, 190f * sy, 320f * sx, 160f * sy)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(front, Color(0xFF2C8A3A), colorFilter = filter)

    listOf(40f to 170f, 62f to 178f, 90f to 168f, 250f to 176f, 280f to 170f).forEach { (x, y) ->
        drawCircle(Color(0xFFE3262F), radius = 6f * sy, center = p(x, y), colorFilter = filter)
    }
    listOf(120f to 180f, 200f to 184f).forEach { (x, y) ->
        drawCircle(Color(0xFFFFD400), radius = 5f * sy, center = p(x, y), colorFilter = filter)
    }

    drawRect(Color(0xFF5A3A1E), topLeft = p(80f, 128f), size = Size(8f * sx, 14f * sy), colorFilter = filter)
    val tree = Path().apply {
        moveTo(70f * sx, 128f * sy)
        lineTo(84f * sx, 88f * sy)
        lineTo(98f * sx, 128f * sy)
        close()
    }
    drawPath(tree, Color(0xFF6B3FA0), colorFilter = filter)

    val bird = Path().apply {
        moveTo(150f * sx, 60f * sy)
        quadraticTo(160f * sx, 46f * sy, 170f * sx, 60f * sy)
        quadraticTo(180f * sx, 46f * sy, 190f * sx, 60f * sy)
    }
    drawPath(bird, Color(0xFF2A2A2A), style = Stroke(width = 3f * sy), colorFilter = filter)
}

/** Six fixed colors drawn through the same matrix the app applies for [type]. Bars squash, swap and bounce back on change. */
@Composable
private fun ColorStrip(type: ColorBlindnessType) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(RoundedCornerShape(8.dp))
    ) {
        SampleColors.forEachIndexed { index, color ->
            StripBar(color = color, type = type, index = index)
        }
    }
}

@Composable
private fun RowScope.StripBar(color: Color, type: ColorBlindnessType, index: Int) {
    var shown by remember { mutableStateOf(type) }
    val scale = remember { Animatable(1f) }

    LaunchedEffect(type) {
        if (shown != type) {
            delay(index * 50L)
            scale.animateTo(0.3f, tween(190, easing = FastOutLinearInEasing))
            shown = type
        }
        scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
    }

    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .graphicsLayer {
                scaleY = scale.value
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .drawBehind { drawRect(color) }
    )
}
