package com.programmersbox.animeworldtv.details

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import kotlinx.coroutines.launch

/** What holding OK on an episode offers. Open while [held] isn't null, which is an index in [episodes]. */
@Composable
internal fun EpisodePanel(
    held: Int?,
    episodes: List<KmpChapterModel>,
    ui: DetailsUi,
    actions: DetailsActions,
    onDeleteDownload: (KmpChapterModel) -> Unit,
    onDismiss: () -> Unit,
) {
    val episode = held?.let(episodes::getOrNull)
    // Not how far it is
    val download by remember(episode, ui.downloads) {
        derivedStateOf {
            when (val state = ui.downloads[episode?.url]) {
                is ChapterDownloadUiState.Downloading -> ChapterDownloadUiState.Queued
                else -> state ?: ChapterDownloadUiState.None
            }
        }
    }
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
            when (download) {
                ChapterDownloadUiState.None ->
                    add(TvPanelItem("download", "Download", icon = Icons.Default.Download) { actions.download(episode) })

                ChapterDownloadUiState.Downloaded -> {
                    // First, because focus goes there from "Cancel download" when the download finishes
                    add(TvPanelItem("playDownload", "Play the download", icon = Icons.Default.DownloadDone) { actions.playDownload(episode) })
                    add(TvPanelItem("deleteDownload", "Delete the download", icon = Icons.Default.Delete) { onDeleteDownload(episode) })
                }

                else ->
                    add(TvPanelItem("cancelDownload", "Cancel download", icon = Icons.Default.Close) { actions.cancelDownload(episode) })
            }
        },
        onDismiss = onDismiss,
    )
}

/** Asks once more. Open while [subtitle], which says what is deleted, isn't null. */
@Composable
internal fun DeleteDownloadPanel(subtitle: String?, onDelete: () -> Unit, onDismiss: () -> Unit) = TvPanel(
    visible = subtitle != null,
    title = "Delete this download?",
    subtitle = subtitle,
    items = listOf(
        TvPanelItem("cancel", "Cancel", icon = Icons.Default.Close) {},
        TvPanelItem("delete", "Delete", icon = Icons.Default.Delete, onClick = onDelete),
    ),
    onDismiss = onDismiss,
)

@Composable
internal fun MorePanel(
    visible: Boolean,
    title: String,
    updatesOff: Boolean?,
    incognito: TitleIncognito,
    episodes: List<KmpChapterModel>,
    actions: DetailsActions,
    onReadDescription: () -> Unit,
    onSummarize: (() -> Unit)?,
    onMoods: () -> Unit,
    onOpenOnPhone: () -> Unit,
    onDismiss: () -> Unit,
) {
    TvPanel(
        visible = visible,
        title = "More",
        subtitle = title,
        items = buildList {
            add(TvPanelItem("description", "Read description", icon = Icons.AutoMirrored.Filled.Notes, onClick = onReadDescription))
            add(TvPanelItem("refresh", "Refresh from source", icon = Icons.Default.Refresh, onClick = actions.refresh))
            add(TvPanelItem("phone", "Open on phone", icon = Icons.Default.QrCode, onClick = onOpenOnPhone))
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
            // A title of an incognito source can't be taken out of it
            if (incognito != TitleIncognito.Source) {
                val on = incognito == TitleIncognito.Title
                add(
                    TvPanelItem(
                        key = "incognito",
                        title = if (on) "Turn off incognito" else "Make incognito",
                        detail = if (on) null else "Not kept in History or Continue watching, and not marked as watched",
                        icon = if (on) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    ) { actions.setIncognito(!on) }
                )
            }
            // Last, because it can come later than the others
            if (onSummarize != null) {
                add(TvPanelItem("summary", "Short summary", icon = Icons.Default.AutoAwesome, onClick = onSummarize))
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
