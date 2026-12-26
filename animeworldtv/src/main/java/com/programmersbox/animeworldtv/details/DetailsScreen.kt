package com.programmersbox.animeworldtv.details

import android.content.SharedPreferences
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.animeworldtv.shell.GoBackMessage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvCover
import com.programmersbox.animeworldtv.ui.TvCoverBackground
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.presentation.details.DetailState
import com.programmersbox.kmpuiviews.presentation.details.DetailsViewModel
import com.programmersbox.kmpuiviews.presentation.details.OtherSourceRow
import com.programmersbox.kmpuiviews.presentation.details.OtherSourceStatus
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuImageElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.customSharedElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.sharedItemKey
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private val AboutWidth = 440.dp
private val DetailsCoverShape = RoundedCornerShape(12.dp)

// Focus keys. Those of the lists have a prefix, so they can't be one of these.
private const val PLAY = "play"
private const val FAVORITE = "favorite"
private const val MORE = "more"
private const val REFRESH = "refresh"
private const val RETRY = "retry"
private const val SEARCH = "search"

/**
 * What Details shows.
 *
 * @param item the title as it was in the list it was opened from
 * @param info null until the source has answered
 * @param cover the cover that list had already loaded
 * @param watched the URLs of the watched episodes
 * @param positions where the started episodes were left, in milliseconds by URL
 * @param refreshing the source is asked again
 * @param failed the source didn't answer, and there is nothing older to show
 * @param otherSources what the search for this title in other sources has so far. Null when there was none.
 */
data class DetailsUi(
    val item: KmpItemModel,
    val info: KmpInfoModel? = null,
    val cover: ImageBitmap? = null,
    val description: String = "",
    val favorite: Boolean = false,
    val watched: Set<String> = emptySet(),
    val positions: Map<String, Long> = emptyMap(),
    val refreshing: Boolean = false,
    val failed: Boolean = false,
    val otherSources: List<OtherSourceRow>? = null,
)

class DetailsActions(
    val play: (KmpChapterModel) -> Unit,
    val toggleFavorite: () -> Unit,
    val markAs: (KmpChapterModel, watched: Boolean) -> Unit,
    val markAllWatched: (List<KmpChapterModel>) -> Unit,
    val refresh: () -> Unit,
    val searchOtherSources: () -> Unit,
    val open: (KmpItemModel) -> Unit,
)

/** One title and its episodes. */
@Composable
fun DetailsScreen(viewModel: DetailsViewModel) {
    val item = viewModel.itemModel
    if (item == null) {
        GoBackMessage("The extension for this title isn't installed")
        return
    }
    val genericInfo = koinInject<KmpGenericInfo>()
    val navActions = LocalNavActions.current
    val actions = remember(viewModel, genericInfo, navActions) {
        DetailsActions(
            play = { episode ->
                val info = viewModel.info
                // Not the page's own scope: the page may be gone before the player has everything
                if (info != null) viewModel.viewModelScope.launch(Dispatchers.IO) {
                    genericInfo.chapterOnClick(episode, info.chapters, info, navActions)
                }
            },
            toggleFavorite = {
                (viewModel.currentState as? DetailState.Success)?.let { viewModel.favoriteAction(it.action) }
            },
            markAs = viewModel::markAs,
            markAllWatched = { viewModel.markChaptersAs(it, read = true) },
            refresh = viewModel::refresh,
            searchOtherSources = viewModel::searchOtherSources,
            open = { navActions.replaceDetails(it, OpenedFrom.DETAILS) },
        )
    }
    val info = viewModel.info
    val watched by remember(viewModel) { derivedStateOf { viewModel.chapters.mapTo(mutableSetOf()) { it.url } } }
    DetailsContent(
        ui = DetailsUi(
            item = item,
            info = info,
            cover = viewModel.handedOffCover,
            description = viewModel.description,
            favorite = viewModel.favoriteListener,
            watched = watched,
            positions = rememberPositions(info),
            refreshing = viewModel.isRefreshing,
            failed = viewModel.currentState is DetailState.Error,
            otherSources = viewModel.otherSources,
        ),
        actions = actions,
    )
}

/** The saved positions of the show's episodes. The player may still save one while this page is already back. */
@Composable
private fun rememberPositions(info: KmpInfoModel?): Map<String, Long> {
    val context = LocalContext.current
    val saved = remember(context) { context.streamPositions() }
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(saved) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> changes++ }
        saved.registerOnSharedPreferenceChangeListener(listener)
        onDispose { saved.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return remember(info, saved, changes) {
        info?.chapters.orEmpty().associate { it.url to saved.getLong(it.url, 0) }.filterValues { it > 0 }
    }
}

private enum class Body { Loading, Episodes, NoEpisodes, Failed }

@Composable
internal fun DetailsContent(ui: DetailsUi, actions: DetailsActions) {
    val body = when {
        ui.info != null -> if (ui.info.chapters.isEmpty()) Body.NoEpisodes else Body.Episodes
        ui.failed -> Body.Failed
        else -> Body.Loading
    }
    val memory = rememberTvFocusMemory()
    val episodes = rememberEpisodeListState(ui, memory)
    val found = remember(ui.otherSources) { foundElsewhere(ui.otherSources.orEmpty()) }
    val buttons = remember(body, ui.otherSources == null) {
        when (body) {
            // It turns into the real one, so focus has nowhere to go when the episodes arrive
            Body.Loading -> listOf(PLAY)
            Body.Episodes -> listOf(PLAY, FAVORITE, MORE)
            Body.NoEpisodes -> listOf(FAVORITE, MORE)
            Body.Failed -> if (ui.otherSources == null) listOf(RETRY, SEARCH) else listOf(RETRY)
        }
    }
    var moreOpen by remember { mutableStateOf(false) }
    var descriptionOpen by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf<Int?>(null) }

    fun toTheOtherColumn(): Boolean = when (body) {
        Body.Loading -> false
        Body.Episodes -> episodes.focusEpisode()
        Body.NoEpisodes -> memory.moveTo(REFRESH)
        Body.Failed -> found.isNotEmpty() && memory.moveTo(foundKey(found.first()))
    }

    Box(Modifier.fillMaxSize()) {
        TvCoverBackground(ui.item.imageUrl, ui.item.extras, image = ui.cover)
        Row(
            // The gap and the end are smaller by what the lists need for a focused row to grow
            horizontalArrangement = Arrangement.spacedBy(36.dp - RowGrowth),
            modifier = Modifier
                .fillMaxSize()
                .padding(start = TvSizes.SafeX, top = TvSizes.SafeY, end = TvSizes.SafeX - RowGrowth),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.width(AboutWidth),
            ) {
                Header(ui)
                if (body == Body.Failed) {
                    Column {
                        Text(
                            "Couldn't load from ${ui.item.source.displayName}",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            "The site may be down, or the TV may be offline.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (ui.description.isNotEmpty()) {
                    Text(
                        ui.description,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        // To the right thing in the other column. Left needs no help: the last button is the nearest.
                        .onKeyEvent {
                            it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight &&
                                memory.lastKey == buttons.last() && toTheOtherColumn()
                        }
                        .column(),
                ) {
                    if (PLAY in buttons) {
                        val resume = episodes.resume
                        TvButton(
                            text = when {
                                resume == null -> "Loading episodes"
                                resume.positionMs > 0 -> "Resume episode ${resume.index + 1}"
                                else -> "Play episode ${resume.index + 1}"
                            },
                            icon = Icons.Default.PlayArrow,
                            primary = true,
                            onClick = { resume?.let { actions.play(it.episode) } },
                            modifier = Modifier.weight(1f, fill = false).focusMemory(memory, PLAY),
                        )
                    }
                    if (RETRY in buttons) {
                        TvButton(
                            text = if (ui.refreshing) "Trying again…" else "Try again",
                            icon = Icons.Default.Refresh,
                            primary = true,
                            onClick = actions.refresh,
                            modifier = Modifier.focusMemory(memory, RETRY),
                        )
                    }
                    if (SEARCH in buttons) {
                        TvButton(
                            text = "Search other sources",
                            icon = Icons.Default.Search,
                            onClick = actions.searchOtherSources,
                            modifier = Modifier.focusMemory(memory, SEARCH),
                        )
                    }
                    if (FAVORITE in buttons) {
                        TvButton(
                            text = if (ui.favorite) "In favorites" else "Favorite",
                            icon = if (ui.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            onClick = actions.toggleFavorite,
                            modifier = Modifier.focusMemory(memory, FAVORITE),
                        )
                    }
                    if (MORE in buttons) {
                        TvButton(
                            text = null,
                            icon = Icons.Default.MoreHoriz,
                            onClick = { moreOpen = true },
                            modifier = Modifier
                                .focusMemory(memory, MORE)
                                .semantics { contentDescription = "More" },
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight().column()) {
                when (body) {
                    Body.Loading -> LoadingEpisodes()
                    Body.Episodes -> EpisodeList(episodes, ui, actions.play, onHold = { held = it })
                    Body.NoEpisodes -> NoEpisodes(actions.refresh, Modifier.focusMemory(memory, REFRESH))
                    Body.Failed -> OtherSources(ui.otherSources, found, memory, actions.open)
                }
            }
        }

        EpisodePanel(held, episodes.episodes, ui, actions, onDismiss = { held = null })
        MorePanel(
            visible = moreOpen,
            title = ui.item.title,
            episodes = episodes.episodes,
            actions = actions,
            onReadDescription = { descriptionOpen = true },
            onDismiss = { moreOpen = false },
        )
        DescriptionPanel(descriptionOpen, ui.item.title, ui.description, onDismiss = { descriptionOpen = false })
    }

    RestoreFocus(
        memory = memory,
        keys = remember(body, buttons, episodes.focusKeys, found) {
            buttons + when (body) {
                Body.Loading -> emptyList()
                Body.Episodes -> episodes.focusKeys
                Body.NoEpisodes -> listOf(REFRESH)
                Body.Failed -> found.map(::foundKey)
            }
        },
        first = if (body == Body.NoEpisodes) REFRESH else buttons.first(),
    )
}

internal fun foundKey(source: OtherSourceRow) = "found:${source.serviceName}"

/** The sources that have the title. Two sources with one name are one, because a title is opened by its source's name. */
private fun foundElsewhere(sources: List<OtherSourceRow>) =
    sources.filter { it.status == OtherSourceStatus.Found && it.items.isNotEmpty() }.distinctBy { it.serviceName }

/** Up and Down don't leave it. They would go to whatever happens to be that high in the other column. */
private fun Modifier.column() = this
    .focusProperties {
        onExit = {
            if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                cancelFocusChange()
            }
        }
    }
    .focusGroup()

/** The cover with the title and what the source says about it. */
@Composable
private fun Header(ui: DetailsUi) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Bottom) {
        Box(
            Modifier
                .customSharedElement(OtakuImageElement(ui.item.sharedItemKey()))
                .size(120.dp, 178.dp)
                .clip(DetailsCoverShape)
        ) {
            if (ui.cover != null) {
                Image(ui.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                TvCover(ui.item.imageUrl, ui.item.extras, Modifier.fillMaxSize())
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                ui.item.title,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (!ui.info?.genres.isNullOrEmpty()) {
                Text(
                    ui.info.genres.joinToString(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = dim,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val source = ui.item.source.displayName
            val count = ui.info?.chapters?.size
            Text(
                when {
                    count == null -> source
                    ui.refreshing -> "Refreshing from $source…"
                    count == 1 -> "$source, 1 episode"
                    else -> "$source, $count episodes"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = dim,
            )
        }
    }
}
