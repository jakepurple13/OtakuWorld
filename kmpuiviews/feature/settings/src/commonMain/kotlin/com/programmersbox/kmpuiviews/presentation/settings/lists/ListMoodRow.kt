package com.programmersbox.kmpuiviews.presentation.settings.lists

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoods
import com.programmersbox.kmpuiviews.presentation.components.ai.Spark
import com.programmersbox.kmpuiviews.presentation.components.ai.aiShimmer
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.presentation.components.customMoodOutline
import com.programmersbox.kmpuiviews.presentation.components.moodLabel
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodPickerSheet
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodPopEasing
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.list_moods_from_titles_hint
import otakuworld.kmpuiviews.generated.resources.moods_add
import otakuworld.kmpuiviews.generated.resources.moods_label
import otakuworld.kmpuiviews.generated.resources.moods_remove_action
import otakuworld.kmpuiviews.generated.resources.moods_remove_hint
import otakuworld.kmpuiviews.generated.resources.moods_sheet_title
import otakuworld.kmpuiviews.generated.resources.moods_suggest

private val SlotWidths = listOf(86.dp, 64.dp, 98.dp)

/** One chip in the row. Keyed by lowercase name so pinning a from-titles mood moves the same chip. */
private class MoodEntry(val mood: String, val pinned: Boolean, val count: Int?)

/**
 * The mood row under a list's description: pinned moods (filled), the common moods from its titles
 * (dashed, with a count; tap to pin), the ✦ chip when nothing is pinned, and ＋ for the picker.
 * Nothing shows for a locked list.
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
    // Moods present on first composition show as they are; ones that arrive later pop in
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { settled = true }
    var showSheet by remember { mutableStateOf(false) }

    val entries = moods.pinned.map { MoodEntry(it, true, null) } +
            moods.fromTitles.map { MoodEntry(it.mood, false, it.count) }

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
            val scope = this
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                entries.forEach { entry ->
                    key(entry.mood.lowercase()) {
                        val shown = remember {
                            MutableTransitionState(reducedMotion || !settled).apply { targetState = true }
                        }
                        AnimatedVisibility(
                            visibleState = shown,
                            enter = scaleIn(tween(420, easing = MoodPopEasing), initialScale = 0.6f) + fadeIn(tween(200)),
                        ) {
                            Box(Modifier.animateBounds(scope), contentAlignment = Alignment.Center) {
                                MoodChip(
                                    mood = entry.mood,
                                    pinned = entry.pinned,
                                    count = entry.count,
                                    onClick = { if (!entry.pinned) onPin(entry.mood) },
                                    onRemove = { onRemove(entry.mood) },
                                )
                            }
                        }
                    }
                }

                // Shimmering slots hold the places the AI's moods land in
                SlotWidths.forEachIndexed { i, width ->
                    key("slot-$i") {
                        val delay = 140 + i * 60
                        AnimatedVisibility(
                            visible = suggesting,
                            enter = expandHorizontally(tween(320, delay), expandFrom = Alignment.Start) + fadeIn(tween(220, delay)),
                            exit = shrinkHorizontally(tween(200)) + fadeOut(tween(150)),
                        ) {
                            Box(Modifier.animateBounds(scope)) {
                                Box(
                                    Modifier
                                        .padding(vertical = 4.dp)
                                        .size(width, 32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .aiShimmer()
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = canSuggest,
                    enter = scaleIn(tween(350, 200, MoodPopEasing), initialScale = 0.8f) + fadeIn(tween(200, 200)),
                    exit = shrinkHorizontally(tween(150)) + fadeOut(tween(150)),
                ) {
                    Box(Modifier.animateBounds(scope), contentAlignment = Alignment.Center) {
                        AssistChip(
                            onClick = onSuggest,
                            label = { Text(stringResource(Res.string.moods_suggest)) },
                            leadingIcon = { Spark(spinning = false, modifier = Modifier.size(16.dp)) },
                        )
                    }
                }

                Box(Modifier.animateBounds(scope), contentAlignment = Alignment.Center) {
                    AssistChip(
                        onClick = { showSheet = true },
                        label = { Text(stringResource(Res.string.moods_add)) },
                        leadingIcon = { Icon(Icons.Default.Add, null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = entries.isNotEmpty(),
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
            title = stringResource(Res.string.moods_sheet_title, listName),
            selected = moods.pinned,
            customMoods = customMoods,
            onToggle = onToggle,
            onCreate = onCreate,
            onDismiss = { showSheet = false },
        )
    }
}

/** Pinned fills and long-press removes; a from-titles mood is dashed with its count and tap pins it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MoodChip(mood: String, pinned: Boolean, count: Int?, onClick: () -> Unit, onRemove: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val removeLabel = stringResource(Res.string.moods_remove_action)
    val fill by animateColorAsState(
        if (pinned) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0f),
        tween(260),
    )
    val content = if (pinned) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = fill,
        contentColor = content,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .padding(vertical = 4.dp)
            .customMoodOutline(!pinned, MaterialTheme.colorScheme.outline)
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
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(moodLabel(mood), style = MaterialTheme.typography.labelLarge)
            if (!pinned && count != null) {
                Text(count.toString(), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}
