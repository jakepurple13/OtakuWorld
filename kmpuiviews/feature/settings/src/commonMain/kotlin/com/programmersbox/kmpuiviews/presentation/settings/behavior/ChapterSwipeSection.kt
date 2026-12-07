package com.programmersbox.kmpuiviews.presentation.settings.behavior

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.SwipeLeft
import androidx.compose.material.icons.filled.SwipeRight
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.DetailsChapterSwipeBehavior
import com.programmersbox.datastore.DetailsChapterSwipeBehaviorHandle
import com.programmersbox.kmpuiviews.presentation.components.ChapterSwipeBackground
import com.programmersbox.datastore.NewSettingsHandling
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.swipe_demo_hint
import otakuworld.kmpuiviews.generated.resources.swipe_demo_title
import otakuworld.kmpuiviews.generated.resources.swipe_demo_title_episode
import otakuworld.kmpuiviews.generated.resources.swipe_left
import otakuworld.kmpuiviews.generated.resources.swipe_mark_read
import otakuworld.kmpuiviews.generated.resources.swipe_mark_watched
import otakuworld.kmpuiviews.generated.resources.swipe_nothing
import otakuworld.kmpuiviews.generated.resources.swipe_read
import otakuworld.kmpuiviews.generated.resources.swipe_right
import otakuworld.kmpuiviews.generated.resources.swipe_watch

/** A card with a live swipe demo row and a picker per swipe direction. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterSwipeSection(handling: NewSettingsHandling, sourceType: String) {
    var behavior by handling.detailsChapterSwipeBehavior.rememberPreference()
    val startToEnd = behavior.detailsChapterSwipeBehaviorStartToEnd
    val endToStart = behavior.detailsChapterSwipeBehaviorEndToStart
    val isAnime = sourceType == "anime"

    ElevatedCard(Modifier.padding(horizontal = 16.dp)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            SwipeDemoRow(
                title = stringResource(if (isAnime) Res.string.swipe_demo_title_episode else Res.string.swipe_demo_title),
                startToEnd = startToEnd,
                endToStart = endToStart,
            )

            SwipePicker(
                label = stringResource(Res.string.swipe_right),
                icon = Icons.Default.SwipeRight,
                selected = startToEnd,
                isAnime = isAnime,
                onSelect = { behavior = behavior.copy(detailsChapterSwipeBehaviorStartToEnd = it) },
            )
            SwipePicker(
                label = stringResource(Res.string.swipe_left),
                icon = Icons.Default.SwipeLeft,
                selected = endToStart,
                isAnime = isAnime,
                onSelect = { behavior = behavior.copy(detailsChapterSwipeBehaviorEndToStart = it) },
            )
        }
    }
}

@Composable
private fun behaviorLabel(behavior: DetailsChapterSwipeBehavior, isAnime: Boolean): String = stringResource(
    when (behavior) {
        DetailsChapterSwipeBehavior.Nothing -> Res.string.swipe_nothing
        DetailsChapterSwipeBehavior.MarkAsRead -> if (isAnime) Res.string.swipe_mark_watched else Res.string.swipe_mark_read
        DetailsChapterSwipeBehavior.Read -> if (isAnime) Res.string.swipe_watch else Res.string.swipe_read
    }
)

// Same background as the details chapter row; confirmValueChange = false so the row always springs back.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeDemoRow(
    title: String,
    startToEnd: DetailsChapterSwipeBehavior,
    endToStart: DetailsChapterSwipeBehavior,
) {
    val dismissState = rememberSwipeToDismissBoxState(confirmValueChange = { false })
    val behavior = DetailsChapterSwipeBehaviorHandle(
        detailsChapterSwipeBehaviorStartToEnd = startToEnd,
        detailsChapterSwipeBehaviorEndToStart = endToStart,
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = startToEnd != DetailsChapterSwipeBehavior.Nothing,
        enableDismissFromEndToStart = endToStart != DetailsChapterSwipeBehavior.Nothing,
        backgroundContent = { ChapterSwipeBackground(dismissState, behavior, updatedIsRead = false) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Icon(Icons.Default.DragIndicator, null)
                Column {
                    Text(title)
                    Text(
                        stringResource(Res.string.swipe_demo_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SwipePicker(
    label: String,
    icon: ImageVector,
    selected: DetailsChapterSwipeBehavior,
    isAnime: Boolean,
    onSelect: (DetailsChapterSwipeBehavior) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(start = 2.dp, top = 4.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val options = DetailsChapterSwipeBehavior.entries.map { it to behaviorLabel(it, isAnime) }
    ButtonGroup(overflowIndicator = {}) {
        options.forEach { (option, optionLabel) ->
            toggleableItem(
                checked = option == selected,
                onCheckedChange = { if (it) onSelect(option) },
                label = optionLabel,
            )
        }
    }
}
