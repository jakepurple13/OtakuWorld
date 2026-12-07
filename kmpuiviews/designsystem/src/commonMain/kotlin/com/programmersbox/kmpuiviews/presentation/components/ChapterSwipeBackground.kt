package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.DetailsChapterSwipeBehavior
import com.programmersbox.datastore.DetailsChapterSwipeBehaviorHandle

/** Swipe hint behind a chapter row. Shared by the details list and the settings swipe demo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterSwipeBackground(
    dismissState: SwipeToDismissBoxState,
    swipeBehavior: DetailsChapterSwipeBehaviorHandle,
    updatedIsRead: Boolean,
) {
    val direction = dismissState.dismissDirection
    // Only build the swipe hint while a swipe is happening; every row composes this otherwise
    if (direction == SwipeToDismissBoxValue.Settled) return
    val alignment = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
        SwipeToDismissBoxValue.EndToStart -> Alignment.CenterEnd
        else -> Alignment.Center
    }

    fun iconSwipeBehavior(behavior: DetailsChapterSwipeBehavior) = when (behavior) {
        DetailsChapterSwipeBehavior.MarkAsRead -> Icons.Default.Check
        DetailsChapterSwipeBehavior.Read -> Icons.Default.PlayArrow
        DetailsChapterSwipeBehavior.Nothing -> Icons.Default.Cancel
    }

    val icon = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> iconSwipeBehavior(swipeBehavior.detailsChapterSwipeBehaviorStartToEnd)
        SwipeToDismissBoxValue.EndToStart -> iconSwipeBehavior(swipeBehavior.detailsChapterSwipeBehaviorEndToStart)
        else -> Icons.Default.Cancel
    }
    val scale by animateFloatAsState(
        if (dismissState.targetValue == SwipeToDismissBoxValue.Settled) 0.75f else 2f,
        label = ""
    )

    fun textSwipeBehavior(behavior: DetailsChapterSwipeBehavior) = when (behavior) {
        DetailsChapterSwipeBehavior.MarkAsRead -> if (updatedIsRead) "Mark as unread" else "Mark as read"
        DetailsChapterSwipeBehavior.Read -> "Read"
        DetailsChapterSwipeBehavior.Nothing -> "Cancel"
    }

    val textIndication = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> textSwipeBehavior(swipeBehavior.detailsChapterSwipeBehaviorStartToEnd)
        SwipeToDismissBoxValue.EndToStart -> textSwipeBehavior(swipeBehavior.detailsChapterSwipeBehaviorEndToStart)
        else -> "Cancel"

    }

    Box(
        contentAlignment = alignment,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .background(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = CircleShape
                )
                .padding(16.dp)
        ) {
            Text(textIndication)
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
            )
        }
    }
}
