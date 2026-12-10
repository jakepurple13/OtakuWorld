package com.programmersbox.kmpuiviews.presentation.components.moods

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.moodtags.Moods
import com.programmersbox.kmpuiviews.presentation.components.ai.Spark
import com.programmersbox.kmpuiviews.presentation.components.ai.aiShimmer
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.presentation.components.customMoodOutline
import com.programmersbox.kmpuiviews.presentation.components.moodLabel
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.moods_remove_action

const val SLOT_COUNT = 3
val SlotWidths = listOf(86.dp, 64.dp, 98.dp)
const val ENTER_STAGGER_MS = 70
const val RESOLVE_STAGGER_MS = 90L
const val EXIT_MS = 160

/**
 * A mood in the row. Kept after removal until its exit animation ends. [slot] is the placeholder it
 * resolves from when the AI suggested it.
 */
class RowMood(val mood: String, val shown: MutableTransitionState<Boolean>, val delayMs: Int, val slot: Int?)

/** Moves the row toward [target]: removed moods exit first, then new ones enter one after another. */
fun SnapshotStateList<RowMood>.syncMoods(target: List<String>, animate: Boolean, fromSlots: Boolean) {
    val removed = filter { e -> e.shown.targetState && target.none { it == e.mood } }
    removed.forEach { if (animate) it.shown.targetState = false else remove(it) }
    val present = filter { it.shown.targetState }.map { it.mood }
    val delayBase = if (animate && removed.isNotEmpty()) EXIT_MS else 0
    var added = 0
    target.forEachIndexed { index, mood ->
        if (mood in present) return@forEachIndexed
        val slot = if (fromSlots && added < SLOT_COUNT) added else null
        val entry = RowMood(
            mood = mood,
            // A resolving slot is already on screen, so its chip starts shown and morphs instead
            shown = MutableTransitionState(!animate || slot != null).apply { targetState = true },
            delayMs = delayBase + added * ENTER_STAGGER_MS,
            slot = slot,
        )
        added++
        val previous = target.getOrNull(index - 1)
        val at = if (previous == null) 0 else indexOfFirst { it.mood == previous && it.shown.targetState } + 1
        add(at.coerceIn(0, size), entry)
    }
}


/**
 * Slides the item to its new place when the row reflows. Only the box's bounds animate; the item
 * still measures itself, so a chip's 48dp touch box doesn't get stretched mid-move.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LookaheadScope.Glide(content: @Composable () -> Unit) {
    Box(Modifier.animateBounds(this), contentAlignment = Alignment.Center) { content() }
}

/**
 * A mood in the row. With a [slot], it starts looking like that placeholder and resolves: the fill
 * and text fade in while the width springs to fit. An unpinned mood (from a list's titles) is dashed
 * with its [count]; tapping it calls [onClick] and it can't be removed. Pinning fills it in place.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MoodChip(
    mood: String,
    slot: Int?,
    onRemove: () -> Unit,
    pinned: Boolean = true,
    count: Int? = null,
    onClick: () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    val custom = !Moods.isBuiltIn(mood)
    val reveal = remember { Animatable(if (slot == null) 1f else 0f) }
    val grow = remember { Animatable(if (slot == null) 1f else 0f) }
    if (slot != null) {
        LaunchedEffect(Unit) {
            delay(slot * RESOLVE_STAGGER_MS)
            launch { reveal.animateTo(1f, tween(260)) }
            grow.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val startWidth = SlotWidths[slot ?: 0]
    val removeLabel = stringResource(Res.string.moods_remove_action)
    val fill by animateColorAsState(
        if (pinned) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0f),
        tween(260),
    )
    Surface(
        color = lerp(MaterialTheme.colorScheme.surfaceContainerHighest, fill, reveal.value),
        contentColor = if (pinned) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .padding(vertical = 4.dp)
            .customMoodOutline(
                if (pinned) custom && reveal.value == 1f else true,
                if (pinned) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.outline,
            )
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = removeLabel.takeIf { pinned },
                onLongClick = if (pinned) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRemove()
                    }
                } else null,
            )
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .growFrom(startWidth) { grow.value }
                .graphicsLayer { alpha = reveal.value }
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(moodLabel(mood), style = MaterialTheme.typography.labelLarge)
            if (!pinned && count != null) {
                Text(count.toString(), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

/** Lays the content out [progress] of the way from [start] wide to its own width, centred. */
fun Modifier.growFrom(start: Dp, progress: () -> Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0))
    val from = start.roundToPx()
    val width = (from + (placeable.width - from) * progress()).roundToInt().coerceAtLeast(0)
    layout(width, placeable.height) { placeable.place((width - placeable.width) / 2, 0) }
}

/** A shimmering placeholder where an AI-suggested mood will land. */
@Composable
fun MoodSlot(width: Dp) {
    Box(
        Modifier
            .padding(vertical = 4.dp)
            .size(width, 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .aiShimmer()
    )
}
