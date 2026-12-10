package com.programmersbox.kmpuiviews.presentation.components.moods

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.moodtags.Moods
import com.programmersbox.kmpuiviews.presentation.components.customMoodOutline
import com.programmersbox.kmpuiviews.presentation.components.moodLabel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.moods_create
import otakuworld.kmpuiviews.generated.resources.moods_custom_hint
import otakuworld.kmpuiviews.generated.resources.moods_done
import otakuworld.kmpuiviews.generated.resources.moods_sheet_title
import otakuworld.kmpuiviews.generated.resources.moods_yours
import otakuworld.kmpuiviews.generated.resources.moods_yours_empty

/** The overshoot ease mood chips and pills pop in with. */
val MoodPopEasing = CubicBezierEasing(0.34f, 1.32f, 0.64f, 1f)

@Composable
private fun MoodFilterChip(mood: String, selected: Boolean, onClick: () -> Unit) {
    val custom = !Moods.isBuiltIn(mood)
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(moodLabel(mood)) },
        // Always present, so the chip's padding stays put while the check grows in and out
        leadingIcon = {
            AnimatedVisibility(
                visible = selected,
                enter = expandHorizontally(expandFrom = Alignment.Start) + scaleIn(spring(dampingRatio = 0.5f)) + fadeIn(),
                exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + scaleOut() + fadeOut(),
            ) {
                Icon(Icons.Default.Check, null, modifier = Modifier.size(FilterChipDefaults.IconSize))
            }
        },
        border = if (custom) BorderStroke(0.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0f)) else null,
        modifier = Modifier.customMoodOutline(custom, MaterialTheme.colorScheme.outline),
    )
}

/** A sheet to pick moods from the built-in set and the user's own, and to make new ones. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodPickerSheet(
    title: String,
    selected: List<String>,
    customMoods: List<String>,
    onToggle: (String) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val field = rememberTextFieldState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val isSelected = { mood: String -> selected.any { it.equals(mood, ignoreCase = true) } }
    val ownMoods = customMoods + selected.filterNot { mood ->
        Moods.isBuiltIn(mood) || customMoods.any { it.equals(mood, ignoreCase = true) }
    }
    // Moods made while the sheet is open pop in; the ones already there just show
    val shownAtOpen = remember { ownMoods.toSet() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(stringResource(Res.string.moods_sheet_title, title), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Moods.builtIn.forEach { mood ->
                    key(mood) { MoodFilterChip(mood, isSelected(mood)) { onToggle(mood) } }
                }
            }
            HorizontalDivider()
            // The user's own moods sit with the field that makes them
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.animateContentSize()
            ) {
                Text(
                    stringResource(Res.string.moods_yours).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (ownMoods.isEmpty()) {
                    Text(
                        stringResource(Res.string.moods_yours_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ownMoods.forEach { mood ->
                            key(mood) {
                                val shown = remember { MutableTransitionState(mood in shownAtOpen).apply { targetState = true } }
                                AnimatedVisibility(
                                    visibleState = shown,
                                    enter = scaleIn(tween(420, easing = MoodPopEasing), initialScale = 0.6f) + fadeIn(tween(200)),
                                ) {
                                    MoodFilterChip(mood, isSelected(mood)) { onToggle(mood) }
                                }
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        state = field,
                        placeholder = { Text(stringResource(Res.string.moods_custom_hint)) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            onCreate(field.text.toString())
                            field.clearText()
                        },
                        enabled = field.text.isNotBlank(),
                    ) { Text(stringResource(Res.string.moods_create)) }
                }
            }
            Button(
                // Slide the sheet away first, so the row's animation plays once the row is visible again
                onClick = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(stringResource(Res.string.moods_done))
            }
        }
    }
}
