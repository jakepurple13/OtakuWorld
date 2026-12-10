package com.programmersbox.kmpuiviews.presentation.settings.lists

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoods
import com.programmersbox.kmpuiviews.presentation.components.ai.Spark
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.presentation.components.moods.EXIT_MS
import com.programmersbox.kmpuiviews.presentation.components.moods.Glide
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodChip
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodPickerSheet
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodPopEasing
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodSlot
import com.programmersbox.kmpuiviews.presentation.components.moods.RowMood
import com.programmersbox.kmpuiviews.presentation.components.moods.SLOT_COUNT
import com.programmersbox.kmpuiviews.presentation.components.moods.SlotWidths
import com.programmersbox.kmpuiviews.presentation.components.moods.syncMoods
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.list_moods_from_titles_hint
import otakuworld.kmpuiviews.generated.resources.moods_add
import otakuworld.kmpuiviews.generated.resources.moods_label
import otakuworld.kmpuiviews.generated.resources.moods_remove_hint
import otakuworld.kmpuiviews.generated.resources.moods_suggest

/**
 * The mood row under a list's description: pinned moods (filled), the common moods from its titles
 * (dashed, with a count; tap to pin), the ✦ chip when nothing is pinned, and ＋ for the picker.
 * Nothing shows for a locked list. Motion matches the Details mood row.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun ListMoodRow(
    moods: ListMoods,
    customMoods: List<String>,
    canSuggest: Boolean,
    suggesting: Boolean,
    listName: String,
    onPin: (String) -> Unit,
    onRemove: (String) -> Unit,
    onToggle: (String) -> Unit,
    onCreate: (String) -> Unit,
    onSuggest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (moods.locked) return

    val reducedMotion = rememberReducedMotion()
    val target = moods.pinned + moods.fromTitles.map { it.mood }
    val entries = remember {
        mutableStateListOf<RowMood>().apply { target.forEach { add(RowMood(it, MutableTransitionState(true), 0, null)) } }
    }
    var showSheet by remember { mutableStateOf(false) }
    // Only the user's own changes animate; loading the row or a change from elsewhere just shows the result
    var animateNext by remember { mutableStateOf(false) }
    LaunchedEffect(showSheet) { if (showSheet) animateNext = true }
    // Slots stay up until the suggested moods take their place; the moods and the end of suggesting
    // can land in the same frame.
    var slotsShowing by remember { mutableStateOf(false) }
    LaunchedEffect(suggesting) {
        if (suggesting) slotsShowing = true else if (moods.pinned.isEmpty()) slotsShowing = false
    }
    // The sheet covers the row, so its changes wait until it has slid away
    LaunchedEffect(moods, showSheet) {
        if (showSheet) return@LaunchedEffect
        val animate = !reducedMotion && (animateNext || slotsShowing)
        entries.syncMoods(target, animate = animate, fromSlots = animate && slotsShowing)
        if (moods.pinned.isNotEmpty()) slotsShowing = false
        animateNext = false
    }
    val resolvedSlots = entries.count { it.slot != null && it.shown.targetState }
    // Pinned chips lead; a pinned from-titles chip keeps its state and glides into that group
    val shownEntries = entries.sortedBy { e -> if (moods.fromTitles.any { it.mood == e.mood } && moods.pinned.none { it == e.mood }) 1 else 0 }

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.animateContentSize()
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
                shownEntries.forEach { entry ->
                    key(entry) {
                        val fromTitle = moods.fromTitles.firstOrNull { it.mood == entry.mood }
                            ?.takeIf { moods.pinned.none { p -> p == entry.mood } }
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
                                    pinned = fromTitle == null,
                                    count = fromTitle?.count,
                                    onClick = {
                                        animateNext = true
                                        onPin(entry.mood)
                                    },
                                    onRemove = {
                                        animateNext = true
                                        onRemove(entry.mood)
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

                // Its return waits for the spare slots to shrink away, so it doesn't land on top of them
                AnimatedVisibility(
                    visible = canSuggest,
                    enter = scaleIn(tween(350, 200, MoodPopEasing), initialScale = 0.8f) + fadeIn(tween(200, 200)),
                    exit = scaleOut(tween(150), targetScale = 0.8f) + fadeOut(tween(150)),
                ) {
                    Glide {
                        AssistChip(
                            onClick = onSuggest,
                            label = { Text(stringResource(Res.string.moods_suggest)) },
                            leadingIcon = { Spark(spinning = false, modifier = Modifier.size(16.dp)) },
                        )
                    }
                }

                Glide {
                    AssistChip(
                        onClick = { showSheet = true },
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
                stringResource(
                    if (moods.fromTitles.isNotEmpty()) Res.string.list_moods_from_titles_hint else Res.string.moods_remove_hint
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showSheet) {
        MoodPickerSheet(
            title = listName,
            selected = moods.pinned,
            customMoods = customMoods,
            onToggle = onToggle,
            onCreate = onCreate,
            onDismiss = { showSheet = false },
        )
    }
}
