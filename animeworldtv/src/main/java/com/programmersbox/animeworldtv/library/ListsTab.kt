package com.programmersbox.animeworldtv.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.data.icon
import com.programmersbox.animeworldtv.shell.goToList
import com.programmersbox.animeworldtv.titles.ListNamePanel
import com.programmersbox.animeworldtv.titles.titles
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.FocusSurface
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvCover
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.keepColumn
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.kmpuiviews.presentation.settings.lists.OtakuListViewModel
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import kotlinx.coroutines.flow.emptyFlow
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private const val COLUMNS = 3
private const val STACKED_COVERS = 3
private val CoverWidth = 52.dp
private val CoverHeight = 78.dp
private val CardGap = 18.dp

private const val NEW_LIST = "newList"
private const val IMPORT = "import"

private fun cardKey(list: CustomList) = "list:${list.item.uuid}"

/**
 * The user's lists, without the locked ones.
 *
 * @param contentModifier for everything but the panels
 */
@Composable
internal fun ListsTab(memory: TvFocusMemory, contentModifier: Modifier, viewModel: OtakuListViewModel = koinViewModel()) {
    val repository = koinInject<ListRepository>()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val lists = viewModel.customLists.filterNot { it.item.useBiometric }
    val cards = remember(lists) { lists.map(::cardKey) + NEW_LIST + IMPORT }
    val gridState = rememberLazyGridState()
    var naming by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        KeepFocusInView(gridState, memory, cards)
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            state = gridState,
            contentPadding = PaddingValues(top = 6.dp, bottom = TvSizes.SafeY),
            horizontalArrangement = Arrangement.spacedBy(CardGap),
            verticalArrangement = Arrangement.spacedBy(CardGap),
            modifier = contentModifier
                .padding(end = TvSizes.SafeX)
                .fillMaxSize()
                .keepColumn(gridState, memory, remember(cards) { cards.chunked(COLUMNS) }),
        ) {
            items(lists, key = ::cardKey) { list ->
                val titles = list.titles
                Card(
                    name = list.item.name,
                    detail = titles(titles.size),
                    onClick = { navActions.goToList(list.item.uuid) },
                    // Gone at once, because it may have been locked
                    modifier = Modifier.animateItem(fadeOutSpec = null).focusMemory(memory, cardKey(list)),
                ) {
                    val cover = list.item.coverImageUrl.orEmpty()
                    if (cover.isNotEmpty()) SmallCover(cover) else if (titles.isEmpty()) CoverIcon(Icons.AutoMirrored.Filled.PlaylistPlay) else {
                        Row(horizontalArrangement = Arrangement.spacedBy(-CoverWidth / 2)) {
                            titles.take(STACKED_COVERS).forEach { SmallCover(it.imageUrl) }
                        }
                    }
                }
            }
            item(key = NEW_LIST) {
                Card(
                    name = "New list",
                    detail = null,
                    onClick = { naming = true },
                    modifier = Modifier.animateItem().focusMemory(memory, NEW_LIST),
                ) { CoverIcon(Icons.Default.Add) }
            }
            item(key = IMPORT) {
                Card(
                    name = "Import a list",
                    detail = null,
                    onClick = { importing = true },
                    modifier = Modifier.animateItem().focusMemory(memory, IMPORT),
                ) { CoverIcon(Icons.Default.FileOpen) }
            }
        }
        ListNamePanel(
            visible = naming,
            title = "New list",
            initial = "",
            button = "Create",
            icon = Icons.Default.Add,
            onName = repository::create,
            onDismiss = { naming = false },
        )
        ImportPanel(importing, onDismiss = { importing = false })
    }

    val keys = remember(cards) { LibraryTabKeys + cards }
    val fallback = remember { FocusFallback(whileEmpty = LibraryTab.Lists.focusKey) }
    RestoreFocus(
        memory = memory,
        keys = keys,
        first = fallback.update(
            newKeys = keys,
            // Unobserved, or every focus move would run this tab again
            last = Snapshot.withoutReadObservation { memory.lastKey },
            start = LibraryTab.Lists.focusKey,
        ),
    )
}

@Composable
private fun Card(
    name: String,
    detail: String?,
    onClick: () -> Unit,
    modifier: Modifier,
    covers: @Composable () -> Unit,
) = FocusSurface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color = Color.White.copy(alpha = .07f),
    contentColor = MaterialTheme.colorScheme.onSurface,
    focusedScale = 1.02f,
    minHeight = 90.dp,
    padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
    spacing = 14.dp,
    modifier = modifier,
) {
    covers()
    Column(Modifier.weight(1f)) {
        Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = .75f))
        }
    }
}

@Composable
private fun SmallCover(url: String) = TvCover(url, emptyMap(), Modifier.size(CoverWidth, CoverHeight).clip(RoundedCornerShape(7.dp)))

@Composable
private fun ImportPanel(visible: Boolean, onDismiss: () -> Unit) {
    val files = koinInject<ListFiles>()
    val packageName = LocalContext.current.packageName
    // Reads all of them, so only while somebody chooses one
    val found by remember(files, visible) { if (visible) files.files else emptyFlow() }.collectAsState(null)
    TvPanel(
        visible = visible,
        title = "Import a list",
        subtitle = "From this TV and its USB drives. To use one from the phone app, copy it on a computer to " +
            "Android/data/$packageName/files/Backups on a USB drive.",
        items = found?.map { file ->
            TvPanelItem(file.file.path, file.name, "${titles(file.titles)} · ${file.place.name}", file.place.icon) { files.import(file) }
        }?.ifEmpty { listOf(TvPanelItem("none", "No lists found", icon = Icons.Default.Close) {}) }
            ?: listOf(TvPanelItem("looking", "Looking for lists…") {}),
        onDismiss = onDismiss,
    )
}

/** Where the covers would be. */
@Composable
private fun CoverIcon(icon: ImageVector) = Box(Modifier.size(CoverWidth, CoverHeight), contentAlignment = Alignment.Center) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
}
