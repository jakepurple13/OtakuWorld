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
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.search.FindTitle
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.shell.GoBackMessage
import com.programmersbox.animeworldtv.shell.goToOtherDetails
import com.programmersbox.animeworldtv.titles.AddToListPanel
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleQrPanel
import com.programmersbox.animeworldtv.titles.toTitleCard
import com.programmersbox.animeworldtv.ui.AiPanel
import com.programmersbox.animeworldtv.ui.QrChoice
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvCover
import com.programmersbox.animeworldtv.ui.TvCoverBackground
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvQrPanel
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.NotesDao
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.presentation.details.DetailState
import com.programmersbox.kmpuiviews.presentation.details.DetailsViewModel
import com.programmersbox.kmpuiviews.presentation.details.OtherSourceRow
import com.programmersbox.kmpuiviews.presentation.details.OtherSourceStatus
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuImageElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.customSharedElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.sharedItemKey
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private val AboutWidth = 440.dp
private val DetailsCoverShape = RoundedCornerShape(12.dp)

// Focus keys. Those of the lists have a prefix, so they can't be one of these.
private const val PLAY = "play"
private const val FAVORITE = "favorite"
private const val LIST = "list"
private const val FIND = "find"
private const val NOTES = "notes"
private const val TRANSLATE = "translate"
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
 * @param bookmarks the URLs of the bookmarked episodes
 * @param note null when there is none, and also until [noteLoaded]
 * @param updatesOff whether its new episodes are left out of the updates. Null when it isn't a favorite.
 * @param canTranslate whether there is a description, and something to translate it with
 * @param ownMoods the moods that the user made, those of other titles too
 * @param downloads the downloads and saved files, by the URL of the episode. It changes several times a second, so read it
 * where it is shown.
 * @param canSummarize whether a model can sum up the description
 * @param summary what it has written
 * @param startEpisode the URL of the episode that has focus first
 */
data class DetailsUi(
    val item: KmpItemModel,
    val info: KmpInfoModel? = null,
    val cover: ImageBitmap? = null,
    val coverColors: Boolean = true,
    val description: String = "",
    val favorite: Boolean = false,
    val watched: Set<String> = emptySet(),
    val positions: Map<String, Long> = emptyMap(),
    val refreshing: Boolean = false,
    val failed: Boolean = false,
    val otherSources: List<OtherSourceRow>? = null,
    val bookmarks: Set<String> = emptySet(),
    val note: String? = null,
    val noteLoaded: Boolean = true,
    val updatesOff: Boolean? = null,
    val canTranslate: Boolean = false,
    val translating: Boolean = false,
    val moods: List<String> = emptyList(),
    val ownMoods: List<String> = emptyList(),
    val downloads: Map<String, ChapterDownloadUiState> = emptyMap(),
    val startEpisode: String? = null,
    val incognito: TitleIncognito = TitleIncognito.No,
    val canSummarize: Boolean = false,
    val summary: AiTextState = AiTextState.Idle,
    val canSuggestMoods: Boolean = false,
    val suggestingMoods: Boolean = false,
)

/** Whether nothing is kept of what is watched: of this title, or of anything from its source. */
enum class TitleIncognito { No, Title, Source }

class DetailsActions(
    val play: (KmpChapterModel) -> Unit,
    val toggleFavorite: () -> Unit,
    val markAs: (KmpChapterModel, watched: Boolean) -> Unit,
    val markAllWatched: (List<KmpChapterModel>) -> Unit,
    val refresh: () -> Unit,
    val searchOtherSources: () -> Unit,
    val open: (KmpItemModel) -> Unit,
    /** Opens Search with this title. [searchOtherSources] stays on the page. */
    val findInOtherSources: () -> Unit,
    val translate: () -> Unit,
    /** A blank text deletes the note. */
    val saveNote: (String) -> Unit,
    val setBookmark: (KmpChapterModel, bookmarked: Boolean) -> Unit,
    val setUpdatesOff: (Boolean) -> Unit,
    val toggleMood: (String) -> Unit,
    val createMood: (String) -> Unit,
    val download: (KmpChapterModel) -> Unit,
    val cancelDownload: (KmpChapterModel) -> Unit,
    /** Plays the file. [play] asks the source. */
    val playDownload: (KmpChapterModel) -> Unit,
    val deleteDownload: (KmpChapterModel) -> Unit,
    val setIncognito: (Boolean) -> Unit,
    val summarize: () -> Unit,
    /** Also while there is nothing to stop. */
    val stopSummary: () -> Unit,
    val suggestMoods: () -> Unit,
    /** Also while there is nothing to stop. */
    val stopMoods: () -> Unit,
)

/** One title and its episodes. */
@Composable
fun DetailsScreen(viewModel: DetailsViewModel) {
    val item = viewModel.itemModel
    if (item == null) {
        GoBackMessage("The extension for this title isn't installed")
        return
    }
    val anime = koinInject<GenericAnimeTv>()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val edits = koinInject<TitleEdits>()
    val startEpisodes = koinInject<StartEpisode>()
    val startEpisode = remember(viewModel) { startEpisodes.take(item.url) }
    val translatorModels = koinInject<TranslationModelHandler>()
    val info = viewModel.info
    // By what the source calls the title, as in the other apps
    val notes = info?.let { koinViewModel<DetailsNotesViewModel>(key = "notes:${it.url}") { parametersOf(it.url, it.title) } }
    val notesDao = koinInject<NotesDao>()
    val savedNote = info?.let { viewModel(key = "note:${it.url}") { SavedNoteText(notesDao, it.url) } }?.state?.collectAsState()?.value
    val translation = rememberDescriptionTranslation(viewModel)
    val actions = remember(viewModel, anime, navActions, edits, notes, translation, startEpisodes) {
        DetailsActions(
            play = { episode ->
                val info = viewModel.info
                // Not the page's own scope: the page may be gone before the player has everything
                if (info != null) viewModel.viewModelScope.launch(Dispatchers.IO) {
                    anime.chapterOnClick(episode, info.chapters, info, navActions)
                }
            },
            toggleFavorite = {
                (viewModel.currentState as? DetailState.Success)?.let { viewModel.favoriteAction(it.action) }
            },
            markAs = viewModel::markAs,
            markAllWatched = { viewModel.markChaptersAs(it, read = true) },
            refresh = viewModel::refresh,
            searchOtherSources = viewModel::searchOtherSources,
            open = {
                startEpisodes.put(it.url, null)
                navActions.goToOtherDetails(it, OpenedFrom.DETAILS)
            },
            findInOtherSources = { navActions.navigate(FindTitle(item.title)) },
            translate = translation::start,
            saveNote = { text -> if (notes != null) edits.saveNote(notes, text) },
            setBookmark = { episode, bookmarked ->
                if (bookmarked) edits.addBookmark(item, episode) else edits.removeBookmark(episode.url)
            },
            setUpdatesOff = { off -> viewModel.dbModel?.let { edits.setUpdatesOff(it, off) } },
            toggleMood = { edits.toggleMood(item.url, it) },
            createMood = { edits.createMood(item.url, it) },
            download = { episode -> viewModel.info?.let { anime.downloadChapter(episode, it.chapters, it, navActions) } },
            cancelDownload = { episode -> viewModel.info?.let { anime.cancelDownload(episode, it) } },
            playDownload = { anime.playDownload(it, navActions) },
            deleteDownload = anime::deleteDownload,
            setIncognito = { on -> viewModel.info?.let { edits.setIncognito(it.url, it.title, on) } },
            summarize = viewModel::showTldr,
            stopSummary = viewModel::hideTldr,
            suggestMoods = viewModel::suggestMoods,
            stopMoods = viewModel.moods::stopSuggesting,
        )
    }
    val watched by remember(viewModel) { derivedStateOf { viewModel.chapters.mapTo(mutableSetOf()) { it.url } } }
    val bookmarks by remember(viewModel) { derivedStateOf { viewModel.bookmarkedChapterUrls.toSet() } }
    val incognito = koinInject<FavoritesRepository>().stored { incognitoNames() }
    // Not before it is known, or a page in the colors of the theme would start in others
    val coverColors = koinInject<NewSettingsHandling>().preferences.stored { data.map { it.usePalette } } == true
    // Nothing of an incognito title goes to a model, and neither while that isn't known yet
    val mayUseAi = info != null && incognito?.hides(info.url, info.source.serviceName) == false
    val canSummarize by viewModel.tldrAvailable.collectAsState()
    val summary by viewModel.tldr.collectAsState()
    // It sums up the translation
    val isTranslating by viewModel.tldrTranslating.collectAsState()
    val canSuggestMoods by viewModel.moods.canSuggest.collectAsState()
    val suggestingMoods by viewModel.moods.suggesting.collectAsState()
    val notifier = koinInject<InAppNotifier>()
    LaunchedEffect(viewModel, notifier) { viewModel.moods.suggestFailed.collect { notifier.sayNoMoods() } }
    DetailsContent(
        ui = DetailsUi(
            item = item,
            info = info,
            cover = viewModel.handedOffCover,
            coverColors = coverColors,
            description = viewModel.description,
            favorite = viewModel.favoriteListener,
            watched = watched,
            positions = rememberPositions(info),
            refreshing = viewModel.isRefreshing,
            failed = viewModel.currentState is DetailState.Error,
            otherSources = viewModel.otherSources,
            bookmarks = bookmarks,
            note = savedNote?.text,
            noteLoaded = savedNote != null,
            updatesOff = viewModel.dbModel?.takeIf { viewModel.favoriteListener }?.let { !it.shouldCheckForUpdate },
            // Not the view model's description, which says so when there is none
            canTranslate = translatorModels.isAvailable && !info?.description.isNullOrBlank(),
            translating = translation.isRunning,
            moods = viewModel.moods.moods.collectAsState().value,
            ownMoods = viewModel.moods.customMoods.collectAsState().value,
            downloads = viewModel.downloadStates,
            startEpisode = startEpisode,
            incognito = when {
                info == null || incognito == null -> TitleIncognito.No
                info.source.serviceName in incognito.sources -> TitleIncognito.Source
                info.url in incognito.titles -> TitleIncognito.Title
                else -> TitleIncognito.No
            },
            canSummarize = mayUseAi && canSummarize,
            summary = if (isTranslating) AiTextState.Loading else summary,
            canSuggestMoods = mayUseAi && canSuggestMoods,
            suggestingMoods = suggestingMoods,
        ),
        actions = actions,
    )
}

/** The note about the show with [url]. The state of the shared view model is null both while it loads and without a note. */
private class SavedNoteText(notesDao: NotesDao, url: String) : ViewModel() {
    class Answer(val text: String?)

    /** Null until the database has answered. */
    val state: StateFlow<Answer?> = notesDao.getNote(url)
        .map { Answer(it?.content) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

/** The view model can translate too, but takes the app down when that fails, such as while offline. */
@Stable
private class DescriptionTranslation(
    private val viewModel: DetailsViewModel,
    private val handler: TranslationHandler,
    private val notifier: InAppNotifier,
) {
    var isRunning by mutableStateOf(false)
        private set

    fun start() {
        val text = viewModel.info?.description ?: return
        if (isRunning) return
        isRunning = true
        viewModel.viewModelScope.launch {
            try {
                val translated = withContext(Dispatchers.IO) { handler.translate(text) }
                viewModel.description = translated
                if (translated == text) notifier.info("There was nothing to translate")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notifier.error("Couldn't translate the description", e.message)
            } finally {
                isRunning = false
            }
        }
    }

    fun close() = handler.clear()
}

@Composable
private fun rememberDescriptionTranslation(viewModel: DetailsViewModel): DescriptionTranslation {
    val handler = koinInject<TranslationHandler>()
    val notifier = koinInject<InAppNotifier>()
    val translation = remember(viewModel, handler, notifier) { DescriptionTranslation(viewModel, handler, notifier) }
    DisposableEffect(translation) { onDispose(translation::close) }
    return translation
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

private enum class DetailsPanel { AddToList, NoteOnceLoaded, Note, WriteNote, More, Description, Summary, Moods, OnPhone }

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
            Body.Episodes -> listOf(PLAY, FAVORITE)
            Body.NoEpisodes -> listOf(FAVORITE)
            Body.Failed -> if (ui.otherSources == null) listOf(RETRY, SEARCH) else listOf(RETRY)
        }
    }
    val iconButtons = remember(body, ui.canTranslate) {
        when (body) {
            Body.Loading, Body.Failed -> emptyList()
            Body.Episodes, Body.NoEpisodes -> listOfNotNull(LIST, FIND, NOTES, TRANSLATE.takeIf { ui.canTranslate }, MORE)
        }
    }
    var panel by remember { mutableStateOf<DetailsPanel?>(null) }
    // An editor that opens without the note would replace it
    LaunchedEffect(panel, ui.noteLoaded) {
        if (panel == DetailsPanel.NoteOnceLoaded && ui.noteLoaded) {
            panel = if (ui.note == null) DetailsPanel.WriteNote else DetailsPanel.Note
        }
    }
    // The code itself, because another device may delete the note while it is open
    var noteOnPhone by remember { mutableStateOf<QrChoice?>(null) }
    var namingMood by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf<Int?>(null) }
    var deletingDownload by remember { mutableStateOf<KmpChapterModel?>(null) }

    fun toTheOtherColumn(): Boolean = when (body) {
        Body.Loading -> false
        Body.Episodes -> episodes.focusEpisode()
        Body.NoEpisodes -> memory.moveTo(REFRESH)
        Body.Failed -> found.isNotEmpty() && memory.moveTo(foundKey(found.first()))
    }

    Box(Modifier.fillMaxSize()) {
        TvCoverBackground(
            imageUrl = ui.item.imageUrl.takeIf { ui.coverColors },
            headers = ui.item.extras,
            image = ui.cover.takeIf { ui.coverColors },
        )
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
                ui.note?.let { NoteLine(it) }
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        // To the right thing in the other column. Left needs no help: the last buttons are the nearest.
                        .onKeyEvent {
                            it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight &&
                                (memory.lastKey == buttons.last() || memory.lastKey == iconButtons.lastOrNull()) &&
                                toTheOtherColumn()
                        }
                        .column(),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    }
                    if (iconButtons.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconButton(memory, LIST, "Add to list", Icons.AutoMirrored.Filled.PlaylistAdd) { panel = DetailsPanel.AddToList }
                        IconButton(memory, FIND, "Find in other sources", Icons.Default.TravelExplore, actions.findInOtherSources)
                        IconButton(memory, NOTES, "Notes", Icons.AutoMirrored.Filled.Notes) { panel = DetailsPanel.NoteOnceLoaded }
                        if (TRANSLATE in iconButtons) {
                            IconButton(
                                memory = memory,
                                key = TRANSLATE,
                                label = if (ui.translating) "Translating…" else "Translate",
                                icon = if (ui.translating) Icons.Default.HourglassEmpty else Icons.Default.Translate,
                                onClick = actions.translate,
                            )
                        }
                        IconButton(memory, MORE, "More", Icons.Default.MoreHoriz) { panel = DetailsPanel.More }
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

        EpisodePanel(
            held = held,
            episodes = episodes.episodes,
            ui = ui,
            actions = actions,
            onDeleteDownload = { deletingDownload = it },
            onDismiss = { held = null },
        )
        // The panel closes before it deletes
        val deleting = deletingDownload
        DeleteDownloadPanel(
            subtitle = deleting?.name,
            onDelete = { if (deleting != null) actions.deleteDownload(deleting) },
            onDismiss = { deletingDownload = null },
        )
        val closePanel = { panel = null }
        MorePanel(
            visible = panel == DetailsPanel.More,
            title = ui.item.title,
            updatesOff = ui.updatesOff,
            incognito = ui.incognito,
            episodes = episodes.episodes,
            actions = actions,
            onReadDescription = { panel = DetailsPanel.Description },
            onSummarize = if (ui.canSummarize) ({ panel = DetailsPanel.Summary }) else null,
            onMoods = { panel = DetailsPanel.Moods },
            onOpenOnPhone = { panel = DetailsPanel.OnPhone },
            onDismiss = closePanel,
        )
        DescriptionPanel(panel == DetailsPanel.Description, ui.item.title, ui.description, closePanel)
        AiPanel(
            visible = panel == DetailsPanel.Summary,
            title = "Short summary",
            subtitle = ui.item.title,
            state = ui.summary,
            onStart = actions.summarize,
            onStop = actions.stopSummary,
            onDismiss = closePanel,
        )
        AddToListPanel(if (panel == DetailsPanel.AddToList) ui.toTitleCard() else null, closePanel)
        TitleQrPanel(if (panel == DetailsPanel.OnPhone) ui.toTitleCard() else null, closePanel)
        NotePanel(
            visible = panel == DetailsPanel.Note,
            title = ui.item.title,
            note = ui.note.orEmpty(),
            items = listOf(
                TvPanelItem("edit", "Edit", icon = Icons.Default.Edit) { panel = DetailsPanel.WriteNote },
                TvPanelItem("phone", "Open on phone", icon = Icons.Default.QrCode) { noteOnPhone = ui.note?.let(::noteForPhone) },
            ),
            onDismiss = closePanel,
        )
        TvQrPanel(
            visible = noteOnPhone != null,
            title = "Open on phone",
            choices = listOfNotNull(noteOnPhone),
            onDismiss = { noteOnPhone = null },
        )
        WriteNotePanel(panel == DetailsPanel.WriteNote, ui.item.title, ui.note.orEmpty(), actions.saveNote, closePanel)
        MoodPanel(
            visible = panel == DetailsPanel.Moods,
            subtitle = ui.item.title,
            chosen = ui.moods,
            custom = ui.ownMoods,
            onToggle = actions.toggleMood,
            onDismiss = closePanel,
            onNew = { namingMood = true },
            onSuggest = actions.suggestMoods.takeIf { ui.canSuggestMoods || ui.suggestingMoods },
            suggesting = ui.suggestingMoods,
            onStopSuggest = actions.stopMoods,
        )
        // Over the panel above, which then shows the new mood
        NewMoodPanel(namingMood, actions.createMood, onDismiss = { namingMood = false })
    }

    RestoreFocus(
        memory = memory,
        keys = remember(body, buttons, iconButtons, episodes.focusKeys, found) {
            buttons + iconButtons + when (body) {
                Body.Loading -> emptyList()
                Body.Episodes -> episodes.focusKeys
                Body.NoEpisodes -> listOf(REFRESH)
                Body.Failed -> found.map(::foundKey)
            }
        },
        first = if (body == Body.NoEpisodes) REFRESH else episodes.openedKey ?: buttons.first(),
    )
}

internal fun foundKey(source: OtherSourceRow) = "found:${source.serviceName}"

/** The sources that have the title. Two sources with one name are one, because a title is opened by its source's name. */
private fun foundElsewhere(sources: List<OtherSourceRow>) =
    sources.filter { it.status == OtherSourceStatus.Found && it.items.isNotEmpty() }.distinctBy { it.serviceName }

/** For the lists, by what the source says about it. */
private fun DetailsUi.toTitleCard(): TitleCard {
    val card = item.toTitleCard()
    return if (info == null) card else {
        card.copy(title = info.title, description = info.description, url = info.url, imageUrl = info.imageUrl)
    }
}

@Composable
private fun IconButton(memory: TvFocusMemory, key: String, label: String, icon: ImageVector, onClick: () -> Unit) = TvButton(
    text = null,
    icon = icon,
    onClick = onClick,
    modifier = Modifier
        .focusMemory(memory, key)
        .semantics { contentDescription = label },
)

/** The user's note, as much as fits on one line. */
@Composable
private fun NoteLine(note: String) = Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = "Your note", tint = dim, modifier = Modifier.size(18.dp))
    Text(
        note.onOneLine(),
        style = MaterialTheme.typography.bodyMedium,
        color = dim,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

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
                } + when (ui.incognito) {
                    TitleIncognito.No -> ""
                    TitleIncognito.Title -> " · Incognito"
                    TitleIncognito.Source -> " · Incognito source"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = dim,
            )
        }
    }
}
