package com.programmersbox.kmpuiviews.presentation.components.moods

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.moodLabel
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.mood_more

/** A small soft pill for one mood; [shared] tints it to show it is shared with the title being added. */
@Composable
fun MoodPill(mood: String, shared: Boolean, modifier: Modifier = Modifier) {
    val container by animateColorAsState(
        if (shared) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    )
    val content by animateColorAsState(
        if (shared) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    )
    Pill(moodLabel(mood), container, content, modifier)
}

@Composable
private fun Pill(text: String, container: Color, content: Color, modifier: Modifier) {
    Surface(
        color = container,
        contentColor = content,
        shape = CircleShape,
        modifier = modifier.height(20.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

/** One row of up to [max] pills, the [shared] ones first, then a "+n" pill for the rest. */
@Composable
fun MoodPills(
    moods: List<String>,
    shared: List<String> = emptyList(),
    max: Int,
    modifier: Modifier = Modifier,
) {
    val (visible, overflow) = pillOrder(moods, shared, max)
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        visible.forEach { mood ->
            MoodPill(mood, shared.any { it.equals(mood, ignoreCase = true) })
        }
        if (overflow > 0) {
            Pill(
                stringResource(Res.string.mood_more, overflow),
                MaterialTheme.colorScheme.surfaceContainerHighest,
                MaterialTheme.colorScheme.onSurfaceVariant,
                Modifier,
            )
        }
    }
}

/** The moods to show, shared ones first, and how many were left out. */
internal fun pillOrder(moods: List<String>, shared: List<String>, max: Int): Pair<List<String>, Int> {
    val (first, rest) = moods.partition { mood -> shared.any { it.equals(mood, ignoreCase = true) } }
    val ordered = first + rest
    return ordered.take(max) to (ordered.size - max).coerceAtLeast(0)
}
