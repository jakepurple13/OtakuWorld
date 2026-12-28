package com.programmersbox.animeworldtv.details

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvTextPanel
import com.programmersbox.kmpuiviews.domain.moodtags.Moods
import com.programmersbox.kmpuiviews.presentation.components.moodLabel
import com.programmersbox.sharedcomponents.notifier.InAppNotifier

/**
 * The moods of a title or a list. Stays open, because there can be several.
 *
 * @param custom the user's own moods, those of other titles too
 * @param onCreate adds a "New mood" row, which asks for the name first
 * @param onSuggest adds a row that asks a model
 * @param suggesting the model is busy with that
 * @param onStopSuggest when the panel closes, or its page goes
 */
@Composable
internal fun MoodPanel(
    visible: Boolean,
    subtitle: String,
    chosen: List<String>,
    custom: List<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
    onCreate: ((String) -> Unit)? = null,
    onSuggest: (() -> Unit)? = null,
    suggesting: Boolean = false,
    onStopSuggest: () -> Unit = {},
) {
    val stop by rememberUpdatedState(onStopSuggest)
    DisposableEffect(visible) {
        onDispose { if (visible) stop() }
    }
    var suggestion by remember(visible) { mutableStateOf<MoodSuggestion?>(null) }
    var naming by remember(visible) { mutableStateOf(false) }
    // A mood of the user's own that nothing else has would leave the panel when it is switched off
    val seen = remember(visible) { mutableSetOf<String>() }
    seen += custom + chosen
    TvPanel(
        visible = visible,
        title = "Moods",
        subtitle = subtitle,
        items = (Moods.builtIn + seen.sortedBy { it.lowercase() })
            .distinctBy { it.lowercase() }
            .map { mood ->
                TvPanelItem(
                    key = "mood:${mood.lowercase()}",
                    title = moodLabel(mood),
                    checked = chosen.any { it.equals(mood, ignoreCase = true) },
                    closes = false,
                ) {
                    suggestion?.byHand?.add(mood.lowercase())
                    onToggle(mood)
                }
            } + listOfNotNull(
                onCreate?.let { TvPanelItem("new", "New mood", icon = Icons.Default.Add, closes = false) { naming = true } },
                suggestItem(onSuggest, suggesting, chosen, suggestion, visible) {
                    suggestion = MoodSuggestion(before = chosen)
                    onSuggest?.invoke()
                },
            ),
        onDismiss = onDismiss,
    )
    // Over the panel above, which then shows the new mood
    if (onCreate != null) NewMoodPanel(
        visible = naming,
        onCreate = { name ->
            Moods.cleanCustom(name)?.let { suggestion?.byHand?.add(it.lowercase()) }
            onCreate(name)
        },
        onDismiss = { naming = false },
    )
}

/** What a model was asked for, to tell its moods from the others. */
private class MoodSuggestion(before: List<String>) {
    /** Lowercase. */
    val byHand = before.mapTo(mutableSetOf()) { it.lowercase() }

    /** What it added. Null until something has come. */
    var added: Set<String>? = null
}

/** Null until a model can suggest something. From then on it stays until the panel closes, or focus would leave it for another row. */
@Composable
private fun suggestItem(
    onSuggest: (() -> Unit)?,
    suggesting: Boolean,
    chosen: List<String>,
    suggestion: MoodSuggestion?,
    visible: Boolean,
    onClick: () -> Unit,
): TvPanelItem? {
    val wasShown = remember(visible) { booleanArrayOf(false) }
    if (onSuggest != null) wasShown[0] = true
    if (!wasShown[0]) return null
    if (suggestion != null && !suggesting && suggestion.added == null) {
        suggestion.added = (chosen.toSet() - chosen.filter { it.lowercase() in suggestion.byHand }).ifEmpty { null }
    }
    val added = chosen.filter { it in suggestion?.added.orEmpty() }
    val canAsk = onSuggest != null && !suggesting && added.isEmpty()
    return TvPanelItem(
        key = "suggest",
        title = when {
            suggesting -> "Choosing moods…"
            added.isNotEmpty() -> "Added: " + added.map { moodLabel(it) }.joinToString()
            else -> "Suggest moods"
        },
        detail = when {
            suggesting || canAsk || added.isNotEmpty() -> null
            chosen.isNotEmpty() -> "Only while no mood is chosen"
            else -> "Not possible right now"
        },
        icon = Icons.Default.AutoAwesome,
        closes = false,
        onClick = { if (canAsk) onClick() },
    )
}

/** Asks for the name of a mood. [onCreate] never gets one that nothing would be left of. */
@Composable
private fun NewMoodPanel(visible: Boolean, onCreate: (String) -> Unit, onDismiss: () -> Unit) = TvTextPanel(
    visible = visible,
    title = "New mood",
    subtitle = null,
    initial = "",
    button = "Add",
    singleLine = true,
    keyboard = KeyboardType.Text,
    onDone = { name ->
        if (Moods.cleanCustom(name) == null) "Type a name first." else {
            onCreate(name)
            null
        }
    },
    onDismiss = onDismiss,
    placeholder = "Name",
    icon = Icons.Default.Add,
)

internal fun InAppNotifier.sayNoMoods() = info("Couldn't suggest moods", key = "noMoods")
