package com.programmersbox.animeworldtv.details

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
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
    episodes: List<KmpChapterModel>,
    actions: DetailsActions,
    onReadDescription: () -> Unit,
    onDismiss: () -> Unit,
) {
    TvPanel(
        visible = visible,
        title = "More",
        subtitle = title,
        items = buildList {
            add(TvPanelItem("description", "Read description", icon = Icons.Default.Notes, onClick = onReadDescription))
            add(TvPanelItem("refresh", "Refresh from source", icon = Icons.Default.Refresh, onClick = actions.refresh))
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

/** The whole description. Up and Down scroll it. */
@Composable
internal fun DescriptionPanel(visible: Boolean, title: String, description: String, onDismiss: () -> Unit) {
    TvPanelFrame(visible, title, subtitle = null, onDismiss = onDismiss) {
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        Text(
            description,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .weight(1f)
                .onKeyEvent {
                    val direction = when (it.key) {
                        Key.DirectionDown -> 1
                        Key.DirectionUp -> -1
                        else -> return@onKeyEvent false
                    }
                    if (it.type == KeyEventType.KeyDown) {
                        scope.launch { scroll.animateScrollBy(direction * scroll.viewportSize / 3f) }
                    }
                    true
                }
                .focusable()
                .verticalScroll(scroll)
                .padding(bottom = TvSizes.SafeY),
        )
    }
}
