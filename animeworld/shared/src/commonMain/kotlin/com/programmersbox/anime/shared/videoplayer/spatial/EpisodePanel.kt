package com.programmersbox.anime.shared.videoplayer.spatial

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.episodeload.EpisodeLoadState
import com.programmersbox.anime.shared.gridItemKeys
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.ScrollBar

/** How many rows are above the current episode when the list opens. */
private const val RowsAbove = 2

/** For [EpisodePanel], opened at [current]. */
internal fun episodeListState(show: KmpInfoModel, current: KmpChapterModel) =
    LazyListState((show.chapters.indexOfFirst { it.isSameAs(current) } - RowsAbove).coerceAtLeast(0))

/** Sources may give several episodes the same link. The date may differ if [other] comes from History. */
private fun KmpChapterModel.isSameAs(other: KmpChapterModel) = url == other.url && name == other.name

private fun KmpChapterModel.isIn(load: EpisodeLoadState) = url == load.episodeUrl && name == load.episodeName

/**
 * The episodes of [show] in the order of Details, for a panel beside the screen.
 *
 * @param loading the episode that is loading. None can be picked until it is null again.
 * @param listState from [episodeListState]. Keep it in the screen: what a panel in space remembers is lost.
 * @param isStopping whether the one that is loading was cancelled and its source hasn't noticed yet
 */
@Composable
fun EpisodePanel(
    show: KmpInfoModel,
    current: KmpChapterModel,
    watchedUrls: Set<String>,
    loading: EpisodeLoadState?,
    listState: LazyListState,
    onPlay: (KmpChapterModel) -> Unit,
    modifier: Modifier = Modifier,
    isStopping: Boolean = false,
) {
    val keys = remember(show) { gridItemKeys(show.chapters.map { it.url }) }
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column {
            Text(
                show.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
            Box {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(show.chapters, key = { index, _ -> keys[index] }) { _, episode ->
                        val isCurrent = episode.isSameAs(current)
                        val isLoading = loading != null && episode.isIn(loading)
                        EpisodeRow(
                            episode = episode,
                            isCurrent = isCurrent,
                            isWatched = episode.url in watchedUrls,
                            isLoading = isLoading,
                            isStopping = isLoading && isStopping,
                            enabled = loading == null,
                            onClick = { if (!isCurrent) onPlay(episode) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                ScrollBar(listState)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EpisodeRow(
    episode: KmpChapterModel,
    isCurrent: Boolean,
    isWatched: Boolean,
    isLoading: Boolean,
    isStopping: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        selected = isCurrent,
        onClick = onClick,
        enabled = enabled,
        overlineContent = (if (isStopping) "Still stopping" else episode.uploaded)
            .takeIf { it.isNotEmpty() }
            ?.let { line -> { Text(line) } },
        leadingContent = if (isCurrent) {
            { Icon(Icons.Default.PlayArrow, contentDescription = "Playing", tint = MaterialTheme.colorScheme.primary) }
        } else null,
        trailingContent = when {
            isLoading -> {
                { LoadingIndicator(Modifier.size(24.dp).semantics { contentDescription = "Loading" }) }
            }

            isWatched -> {
                { Icon(Icons.Default.Check, contentDescription = "Watched", tint = MaterialTheme.colorScheme.primary) }
            }

            else -> null
        },
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            // Keeps the current one marked while another one loads
            disabledContainerColor = with(MaterialTheme.colorScheme) { if (isCurrent) secondaryContainer else surfaceContainer },
        ),
        modifier = modifier,
    ) { Text(episode.name, style = MaterialTheme.typography.bodyLarge) }
}
