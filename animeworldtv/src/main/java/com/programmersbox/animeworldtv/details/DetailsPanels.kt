package com.programmersbox.animeworldtv.details

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelFrame
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.kmpmodels.KmpChapterModel
import kotlinx.coroutines.launch

/** What holding OK on an episode offers. Open while [held] isn't null, which is an index in [episodes]. */
@Composable
internal fun EpisodePanel(
    held: Int?,
    episodes: List<KmpChapterModel>,
    ui: DetailsUi,
    actions: DetailsActions,
    onDismiss: () -> Unit,
) {
    val episode = held?.let(episodes::getOrNull)
    val watched = episode?.url in ui.watched
    TvPanel(
        visible = episode != null,
        title = episode?.name.orEmpty(),
        subtitle = episode?.status(ui),
        items = if (episode == null) emptyList() else buildList {
            add(TvPanelItem("play", "Play", icon = Icons.Default.PlayArrow) { actions.play(episode) })
            add(
                TvPanelItem(
                    key = "watched",
                    title = if (watched) "Mark as not watched" else "Mark as watched",
                    icon = if (watched) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                ) { actions.markAs(episode, !watched) }
            )
            val bookmarked = episode.url in ui.bookmarks
            add(
                TvPanelItem(
                    key = "bookmark",
                    title = if (bookmarked) "Remove bookmark" else "Bookmark",
                    icon = if (bookmarked) Icons.Default.BookmarkRemove else Icons.Default.BookmarkAdd,
                ) { actions.setBookmark(episode, !bookmarked) }
            )
            if (held > 0) {
                add(
                    TvPanelItem("before", "Mark all before as watched", icon = Icons.Default.DoneAll) {
                        actions.markAllWatched(episodes.take(held))
                    }
                )
            }
        },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun MorePanel(
    visible: Boolean,
    title: String,
    updatesOff: Boolean?,
    episodes: List<KmpChapterModel>,
    actions: DetailsActions,
    onReadDescription: () -> Unit,
    onMoods: () -> Unit,
    onDismiss: () -> Unit,
) {
    TvPanel(
        visible = visible,
        title = "More",
        subtitle = title,
        items = buildList {
            add(TvPanelItem("description", "Read description", icon = Icons.AutoMirrored.Filled.Notes, onClick = onReadDescription))
            add(TvPanelItem("refresh", "Refresh from source", icon = Icons.Default.Refresh, onClick = actions.refresh))
            // Only for favorites
            if (updatesOff != null) {
                add(TvPanelItem("moods", "Moods", icon = Icons.Default.Mood, onClick = onMoods))
                add(
                    TvPanelItem(
                        key = "updates",
                        title = if (updatesOff) "Show in updates" else "Hide from updates",
                        icon = if (updatesOff) Icons.Default.Notifications else Icons.Default.NotificationsOff,
                        // Nothing else says that it worked
                        closes = false,
                    ) { actions.setUpdatesOff(!updatesOff) }
                )
            }
            if (episodes.isNotEmpty()) {
                add(
                    TvPanelItem("watched", "Mark all as watched", icon = Icons.Default.DoneAll) {
                        actions.markAllWatched(episodes)
                    }
                )
            }
        },
        onDismiss = onDismiss,
    )
}

/** The whole description. */
@Composable
internal fun DescriptionPanel(visible: Boolean, title: String, description: String, onDismiss: () -> Unit) {
    TvPanelFrame(visible, title, subtitle = null, onDismiss = onDismiss) {
        PanelText(description, Modifier.weight(1f), bottomPadding = TvSizes.SafeY)
    }
}

/** Text that Up and Down scroll. At its ends they go on to what is above or below it. Without a need to scroll it can't have focus. */
@Composable
internal fun PanelText(text: String, modifier: Modifier = Modifier, bottomPadding: Dp = 0.dp) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = modifier
            .onKeyEvent {
                val direction = when (it.key) {
                    Key.DirectionDown -> 1
                    Key.DirectionUp -> -1
                    else -> return@onKeyEvent false
                }
                if (if (direction > 0) !scroll.canScrollForward else !scroll.canScrollBackward) return@onKeyEvent false
                if (it.type == KeyEventType.KeyDown) {
                    scope.launch { scroll.animateScrollBy(direction * scroll.viewportSize / 3f) }
                }
                true
            }
            .focusProperties { canFocus = scroll.canScrollForward || scroll.canScrollBackward }
            .focusable()
            .verticalScroll(scroll)
            .padding(bottom = bottomPadding),
    )
}
