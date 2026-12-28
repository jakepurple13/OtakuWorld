package com.programmersbox.animeworldtv.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.data.BackupPlace
import com.programmersbox.animeworldtv.data.icon
import com.programmersbox.animeworldtv.details.MoodPanel
import com.programmersbox.animeworldtv.details.sayNoMoods
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.goToMenuPage
import com.programmersbox.animeworldtv.titles.AddToListPanel
import com.programmersbox.animeworldtv.titles.ListNamePanel
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleHost
import com.programmersbox.animeworldtv.titles.TitleOpener
import com.programmersbox.animeworldtv.titles.TitlePanel
import com.programmersbox.animeworldtv.titles.TitlesViewModel
import com.programmersbox.animeworldtv.titles.rememberTitleActions
import com.programmersbox.animeworldtv.titles.titles
import com.programmersbox.animeworldtv.titles.toTitleCard
import com.programmersbox.animeworldtv.ui.AiText
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.LocalCardSize
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvChip
import com.programmersbox.animeworldtv.ui.TvCoverCard
import com.programmersbox.animeworldtv.ui.TvCoverGrid
import com.programmersbox.animeworldtv.ui.TvMessage
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberBegun
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoodRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.settings.lists.ListSort
import com.programmersbox.kmpuiviews.presentation.settings.lists.OtakuCustomListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.lists.OtakuListState
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.CoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.rememberCoverHandoff
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

// Focus keys. A cover's begins with a prefix, so it can't be one of these.
private const val RENAME = "rename"
private const val SORT = "sort"
private const val MOODS = "moods"
private const val EXPORT = "export"
private const val DELETE = "delete"
private const val BROWSE = "browse"

private fun coverKey(url: String) = "cover:$url"

private val ListSort.label
    get() = when (this) {
        ListSort.RecentlyAdded -> "Recently added"
        ListSort.Title -> "Title"
        ListSort.Source -> "Source"
    }

/** Null once it is deleted or locked. The TV has no way to unlock one. */
private fun CustomList?.ifOpen() = this?.takeUnless { it.item.useBiometric }

/**
 * Changes the list [uuid]. Nothing happens once it is locked or deleted, which the page hears about only a moment after the
 * database. A change goes on when the page closes, because deleting the list closes it.
 */
internal class ListEditor(
    private val uuid: String,
    private val lists: ListRepository,
    private val moods: ListMoodRepository,
) {
    suspend fun rename(name: String) = change { lists.updateFullList(it.item.copy(name = name)) }

    /** Takes the title off the list, also when it is there twice. */
    suspend fun remove(url: String) = change { list -> list.list.filter { it.url == url }.forEach { lists.removeItem(it) } }

    /** @param imageUrl of one of its titles, or empty for none */
    suspend fun setCover(imageUrl: String) = change { lists.updateCoverImage(uuid, imageUrl) }

    suspend fun toggleMood(mood: String) = change { moods.toggle(uuid, mood) }

    suspend fun delete() = change {
        lists.removeList(it)
        moods.delete(uuid)
    }

    private suspend fun change(block: suspend (CustomList) -> Unit) = withContext(NonCancellable) {
        lists.getCustomListItemFlow(uuid).first().ifOpen()?.let { block(it) }
        Unit
    }
}

/** Every title of one list. Closes when the list is locked or deleted, and shows nothing of it from then on. */
@Composable
fun ListScreen(uuid: String, viewModel: OtakuCustomListViewModel, titlesViewModel: TitlesViewModel = koinViewModel()) {
    val repository = koinInject<ListRepository>()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val opener = titlesViewModel.opener
    // The view model can't tell deleted from not read yet
    val isGone by remember(repository, uuid) { repository.getCustomListItemFlow(uuid).map { it.ifOpen() == null } }.collectAsState(false)
    val list = viewModel.customList.ifOpen()?.takeUnless { isGone }
    val isTopPage = LocalIsTopPage.current
    if (isGone) LaunchedEffect(isTopPage) {
        // Or a title that waits for its source would still open
        opener.cancel()
        // Not from under the details of one of its titles
        snapshotFlow(isTopPage).first { it }
        navActions.popBackStack(Screen.CustomListScreen.CustomListItem(uuid), inclusive = true)
    }
    // All of it goes at once, panels included, because each of them shows something of the list
    if (list != null) ListPage(list, viewModel, opener)
}

private enum class ListPanel { Rename, Sort, Moods, Export, Delete }

private class HeldTitle(val card: TitleCard, val handoff: CoverHandoff)

@Composable
private fun ListPage(list: CustomList, viewModel: OtakuCustomListViewModel, opener: TitleOpener) {
    val uuid = list.item.uuid
    val repository = koinInject<ListRepository>()
    val listMoods = koinInject<ListMoodRepository>()
    val files = koinInject<ListFiles>()
    val editor = remember(uuid, repository, listMoods) { ListEditor(uuid, repository, listMoods) }
    val sourceRepository = koinInject<SourceRepository>()
    val sources by sourceRepository.sources.collectAsState()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val actions = rememberTitleActions(opener)
    val favorites by opener.favorites.collectAsState()
    val pinnedMoods = viewModel.listMoods.collectAsState().value?.pinned.orEmpty()
    val scope = rememberCoroutineScope()
    val notifier = koinInject<InAppNotifier>()
    val incognito = koinInject<FavoritesRepository>().stored { incognitoNames() }
    // The prompts name every title of the list
    val mayUseAi = remember(list, incognito) { incognito != null && list.list.none { incognito.hides(it.url, it.source) } }
    val canSuggestNames by viewModel.suggestAvailable.collectAsState()
    val canSuggestMoods by viewModel.canSuggestMoods.collectAsState()
    val suggestingMoods by viewModel.suggestingMoods.collectAsState()
    LaunchedEffect(viewModel, notifier) { viewModel.moodSuggestFailed.collect { notifier.sayNoMoods() } }
    val memory = rememberTvFocusMemory()

    val items = (viewModel.items as? OtakuListState.ByTitle)?.items.orEmpty()
    val cards = remember(items, sources) {
        items.distinctBy { it.url }.map { item ->
            item.toTitleCard(coverKey(item.url), sources.find { it.apiService.serviceName == item.source }?.apiService)
        }
    }
    val gridState = rememberLazyGridState()
    val shownSort = remember { arrayOf(viewModel.sort) }
    if (shownSort[0] != viewModel.sort) {
        shownSort[0] = viewModel.sort
        // While composing, or the grid would first follow the cover that was at its top
        Snapshot.withoutReadObservation { gridState.requestScrollToItem(0) }
    }
    var panel by remember { mutableStateOf<ListPanel?>(null) }
    var held by remember { mutableStateOf<HeldTitle?>(null) }
    // The card itself, because it may leave the page while its panel is open
    var addingToList by remember { mutableStateOf<TitleCard?>(null) }

    val covered by rememberUpdatedState(opener.state != null)
    val isTopPage = LocalIsTopPage.current
    // Under the loading page this one leaves focus alone, and takes it back afterwards
    val isOnTop = remember(isTopPage) { { isTopPage() && !covered } }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalIsTopPage provides isOnTop) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY),
            ) {
                Text(
                    list.item.name,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = TvSizes.SafeX),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvChip("Rename", selected = false, { panel = ListPanel.Rename }, Modifier.focusMemory(memory, RENAME))
                    TvChip(
                        text = "Sort: ${viewModel.sort.label}",
                        selected = false,
                        onClick = { panel = ListPanel.Sort },
                        modifier = Modifier.focusMemory(memory, SORT),
                    )
                    TvChip(
                        text = if (pinnedMoods.isEmpty()) "Moods" else "Moods: ${pinnedMoods.size}",
                        selected = pinnedMoods.isNotEmpty(),
                        onClick = { panel = ListPanel.Moods },
                        modifier = Modifier.focusMemory(memory, MOODS),
                    )
                    TvChip("Export", selected = false, { panel = ListPanel.Export }, Modifier.focusMemory(memory, EXPORT))
                    TvChip("Delete list", selected = false, { panel = ListPanel.Delete }, Modifier.focusMemory(memory, DELETE))
                    Text(
                        titles(cards.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (cards.isEmpty()) {
                    TvMessage("Nothing on this list yet", "Hold OK on any title to add it to a list.") {
                        TvButton(
                            text = "Browse titles",
                            icon = Icons.Default.Explore,
                            primary = true,
                            onClick = { navActions.goToMenuPage(TvDestination.Browse.key) },
                            modifier = Modifier.focusMemory(memory, BROWSE),
                        )
                    }
                } else {
                    val columns = LocalCardSize.current.columns
                    TvCoverGrid(gridState, memory, rows = remember(cards, columns) { cards.map { it.key }.chunked(columns) }) {
                        items(cards, key = { it.key }) { card ->
                            val sharedKey = remember(card.url, card.sourceName) { SharedItemKey(card.url, card.sourceName) }
                            val handoff = rememberCoverHandoff(sharedKey)
                            TvCoverCard(
                                title = card.title,
                                imageUrl = card.imageUrl,
                                headers = card.headers,
                                badge = if (card.url in favorites) Icons.Default.Favorite else null,
                                sharedKey = sharedKey,
                                onImage = handoff.onImageSet,
                                onClick = {
                                    handoff.handOff()
                                    actions.open(card)
                                },
                                onHold = { held = HeldTitle(card, handoff) },
                                modifier = Modifier.animateItem().focusMemory(memory, card.key),
                            )
                        }
                    }
                }
            }

            val closePanel = { panel = null }
            ListNamePanel(
                visible = panel == ListPanel.Rename,
                title = "Rename list",
                initial = list.item.name,
                button = "Rename",
                icon = Icons.Default.Edit,
                onName = editor::rename,
                onDismiss = closePanel,
                extra = if (mayUseAi && canSuggestNames) ({ fill -> NameSuggestions(viewModel, fill) }) else null,
            )
            TvPanel(
                visible = panel == ListPanel.Sort,
                title = "Sort by",
                subtitle = null,
                items = ListSort.entries.map { sort ->
                    TvPanelItem(sort.name, sort.label, selected = sort == viewModel.sort) { viewModel.sort = sort }
                },
                onDismiss = closePanel,
            )
            MoodPanel(
                visible = panel == ListPanel.Moods,
                subtitle = list.item.name,
                chosen = pinnedMoods,
                custom = viewModel.customMoods.collectAsState().value,
                onToggle = { scope.launch { editor.toggleMood(it) } },
                onDismiss = closePanel,
                onSuggest = viewModel::suggestMoods.takeIf { mayUseAi && (canSuggestMoods || suggestingMoods) },
                suggesting = suggestingMoods,
                onStopSuggest = viewModel::stopSuggestingMoods,
            )
            ExportPanel(
                visible = panel == ListPanel.Export,
                name = list.item.name,
                files = files,
                onPlace = { files.export(uuid, it) },
                onDismiss = closePanel,
            )
            TvPanel(
                visible = panel == ListPanel.Delete,
                title = "Delete “${list.item.name}”?",
                subtitle = "Only the list goes. Favorites and history stay as they are.",
                items = listOf(
                    TvPanelItem("cancel", "Cancel", icon = Icons.Default.Close) {},
                    TvPanelItem("delete", "Delete", icon = Icons.Default.Delete) { scope.launch { editor.delete() } },
                ),
                onDismiss = closePanel,
            )
            val heldCard = held?.card
            TitlePanel(
                card = heldCard,
                favorite = heldCard?.url in favorites,
                actions = actions,
                onAddToList = { addingToList = heldCard },
                extra = if (heldCard == null) emptyList() else buildList {
                    val isCover = heldCard.imageUrl == list.item.coverImageUrl
                    if (heldCard.imageUrl.isNotEmpty()) add(
                        TvPanelItem(
                            key = "cover",
                            title = if (isCover) "Don't use as the list's cover" else "Use as the list's cover",
                            icon = Icons.Default.Image,
                        ) { scope.launch { editor.setCover(if (isCover) "" else heldCard.imageUrl) } }
                    )
                    add(
                        TvPanelItem("remove", "Remove from this list", icon = Icons.Default.PlaylistRemove) {
                            scope.launch { editor.remove(heldCard.url) }
                        }
                    )
                },
                onDismiss = { held = null },
                handoff = held?.handoff,
            )
            AddToListPanel(addingToList, onDismiss = { addingToList = null })

            val keys = remember(cards) {
                listOf(RENAME, SORT, MOODS, EXPORT, DELETE) + cards.map { it.key }.ifEmpty { listOf(BROWSE) }
            }
            val fallback = remember { FocusFallback(whileEmpty = RENAME) }
            RestoreFocus(
                memory = memory,
                keys = keys,
                first = fallback.update(
                    newKeys = keys,
                    // Unobserved, or every focus move would run this page again
                    last = Snapshot.withoutReadObservation { memory.lastKey },
                    start = cards.firstOrNull()?.key ?: BROWSE,
                ),
            )
        }
        TitleHost(opener.state, actions)
    }
}

/** Names that a model makes from the titles, for as long as this shows. */
@Composable
private fun ColumnScope.NameSuggestions(viewModel: OtakuCustomListViewModel, onChoose: (String) -> Unit) {
    DisposableEffect(viewModel) { onDispose(viewModel::clearDrafts) }
    var run by remember { mutableIntStateOf(0) }
    val state = if (run == 0) AiTextState.Idle else rememberBegun(viewModel.nameSuggestions.collectAsState().value, run)
    val busy = run > 0 && state !is AiTextState.Done && state !is AiTextState.Error
    Spacer(Modifier.height(10.dp))
    TvButton(
        text = if (busy) "Thinking…" else "Suggest names",
        icon = Icons.Default.AutoAwesome,
        onClick = {
            if (!busy) {
                run++
                viewModel.suggestNames()
            }
        },
    )
    if (state is AiTextState.Error) AiText("No names came up this time.", Modifier.padding(top = 12.dp))
    if (state is AiTextState.Done) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 12.dp)) {
            state.text.lines().forEach { name -> TvRow(name, onClick = { onChoose(name) }, leading = Icons.Default.AutoAwesome) }
        }
    }
}

@Composable
private fun ExportPanel(visible: Boolean, name: String, files: ListFiles, onPlace: (BackupPlace) -> Unit, onDismiss: () -> Unit) {
    // Looks for drives only while somebody chooses one
    val places by remember(files, visible) { if (visible) files.exportPlaces else emptyFlow() }.collectAsState(emptyList())
    TvPanel(
        visible = visible,
        title = "Export “$name”",
        subtitle = if (places.any { it is BackupPlace.Phone }) null else "Open AnimeWorld on a linked phone to save it there.",
        items = places.map { TvPanelItem(it.key, it.name, icon = it.icon) { onPlace(it) } }
            .ifEmpty { listOf(TvPanelItem("none", "Looking for drives…") {}) },
        onDismiss = onDismiss,
    )
}
