package com.programmersbox.animeworldtv.library

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.details.NotePanel
import com.programmersbox.animeworldtv.details.RowGrowth
import com.programmersbox.animeworldtv.details.TitleEdits
import com.programmersbox.animeworldtv.details.WriteNotePanel
import com.programmersbox.animeworldtv.details.noteForPhone
import com.programmersbox.animeworldtv.details.onOneLine
import com.programmersbox.animeworldtv.titles.TitleActions
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvQrPanel
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.favoritesdatabase.BookmarkedChapter
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.NoteItem
import com.programmersbox.favoritesdatabase.NotesDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.repository.BookmarkRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// Focus keys
private const val BOOKMARK = "bookmark:"
private const val NOTE = "note:"

private val BookmarkedChapter.focusKey get() = BOOKMARK + chapterUrl
private val NoteItem.focusKey get() = NOTE + itemUrl

/** @param show null when nothing that is saved says which show it is about. A note itself has only its title and URL. */
data class SavedNote(val note: NoteItem, val show: TitleCard?)

/**
 * The bookmarks and the notes, the newest first. Both are null until the database has answered, which the shared view
 * models don't tell apart from having none.
 */
class SavedViewModel(
    bookmarkRepository: BookmarkRepository,
    notesDao: NotesDao,
    favoritesRepository: FavoritesRepository,
    historyDao: HistoryDao,
    listRepository: ListRepository,
) : ViewModel() {
    val bookmarks: StateFlow<List<BookmarkedChapter>?> = bookmarkRepository.getAllBookmarks().whilePageLives()

    val notes: StateFlow<List<SavedNote>?> = combine(
        notesDao.getAllNotes(),
        favoritesRepository.getAllFavoritesFlow(),
        historyDao.getRecentlyViewed(),
        listRepository.getAllLists(),
    ) { notes, favorites, history, lists ->
        // The later ones win
        val shows = buildMap {
            lists.filterNot { it.item.useBiometric }.flatMap { it.list }
                .forEach { put(it.url, show(it.title, it.description, it.url, it.imageUrl, it.source)) }
            history.forEach { put(it.url, show(it.title, it.description, it.url, it.imageUrl, it.source)) }
            favorites.forEach { put(it.url, show(it.title, it.description, it.url, it.imageUrl, it.source)) }
        }
        notes.map { SavedNote(it, shows[it.itemUrl]) }
    }.whilePageLives()

    private fun show(title: String, description: String, url: String, imageUrl: String, sourceName: String) = TitleCard(
        key = NOTE + url, title = title, description = description, url = url, imageUrl = imageUrl, sourceName = sourceName,
        // The page knows which sources are installed
        source = null,
    )

    private fun <T> Flow<T>.whilePageLives() = stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

private enum class NoteStep { Read, Write, OnPhone, Delete }

/**
 * The bookmarked episodes beside the notes.
 *
 * @param contentModifier for everything but the panels
 */
@Composable
internal fun SavedTab(
    memory: TvFocusMemory,
    actions: TitleActions,
    contentModifier: Modifier,
    viewModel: SavedViewModel = koinViewModel(),
) {
    val sources by koinInject<SourceRepository>().sources.collectAsState()
    val edits = koinInject<TitleEdits>()
    val bookmarks by viewModel.bookmarks.collectAsState()
    val notes by viewModel.notes.collectAsState()

    var held by remember { mutableStateOf<BookmarkedChapter?>(null) }
    // The note itself, because it may leave the page while its panel is open
    var opened by remember { mutableStateOf<NoteItem?>(null) }
    var step by remember { mutableStateOf<NoteStep?>(null) }

    fun open(card: TitleCard) =
        actions.open(card.copy(source = sources.find { it.apiService.serviceName == card.sourceName }?.apiService))

    fun open(bookmark: BookmarkedChapter) = open(
        TitleCard(
            key = bookmark.focusKey,
            title = bookmark.parentTitle,
            description = "",
            url = bookmark.parentUrl,
            imageUrl = bookmark.parentImageUrl,
            sourceName = bookmark.source,
            source = null,
            episodeUrl = bookmark.chapterUrl,
        )
    )

    Box(Modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(24.dp - RowGrowth * 2),
            modifier = contentModifier
                .padding(end = TvSizes.SafeX - RowGrowth * 2)
                .offset(x = -RowGrowth)
                .fillMaxSize(),
        ) {
            SavedColumn(
                title = "Bookmarks",
                empty = "No bookmarks yet",
                hint = "Hold OK on an episode to bookmark it.",
                rows = bookmarks,
                key = { it.focusKey },
                memory = memory,
                modifier = Modifier.weight(1f),
            ) { bookmark, modifier ->
                SavedRow(
                    title = bookmark.parentTitle,
                    detail = bookmark.chapterName,
                    imageUrl = bookmark.parentImageUrl,
                    onClick = { open(bookmark) },
                    onHold = { held = bookmark },
                    modifier = modifier,
                )
            }
            SavedColumn(
                title = "Notes",
                empty = "No notes yet",
                hint = "Write one on the page of a show.",
                rows = notes,
                key = { it.note.focusKey },
                memory = memory,
                modifier = Modifier.weight(1f),
            ) { (note, show), modifier ->
                SavedRow(
                    title = note.itemTitle,
                    detail = remember(note.content) { note.content.onOneLine() },
                    imageUrl = show?.imageUrl.orEmpty(),
                    onClick = {
                        opened = note
                        step = NoteStep.Read
                    },
                    onHold = null,
                    modifier = modifier,
                )
            }
        }

        val heldBookmark = held
        TvPanel(
            visible = heldBookmark != null,
            title = heldBookmark?.parentTitle.orEmpty(),
            subtitle = heldBookmark?.chapterName,
            items = if (heldBookmark == null) emptyList() else listOf(
                TvPanelItem("details", "Details", icon = Icons.Default.Info) { open(heldBookmark) },
                // Its episode may be gone from the show, and could not be removed there
                TvPanelItem("remove", "Remove bookmark", icon = Icons.Default.BookmarkRemove) {
                    edits.removeBookmark(heldBookmark.chapterUrl)
                },
            ),
            onDismiss = { held = null },
        )
        // The latest, because its list may be locked by now
        val show = notes?.find { it.note.itemUrl == opened?.itemUrl }?.show
        NotePanels(opened, step, onStep = { step = it }, onDetails = show?.let { { open(it) } }, edits)
    }

    val bookmarkKeys = remember(bookmarks) { bookmarks.orEmpty().map { it.focusKey } }
    val noteKeys = remember(notes) { notes.orEmpty().map { it.note.focusKey } }
    val bookmarkFallback = rememberColumnFallback(bookmarkKeys, memory)
    val noteFallback = rememberColumnFallback(noteKeys, memory)
    RestoreFocus(
        memory = memory,
        keys = remember(bookmarkKeys, noteKeys) { LibraryTabKeys + bookmarkKeys + noteKeys },
        first = if (Snapshot.withoutReadObservation { memory.lastKey }?.startsWith(NOTE) == true) noteFallback else bookmarkFallback,
    )
}

/** What gets focus when a row of this column is gone: another one of it, or the tab's chip after the last. */
@Composable
private fun rememberColumnFallback(rows: List<String>, memory: TvFocusMemory): String {
    val fallback = remember { FocusFallback(whileEmpty = LibraryTab.Saved.focusKey) }
    return fallback.update(
        newKeys = remember(rows) { listOf(LibraryTab.Saved.focusKey) + rows },
        // Unobserved, or every focus move would run this tab again
        last = Snapshot.withoutReadObservation { memory.lastKey },
        start = LibraryTab.Saved.focusKey,
    )
}

/**
 * One of two columns side by side.
 *
 * @param rows null while they load
 * @param above the focus key that Up goes to from the first row
 */
@Composable
internal fun <T> SavedColumn(
    title: String,
    empty: String,
    hint: String,
    rows: List<T>?,
    key: (T) -> String,
    memory: TvFocusMemory,
    modifier: Modifier,
    above: String = LibraryTab.Saved.focusKey,
    row: @Composable (T, Modifier) -> Unit,
) = Column(
    modifier
        // Otherwise they go to whatever happens to be that high in the other column
        .focusProperties {
            onExit = {
                when (requestedFocusDirection) {
                    FocusDirection.Up -> memory.moveTo(above)
                    FocusDirection.Down -> cancelFocusChange()
                }
            }
        }
        .focusGroup()
) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = RowGrowth, vertical = 4.dp),
    )
    // Out here, so that the place is kept while the column is empty or loading
    val listState = rememberLazyListState()
    when {
        rows == null -> Unit
        rows.isEmpty() -> Column(Modifier.padding(RowGrowth)) {
            Text(empty, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> {
            KeepFocusInView(listState, memory, keys = remember(rows) { rows.map(key) })
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = RowGrowth, end = RowGrowth, top = 6.dp, bottom = TvSizes.SafeY),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(rows, key = key) { row(it, Modifier.animateItem().focusMemory(memory, key(it))) }
            }
        }
    }
}

/** What is done with one note. [step] is the panel that is open. */
@Composable
private fun NotePanels(note: NoteItem?, step: NoteStep?, onStep: (NoteStep?) -> Unit, onDetails: (() -> Unit)?, edits: TitleEdits) {
    val notes = note?.let {
        koinViewModel<DetailsNotesViewModel>(key = "notes:${it.itemUrl}") { parametersOf(it.itemUrl, it.itemTitle) }
    }
    val title = note?.itemTitle.orEmpty()
    val content = note?.content.orEmpty()
    val save = { text: String -> if (notes != null) edits.saveNote(notes, text) }
    val close = { onStep(null) }
    NotePanel(
        visible = step == NoteStep.Read,
        title = title,
        note = content,
        items = listOfNotNull(
            TvPanelItem("edit", "Edit", icon = Icons.Default.Edit) { onStep(NoteStep.Write) },
            onDetails?.let { TvPanelItem("details", "Details", icon = Icons.Default.Info, onClick = it) },
            TvPanelItem("phone", "Open on phone", icon = Icons.Default.QrCode) { onStep(NoteStep.OnPhone) },
            TvPanelItem("delete", "Delete", icon = Icons.Default.Delete) { onStep(NoteStep.Delete) },
        ),
        onDismiss = close,
    )
    WriteNotePanel(step == NoteStep.Write, title, content, save, close)
    TvQrPanel(step == NoteStep.OnPhone, "Open on phone", remember(content) { listOf(noteForPhone(content)) }, close)
    TvPanel(
        visible = step == NoteStep.Delete,
        title = "Delete this note?",
        subtitle = title,
        items = listOf(
            TvPanelItem("cancel", "Cancel", icon = Icons.Default.Close) {},
            TvPanelItem("delete", "Delete", icon = Icons.Default.Delete) { save("") },
        ),
        onDismiss = close,
    )
}
