package com.programmersbox.kmpuiviews.presentation.details

import otakuworld.kmpuiviews.generated.resources.moods_remove_action
import otakuworld.kmpuiviews.generated.resources.moods_suggest_failed
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.koin.compose.koinInject
import kotlinx.coroutines.flow.Flow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.LaunchedEffect
import com.programmersbox.kmpuiviews.presentation.components.customMoodOutline
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodPickerSheet
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodPopEasing
import com.programmersbox.kmpuiviews.presentation.components.moods.EXIT_MS
import com.programmersbox.kmpuiviews.presentation.components.moods.Glide
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodChip
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodSlot
import com.programmersbox.kmpuiviews.presentation.components.moods.RowMood
import com.programmersbox.kmpuiviews.presentation.components.moods.SLOT_COUNT
import com.programmersbox.kmpuiviews.presentation.components.moods.SlotWidths
import com.programmersbox.kmpuiviews.presentation.components.moods.syncMoods
import com.programmersbox.kmpuiviews.presentation.components.moodLabel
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.moodtags.Moods
import com.programmersbox.kmpuiviews.presentation.components.ai.Spark
import com.programmersbox.kmpuiviews.presentation.components.ai.aiShimmer
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.moods_add
import otakuworld.kmpuiviews.generated.resources.moods_label
import otakuworld.kmpuiviews.generated.resources.moods_remove_hint
import otakuworld.kmpuiviews.generated.resources.moods_suggest
import kotlin.math.roundToInt

/** What the Mood row needs from [MoodController], gathered by the screen like [TldrUi]. */
class MoodUi(
    val visible: Boolean,
    val moods: List<String>,
    val customMoods: List<String>,
    val canSuggest: Boolean,
    val suggesting: Boolean,
    val onSuggest: () -> Unit,
    val onToggle: (String) -> Unit,
    val onRemove: (String) -> Unit,
    val onCreate: (String) -> Unit,
    val suggestFailed: Flow<Unit>,
    val sheetOpen: Boolean,
    val onOpenSheet: () -> Unit,
    val onCloseSheet: () -> Unit,
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MoodRow(ui: MoodUi, title: String, modifier: Modifier = Modifier) {
    val notifier = koinInject<InAppNotifier>()
    val failedText = stringResource(Res.string.moods_suggest_failed)
    LaunchedEffect(ui.suggestFailed) { ui.suggestFailed.collect { notifier.info(failedText) } }

    val reducedMotion = rememberReducedMotion()
    val entries = remember {
        mutableStateListOf<RowMood>().apply { ui.moods.forEach { add(RowMood(it, MutableTransitionState(true), 0, null)) } }
    }
    // Only the user's own changes animate; loading the row or a change from elsewhere just shows the result
    var animateNext by remember { mutableStateOf(false) }
    LaunchedEffect(ui.sheetOpen) { if (ui.sheetOpen) animateNext = true }
    // Slots stay up until the suggested moods take their place. Not tied to ui.suggesting alone: the
    // moods and the end of suggesting can land in the same frame.
    var slotsShowing by remember { mutableStateOf(false) }
    LaunchedEffect(ui.suggesting) {
        if (ui.suggesting) slotsShowing = true else if (ui.moods.isEmpty()) slotsShowing = false
    }
    // The sheet covers the row, so its changes wait until it has slid away
    LaunchedEffect(ui.moods, ui.sheetOpen) {
        if (ui.sheetOpen) return@LaunchedEffect
        val animate = !reducedMotion && (animateNext || slotsShowing)
        entries.syncMoods(ui.moods, animate = animate, fromSlots = animate && slotsShowing)
        if (ui.moods.isNotEmpty()) slotsShowing = false
        animateNext = false
    }
    val resolvedSlots = entries.count { it.slot != null && it.shown.targetState }

    AnimatedVisibility(
        visible = ui.visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .animateContentSize()
        ) {
            Text(
                stringResource(Res.string.moods_label).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LookaheadScope {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    entries.forEach { entry ->
                        key(entry) {
                            AnimatedVisibility(
                                visibleState = entry.shown,
                                enter = scaleIn(tween(420, entry.delayMs, MoodPopEasing), initialScale = 0.6f) +
                                    fadeIn(tween(200, entry.delayMs)),
                                exit = scaleOut(tween(EXIT_MS), targetScale = 0.6f) + fadeOut(tween(EXIT_MS)),
                            ) {
                                Glide {
                                    MoodChip(
                                        mood = entry.mood,
                                        slot = entry.slot,
                                        onRemove = {
                                            animateNext = true
                                            ui.onRemove(entry.mood)
                                        },
                                    )
                                }
                            }
                            if (entry.shown.isIdle && !entry.shown.currentState && !entry.shown.targetState) {
                                LaunchedEffect(entry) { entries.remove(entry) }
                            }
                        }
                    }

                    // While the AI works, shimmering slots hold the places the moods will land in.
                    // A slot leaves the row the moment its mood arrives; spare ones shrink away.
                    for (i in resolvedSlots until SLOT_COUNT) {
                        key("slot-$i") {
                            val delay = 140 + i * 60
                            AnimatedVisibility(
                                visible = slotsShowing,
                                enter = expandHorizontally(tween(320, delay), expandFrom = Alignment.Start) + fadeIn(tween(220, delay)),
                                exit = shrinkHorizontally(tween(200)) + fadeOut(tween(150)),
                            ) {
                                Glide { MoodSlot(SlotWidths[i]) }
                            }
                        }
                    }

                    // The AI chip: only for favorites with no moods, when an engine is ready and the switch is on.
                    // Its return waits for the spare slots to shrink away, so it doesn't land on top of them.
                    AnimatedVisibility(
                        visible = ui.canSuggest,
                        enter = scaleIn(tween(350, 200, MoodPopEasing), initialScale = 0.8f) + fadeIn(tween(200, 200)),
                        exit = scaleOut(tween(150), targetScale = 0.8f) + fadeOut(tween(150)),
                    ) {
                        Glide {
                            AssistChip(
                                onClick = ui.onSuggest,
                                label = { Text(stringResource(Res.string.moods_suggest)) },
                                leadingIcon = { Spark(spinning = false, modifier = Modifier.size(16.dp)) },
                            )
                        }
                    }

                    Glide {
                        AssistChip(
                            onClick = ui.onOpenSheet,
                            label = { Text(stringResource(Res.string.moods_add)) },
                            leadingIcon = { Icon(Icons.Default.Add, null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = entries.any { it.shown.targetState },
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Text(
                    stringResource(Res.string.moods_remove_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (ui.sheetOpen) {
        MoodPickerSheet(title, ui.moods, ui.customMoods, ui.onToggle, ui.onCreate, ui.onCloseSheet)
    }
}
