package com.programmersbox.manga.shared.pageeditor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt

private val EditorTool.icon: ImageVector
    get() = when (this) {
        EditorTool.Crop -> Icons.Default.Crop
        EditorTool.Pen -> Icons.Default.Draw
        EditorTool.Marker -> Icons.Default.Highlight
        EditorTool.Eraser -> Icons.Default.AutoFixNormal
        EditorTool.Text -> Icons.Default.TextFields
        EditorTool.Arrow -> Icons.Default.NorthEast
        EditorTool.Blur -> Icons.Default.BlurOn
    }

/** Bottom tool row ([vertical] false) or left tool rail ([vertical] true). */
@Composable
internal fun EditorToolBar(
    state: PageEditorState,
    vertical: Boolean,
    modifier: Modifier = Modifier,
) {
    @Composable
    fun Item(tool: EditorTool, itemModifier: Modifier) = ToolButton(
        tool = tool,
        selected = state.tool == tool,
        onClick = { state.selectTool(tool) },
        modifier = itemModifier,
    )
    if (vertical) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = modifier.verticalScroll(rememberScrollState()).padding(8.dp),
        ) { EditorTool.entries.forEach { Item(it, Modifier.width(72.dp)) } }
    } else {
        // Equal weights so all seven tools fit on a 360.dp phone.
        Row(modifier = modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            EditorTool.entries.forEach { Item(it, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun ToolButton(
    tool: EditorTool,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .testTag("tool_${tool.name}")
            .padding(vertical = 4.dp, horizontal = 2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(CircleShape)
                .background(if (selected) colors.secondaryContainer else Color.Transparent)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Icon(tool.icon, contentDescription = null, tint = tint)
        }
        Text(
            tool.name,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
        )
    }
}

/** Options strip under the canvas ([vertical] false) or the right-hand options panel ([vertical] true). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorOptions(
    state: PageEditorState,
    vertical: Boolean,
    onTypingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tool = state.tool
    // Phones get a Size button with a vertical slider popup; an inline slider runs off a 360.dp strip.
    val size: @Composable () -> Unit = { if (vertical) SizeSlider(state) else SizeButton(state) }
    val content: @Composable () -> Unit = {
        when (tool) {
            EditorTool.Crop -> CropOptions(state)
            EditorTool.Pen, EditorTool.Marker, EditorTool.Arrow -> {
                ColorSwatches(state)
                size()
            }

            EditorTool.Text -> {
                OutlinedTextField(
                    value = state.text,
                    onValueChange = { state.text = it },
                    singleLine = true,
                    label = { Text("Text") },
                    modifier = Modifier
                        .width(180.dp)
                        .testTag("editor_text")
                        .onFocusChanged { onTypingChange(it.isFocused) },
                )
                ColorSwatches(state)
                size()
            }

            EditorTool.Eraser -> {
                OptionNote("Erases your marks only, never the page.")
                size()
            }

            EditorTool.Blur -> OptionNote("Drag over a spoiler or a face to pixelate it.")
        }
    }
    val surface = modifier.background(MaterialTheme.colorScheme.surfaceContainer)
    if (vertical) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = surface.verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            Text(tool.name, style = MaterialTheme.typography.titleSmall)
            content()
        }
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = surface
                .heightIn(min = 58.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) { content() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CropOptions(state: PageEditorState) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CropAspect.entries.forEach { aspect ->
            FilterChip(
                selected = state.aspect == aspect,
                onClick = { state.selectAspect(aspect) },
                label = { Text(aspect.label) },
                modifier = Modifier.testTag("aspect_${aspect.name}"),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = state::resetCrop, modifier = Modifier.testTag("crop_reset")) { Text("Reset") }
        FilledTonalButton(onClick = state::applyCrop, modifier = Modifier.testTag("crop_apply")) { Text("Apply") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorSwatches(state: PageEditorState) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        EditorColors.forEach { color ->
            val selected = state.color == color
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    )
                    .clickable(role = Role.RadioButton) { state.color = color }
            )
        }
    }
}

@Composable
private fun SizeSlider(state: PageEditorState) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Size", style = MaterialTheme.typography.labelMedium)
        Slider(
            value = state.size,
            onValueChange = { state.size = it },
            valueRange = 2f..20f,
            modifier = Modifier.width(160.dp).padding(start = 8.dp).testTag("size_slider"),
        )
    }
}

private val SizeButtonSize = 44.dp
private val SizePopupGap = 8.dp

/** Round button showing the current size; opens a vertical slider above it (top = biggest). */
@Composable
private fun SizeButton(state: PageEditorState) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    var open by remember { mutableStateOf(false) }
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = open
    Box {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .size(SizeButtonSize)
                .clip(CircleShape)
                .background(if (open) colors.secondaryContainer else colors.surfaceContainerHighest)
                .clickable(role = Role.Button) { open = !open }
                .semantics { contentDescription = "Size" }
                .testTag("size_button"),
        ) {
            // 2..20 maps to a 4..14.dp dot.
            val dot = 4.dp + 10.dp * ((state.size - 2f) / 18f)
            Box(Modifier.size(dot).clip(CircleShape).background(colors.onSurface))
            Text(
                state.size.roundToInt().toString(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (visible.currentState || visible.targetState) {
            val lift = with(LocalDensity.current) { (SizeButtonSize + SizePopupGap).roundToPx() }
            Popup(
                alignment = Alignment.BottomCenter,
                offset = IntOffset(0, -lift),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                val origin = TransformOrigin(0.5f, 1f)
                AnimatedVisibility(
                    visibleState = visible,
                    enter = scaleIn(motion.fastSpatialSpec(), initialScale = 0.6f, transformOrigin = origin) +
                            fadeIn(motion.fastEffectsSpec()),
                    exit = scaleOut(motion.fastSpatialSpec(), targetScale = 0.6f, transformOrigin = origin) +
                            fadeOut(motion.fastEffectsSpec()),
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = colors.surfaceContainerHigh,
                        shadowElevation = 6.dp,
                        modifier = Modifier.testTag("size_popup"),
                    ) {
                        // Stable Slider turned a quarter counter-clockwise, so the top is the biggest size.
                        // (The experimental SliderState/VerticalSlider differ between CMP and androidx at runtime.)
                        Slider(
                            value = state.size,
                            onValueChange = { state.size = it },
                            valueRange = 2f..20f,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 16.dp)
                                .testTag("size_slider")
                                .height(180.dp)
                                .verticalSlider(),
                        )
                    }
                }
            }
        }
    }
}

/** Lays a horizontal slider out in a box with swapped width and height and draws it rotated -90 degrees. */
private fun Modifier.verticalSlider(): Modifier = this
    .graphicsLayer {
        rotationZ = -90f
        transformOrigin = TransformOrigin(0f, 0f)
    }
    .layout { measurable, constraints ->
        val placeable = measurable.measure(
            Constraints(
                minWidth = constraints.minHeight,
                maxWidth = constraints.maxHeight,
                minHeight = constraints.minWidth,
                maxHeight = constraints.maxWidth,
            )
        )
        layout(placeable.height, placeable.width) { placeable.place(-placeable.width, 0) }
    }

@Composable
private fun OptionNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.widthIn(max = 220.dp),
    )
}
