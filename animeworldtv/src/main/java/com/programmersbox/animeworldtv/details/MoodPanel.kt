package com.programmersbox.animeworldtv.details

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
 * @param onNew adds a "New mood" row
 * @param onSuggest adds a row that asks a model
 * @param suggesting the model is busy with that
 */
@Composable
internal fun MoodPanel(
    visible: Boolean,
    subtitle: String,
    chosen: List<String>,
    custom: List<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
    onNew: (() -> Unit)? = null,
    onSuggest: (() -> Unit)? = null,
    suggesting: Boolean = false,
) {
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
                ) { onToggle(mood) }
            } + listOfNotNull(
                onNew?.let { TvPanelItem("new", "New mood", icon = Icons.Default.Add, closes = false, onClick = it) },
                onSuggest?.let {
                    TvPanelItem(
                        key = "suggest",
                        title = if (suggesting) "Choosing moods…" else "Suggest moods",
                        icon = Icons.Default.AutoAwesome,
                        closes = false,
                    ) { if (!suggesting) it() }
                },
            ),
        onDismiss = onDismiss,
    )
}

/** Asks for the name of a mood. [onCreate] never gets one that nothing would be left of. */
@Composable
internal fun NewMoodPanel(visible: Boolean, onCreate: (String) -> Unit, onDismiss: () -> Unit) = TvTextPanel(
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
