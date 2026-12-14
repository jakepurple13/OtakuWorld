package com.programmersbox.manga.shared.downloads

import com.programmersbox.kmpuiviews.utils.composables.transitions.ChapterRevealOrigins
import com.programmersbox.kmpuiviews.utils.composables.transitions.rememberRevealTapState
import com.programmersbox.kmpuiviews.utils.composables.transitions.trackRevealTap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.state.ToggleableState
import kotlinx.coroutines.delay
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.RoundedCornerShape
import io.kamel.image.KamelImage
import io.kamel.image.asyncPainterResource
import com.programmersbox.kmpuiviews.presentation.components.storagegate.SelectedOnlyBanner
import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageGateScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import androidx.compose.material3.Scaffold
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.stateSwapTransition
import com.programmersbox.manga.shared.ChapterHolder
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.isRunning
import com.programmersbox.kmpuiviews.presentation.components.ChapterTrailingStatus
import com.programmersbox.kmpuiviews.presentation.components.SelectionTranslateMode
import com.programmersbox.kmpuiviews.presentation.components.TranslateActionButton
import com.programmersbox.kmpuiviews.presentation.components.statusLine
import com.programmersbox.sharedcomponents.components.HideNavBarWhileOnScreen
import com.programmersbox.manga.shared.reader.ReadViewModel
import com.programmersbox.manga.shared.reader.sanitizePath
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalAnimationApi::class,
    ExperimentalComposeUiApi::class,
)
@Composable
fun DownloadScreen(
    viewModel: DownloadViewModel = koinViewModel(),
) {
    // The selection bar sits where the app's nav bar would
    HideNavBarWhileOnScreen()

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    val fileList by viewModel.fileList.collectAsStateWithLifecycle()
    val readStates by viewModel.readStates.collectAsStateWithLifecycle()
    val translationStates by viewModel.translationStates.collectAsStateWithLifecycle()
    val sidecars by viewModel.sidecars.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(DownloadFilter.All) }
    // What the chips leave on screen; selection only ever covers these
    val visibleList = remember(fileList, filter, readStates) { fileList.filteredBy(filter, readStates) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selection by remember { mutableStateOf<DownloadSelection>(emptySet()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Marks a chapter by hand, with Undo; says so when the chapter can't be tracked
    val onSetRead: (String, String, Boolean) -> Unit = { folder, name, read ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            when (viewModel.setRead(folder, read)) {
                ReadToggle.Marked -> {
                    val result = snackbarHostState.showSnackbar(
                        message = "$name marked ${if (read) "read" else "unread"}",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.setRead(folder, !read)
                }
                ReadToggle.Untracked -> snackbarHostState.showSnackbar("This download has no read tracking. Re-download to track it.")
                ReadToggle.Incognito -> snackbarHostState.showSnackbar("This source is incognito, so read state isn't saved.")
            }
        }
    }

    // Marks every selected chapter at once; rows fade one after another, then selection closes
    val onBulkRead: (Boolean) -> Unit = { read ->
        val plan = bulkRead(selection, readStates, read)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val changed = viewModel.setReadAll(plan.toChange, read, staggerMillis = 60)
            selecting = false
            selection = emptySet()
            val skipped = plan.skipped + plan.toChange.size - changed.size
            val message = buildString {
                append("${changed.size} ${if (changed.size == 1) "chapter" else "chapters"} marked ${if (read) "read" else "unread"}")
                if (skipped > 0) append(" · $skipped can't be tracked")
            }
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = if (changed.isEmpty()) null else "Undo",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.setReadAll(changed, !read)
        }
    }

    // Rows dissolving away, by dissolve key, in the order they leave
    var dissolving by remember { mutableStateOf<Map<String, Int>?>(null) }

    val exitSelection = {
        selecting = false
        selection = emptySet()
    }

    // Deleted or filtered-out chapters leave the selection; an empty list leaves selection mode
    LaunchedEffect(fileList, visibleList) {
        selection = selection.keepOnly(visibleList)
        if (fileList.isEmpty()) selecting = false
    }

    BackHandler(selecting) { exitSelection() }

    if (showDeleteConfirm) {
        DeleteSelectedDialog(
            fileList = fileList,
            selection = selection,
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                val order = selection.dissolveOrder(fileList)
                // Deleted once every row has dissolved, so none vanishes part way
                viewModel.deleteChapters(
                    chapters = fileList.values.flatMap { chapters -> chapters.filterKeys { it in selection }.values },
                    afterMillis = order.dissolveEndMillis() + 40L,
                )
                showDeleteConfirm = false
                dissolving = order
            },
        )
    }

    LaunchedEffect(dissolving) {
        val order = dissolving ?: return@LaunchedEffect
        delay(order.dissolveEndMillis())
        exitSelection()
        // Deleted rows are gone by now; any still here (a failed delete) come back
        delay(3_000)
        dissolving = null
    }

    // Plain Scaffold: the app nav bar is hidden here, so the content and snackbar take the system bar insets
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                title = {
                    AnimatedContent(selecting) { isSelecting ->
                        Text(if (isSelecting) "Select chapters" else "Downloaded Chapters")
                    }
                },
                navigationIcon = {
                    if (selecting) {
                        IconButton(onClick = exitSelection) {
                            Icon(Icons.Default.Close, contentDescription = "Exit selection")
                        }
                    } else {
                        BackButton()
                    }
                },
                actions = {
                    AnimatedVisibility(
                        visible = !selecting && fileList.isNotEmpty(),
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        IconButton(onClick = { selecting = true }) {
                            Icon(Icons.Default.Checklist, contentDescription = "Select")
                        }
                    }
                }
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = selecting,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                SelectionBar(
                    chapterCount = selection.size,
                    mangaCount = selection.mangaCount(fileList),
                    allSelected = selection.isNotEmpty() && selection.size == visibleList.values.sumOf { it.size },
                    enabled = dissolving == null,
                    canMarkRead = bulkRead(selection, readStates, read = true).toChange.isNotEmpty(),
                    canMarkUnread = bulkRead(selection, readStates, read = false).toChange.isNotEmpty(),
                    onSelectAll = { all ->
                        selection = if (all) visibleList.values.flatMapTo(mutableSetOf()) { it.keys } else emptySet()
                    },
                    onMarkRead = onBulkRead,
                    translateMode = selectionTranslateMode(selection, sidecars, translationStates, viewModel.canTranslate),
                    onTranslate = { pick ->
                        viewModel.translateSelected(selection, pick)
                        exitSelection()
                    },
                    onCancelTranslate = {
                        viewModel.cancelTranslation(selection)
                        exitSelection()
                    },
                    onDelete = { showDeleteConfirm = true },
                )
            }
        }
    ) { p1 ->
        PermissionRequester(p1, onAccessOpen = viewModel::refresh) {
            DownloadViewer(
                viewModel = viewModel,
                p1 = p1,
                selecting = selecting,
                selection = selection,
                onSelectionChange = { if (dissolving == null) selection = it },
                onStartSelecting = { if (dissolving == null) selecting = true },
                dissolving = dissolving,
                readStates = readStates,
                filter = filter,
                onFilterChange = { filter = it },
                visibleList = visibleList,
                onSetRead = onSetRead,
                translationStates = translationStates,
                sidecars = sidecars,
            )
        }
    }
}

@Composable
internal fun SelectionBar(
    chapterCount: Int,
    mangaCount: Int,
    allSelected: Boolean,
    enabled: Boolean,
    canMarkRead: Boolean,
    canMarkUnread: Boolean,
    onSelectAll: (Boolean) -> Unit,
    onMarkRead: (read: Boolean) -> Unit,
    translateMode: SelectionTranslateMode,
    onTranslate: (pick: Boolean) -> Unit,
    onCancelTranslate: () -> Unit,
    onDelete: () -> Unit,
) {
    // Two rows: the count and All on top, then Read / Unread / Delete as equal buttons
    Surface(
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val body = MaterialTheme.typography.bodyMedium
                    Row {
                        OdometerNumber(chapterCount, style = body)
                        Text(if (chapterCount == 1) " chapter selected" else " chapters selected", style = body)
                    }
                    val label = MaterialTheme.typography.labelSmall
                    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    Row {
                        Text("from ", style = label, color = labelColor)
                        OdometerNumber(mangaCount, style = label, color = labelColor)
                        Text(" manga", style = label, color = labelColor)
                    }
                }
                TextButton(onClick = { onSelectAll(!allSelected) }, enabled = enabled) {
                    Text(if (allSelected) "None" else "All")
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                FilledTonalButton(
                    onClick = { onMarkRead(true) },
                    enabled = canMarkRead && enabled,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Read", modifier = Modifier.padding(start = 6.dp), maxLines = 1)
                }
                OutlinedButton(
                    onClick = { onMarkRead(false) },
                    enabled = canMarkUnread && enabled,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Unread", modifier = Modifier.padding(start = 6.dp), maxLines = 1)
                }
                if (translateMode != SelectionTranslateMode.Hidden && chapterCount > 0) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                        TranslateActionButton(
                            mode = translateMode,
                            count = chapterCount,
                            onClick = {
                                if (!enabled) return@TranslateActionButton
                                if (translateMode == SelectionTranslateMode.Cancel) onCancelTranslate() else onTranslate(false)
                            },
                            onLongClick = { if (enabled) onTranslate(true) },
                        )
                    }
                }
                Button(
                    onClick = onDelete,
                    enabled = chapterCount > 0 && enabled,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Delete", modifier = Modifier.padding(start = 6.dp), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DeleteSelectedDialog(
    fileList: Map<String, Map<String, List<DownloadedChapters>>>,
    selection: DownloadSelection,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    // One line per manga with picked chapters: its name and how many of its chapters go
    val rows = remember(fileList, selection) {
        fileList.values.mapNotNull { chapters ->
            val picked = chapters.keys.count { it in selection }
            if (picked == 0) return@mapNotNull null
            val name = chapters.values.firstOrNull()?.firstOrNull()?.folderName.orEmpty()
            name to if (picked == chapters.size) "all $picked" else "$picked of ${chapters.size}"
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(if (selection.size == 1) "Delete 1 chapter?" else "Delete ${selection.size} chapters?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("They will be removed from this device. Read progress is kept.")
                LazyColumn(
                    modifier = Modifier
                        .heightIn(max = 200.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    items(rows) { (name, count) ->
                        Row(modifier = Modifier.animateItem().fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(name, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(count, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
expect fun PermissionRequester(
    contentPadding: PaddingValues,
    onAccessOpen: () -> Unit,
    content: @Composable StorageGateScope.() -> Unit,
)

@ExperimentalMaterial3Api
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
private fun StorageGateScope.DownloadViewer(
    viewModel: DownloadViewModel,
    p1: PaddingValues,
    selecting: Boolean,
    selection: DownloadSelection,
    onSelectionChange: (DownloadSelection) -> Unit,
    onStartSelecting: () -> Unit,
    dissolving: Map<String, Int>?,
    readStates: Map<String, ChapterReadState>,
    filter: DownloadFilter,
    onFilterChange: (DownloadFilter) -> Unit,
    visibleList: Map<String, Map<String, List<DownloadedChapters>>>,
    onSetRead: (chapterFolder: String, chapterName: String, read: Boolean) -> Unit,
    translationStates: Map<String, ChapterTranslationUiState>,
    sidecars: Map<String, DownloadSidecar?>,
) {
    val fileList by viewModel.fileList.collectAsStateWithLifecycle()

    // Manga the filter keeps, each with all its chapters so filtered-out rows can animate away
    val fileEntries = remember(fileList, visibleList) { fileList.entries.filter { it.key in visibleList } }

    val activeDownloads by viewModel
        .activeDownloads
        .collectAsStateWithLifecycle()

    val inProgressDownloads by remember {
        derivedStateOf {
            activeDownloads.inProgressRows()
        }
    }

    AnimatedContent(
        targetState = fileList.isEmpty() && inProgressDownloads.isEmpty(),
        transitionSpec = stateSwapTransition(),
    ) { empty ->
        if (empty) {
            EmptyState(p1)
        } else {
            LazyColumn(
                contentPadding = p1,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            ) {
                // Only when shown, so the list's spacing adds no empty gap at the top.
                if (selectedOnly) {
                    item(key = "selected_only_banner") {
                        SelectedOnlyBanner(Modifier.animateItem())
                    }
                }

                if (inProgressDownloads.isNotEmpty()) {
                    item(key = "active-header") {
                        Text(
                            text = "Active Downloads",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.animateItem().padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    items(
                        items = inProgressDownloads,
                        key = { it.chapterUrl },
                    ) { download ->
                        ActiveDownloadItem(
                            download = download,
                            onCancel = { viewModel.cancelDownload(it) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                if (fileList.isNotEmpty()) {
                    if (inProgressDownloads.isNotEmpty()) {
                        item(key = "downloaded-header") {
                            Text(
                                text = "Downloaded",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.animateItem().padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                    item(key = "filter-chips") {
                        DownloadFilterChips(
                            filter = filter,
                            onFilterChange = onFilterChange,
                            modifier = Modifier.animateItem(),
                        )
                    }
                    if (fileEntries.isEmpty()) {
                        item(key = "filter-empty") {
                            Text(
                                text = if (filter == DownloadFilter.Unread) "All caught up. Every downloaded chapter is read." else "No read chapters yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .animateItem()
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp, horizontal = 24.dp)
                            )
                        }
                    }
                    itemsIndexed(
                        items = fileEntries,
                        key = { _, it -> it.key },
                    ) { index, file ->
                        ChapterItem(
                            file = file,
                            onDeleted = viewModel::delete,
                            selecting = selecting,
                            selection = selection,
                            onSelectionChange = onSelectionChange,
                            onStartSelecting = onStartSelecting,
                            dissolving = dissolving,
                            readStates = readStates,
                            filter = filter,
                            onSetRead = onSetRead,
                            translationStates = translationStates,
                            sidecars = sidecars,
                            canTranslate = viewModel.canTranslate,
                            onTranslate = { viewModel.translateSelected(setOf(it), pick = false) },
                            onCancelTranslate = { viewModel.cancelTranslation(setOf(it)) },
                            thumbnailModifier = if (index < 3) Modifier.gateFrame(index) else Modifier,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveDownloadItem(
    download: ChapterDownloadProgress,
    onCancel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 4.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        ListItem(
            modifier = Modifier.padding(4.dp),
            headlineContent = { Text(download.chapterName) },
            supportingContent = { Text(download.mangaTitle) },
            leadingContent = {
                when (val state = download.state) {
                    is DownloadState.Downloading -> {
                        val fraction = if (state.totalImages > 0)
                            state.imagesDownloaded.toFloat() / state.totalImages
                        else 0f
                        CircularProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp
                        )
                    }

                    else -> CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        strokeWidth = 3.dp
                    )
                }
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (download.state is DownloadState.Downloading) {
                        val state = download.state as DownloadState.Downloading
                        if (state.totalImages > 0) {
                            Text(
                                text = "${state.imagesDownloaded}/${state.totalImages}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    IconButton(onClick = { onCancel(download.chapterUrl) }) {
                        Icon(Icons.Default.Cancel, contentDescription = "Cancel download")
                    }
                }
            }
        )
    }
}

@Composable
private fun StorageGateScope.EmptyState(p1: PaddingValues) {
    val navController = LocalNavActions.current
    Box(
        modifier = Modifier
            .padding(p1)
            .fillMaxSize()
    ) {
        Column {
            SelectedOnlyBanner(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Surface(
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp)
            ) {
                Column(modifier = Modifier) {

                    Text(
                        text = "Get Started",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )

                    Text(
                        text = "Download a Manga",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )

                    Button(
                        onClick = { navController.popBackStack(Screen.RecentScreen, false) },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 4.dp)
                    ) { Text(text = "Go Download!") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChapterItem(
    file: Map.Entry<String, Map<String, List<DownloadedChapters>>>,
    onDeleted: (DownloadedChapters) -> Unit,
    selecting: Boolean,
    selection: DownloadSelection,
    onSelectionChange: (DownloadSelection) -> Unit,
    onStartSelecting: () -> Unit,
    dissolving: Map<String, Int>?,
    readStates: Map<String, ChapterReadState>,
    filter: DownloadFilter,
    onSetRead: (chapterFolder: String, chapterName: String, read: Boolean) -> Unit,
    translationStates: Map<String, ChapterTranslationUiState>,
    sidecars: Map<String, DownloadSidecar?>,
    canTranslate: Boolean,
    onTranslate: (chapterFolder: String) -> Unit,
    onCancelTranslate: (chapterFolder: String) -> Unit,
    modifier: Modifier = Modifier,
    thumbnailModifier: Modifier = Modifier,
) {
    val chapterHolder: ChapterHolder = koinInject()
    var expanded by remember { mutableStateOf(false) }
    val chapterFolders = file.value.keys
    // Selecting the whole manga takes only the chapters the filter shows, so hidden ones are never deleted
    val visibleFolders = filter.visibleFolders(chapterFolders, readStates)
    val mangaState = selection.mangaState(visibleFolders)
    val toggleManga = { onSelectionChange(selection.toggleManga(visibleFolders)) }
    val unread = unreadCount(chapterFolders, readStates)
    val tracked = chapterFolders.any { readStates[it].let { s -> s == ChapterReadState.Read || s == ChapterReadState.Unread } }

    Column(
        modifier = modifier
            .dissolve(dissolving?.get(mangaDissolveKey(file.key)))
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ListItem(
            content = { Text(file.value.values.firstOrNull()?.firstOrNull()?.folderName.orEmpty()) },
            supportingContent = {
                val base = if (tracked) "Chapters Count ${file.value.size} · $unread unread" else "Chapters Count ${file.value.size}"
                Text(base + if (canTranslate) translationHeaderSuffix(chapterFolders, translationStates) else "")
            },
            leadingContent = {
                // Chapters are sorted newest first, so the earliest is last; pages are zero-padded, so the smallest name is page 1.
                val firstPage = file.value.values.lastOrNull()?.minByOrNull { it.name }
                if (firstPage != null) {
                    Box {
                        KamelImage(
                            resource = { asyncPainterResource(sanitizePath(firstPage.data)) },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 36.dp, height = 50.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .then(thumbnailModifier)
                        )
                        UnreadBadge(
                            count = unread,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 6.dp, y = (-4).dp)
                        )
                    }
                }
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(visible = selecting) {
                        TriStateCheckbox(state = mangaState, onClick = toggleManga)
                    }
                    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "")
                    // While selecting, a row tap selects, so the chapters open from their own button
                    if (selecting) {
                        IconButton(onClick = { expanded = !expanded }) {
                            Icon(Icons.Default.ArrowDropDown, "Show chapters", modifier = Modifier.rotate(rotation))
                        }
                    } else {
                        Icon(Icons.Default.ArrowDropDown, null, modifier = Modifier.rotate(rotation))
                    }
                }
            },
            checked = if (selecting) mangaState != ToggleableState.Off else expanded,
            onCheckedChange = { if (selecting) toggleManga() else expanded = it },
            onLongClick = if (selecting) null else {
                {
                    onStartSelecting()
                    toggleManga()
                }
            },
            colors = ListItemDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(4.dp),
            ),
            modifier = Modifier.padding(4.dp)
        )

        if (expanded) {
            if (hasUntracked(chapterFolders, readStates) && filter == DownloadFilter.All) {
                Text(
                    "Downloaded before read tracking",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 44.dp, top = 2.dp)
                )
            }
            file.value.forEach { (chapterFolder, chapter) -> key(chapterFolder) {
                val c = chapter.firstOrNull()
                val readState = readStates[chapterFolder]

                var showPopup by remember { mutableStateOf(false) }

                if (showPopup) {
                    val onDismiss = { showPopup = false }

                    AlertDialog(
                        onDismissRequest = onDismiss,
                        title = { Text("Delete ${c?.chapterName.orEmpty()}") },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    chapter.fastForEach { onDeleted(it) }
                                    onDismiss()
                                }
                            ) { Text("Yes") }
                        },
                        dismissButton = { TextButton(onClick = onDismiss) { Text("No") } }
                    )
                }

                // The swipe state outlives recompositions, so it reads the latest read state through these
                val currentReadState by rememberUpdatedState(readState)
                val currentOnSetRead by rememberUpdatedState(onSetRead)
                val toggleRead = {
                    currentOnSetRead(chapterFolder, c?.chapterName.orEmpty(), currentReadState != ChapterReadState.Read)
                }
                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = {
                        when (it) {
                            SwipeToDismissBoxValue.EndToStart -> showPopup = true
                            SwipeToDismissBoxValue.StartToEnd -> toggleRead()
                            SwipeToDismissBoxValue.Settled -> Unit
                        }
                        false
                    }
                )

                AnimatedVisibility(
                    visible = filter.keeps(readState),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                SwipeToDismissBox(
                    modifier = Modifier
                        .padding(start = 32.dp)
                        .dissolve(dissolving?.get(chapterFolder)),
                    state = dismissState,
                    enableDismissFromStartToEnd = !selecting,
                    enableDismissFromEndToStart = !selecting,
                    backgroundContent = {
                        val markingRead = dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd
                        val color by animateColorAsState(
                            when (dismissState.targetValue) {
                                SwipeToDismissBoxValue.EndToStart -> Color.Red
                                SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.tertiaryContainer
                                else -> Color.Transparent
                            }, label = ""
                        )

                        val scale by animateFloatAsState(if (dismissState.targetValue == SwipeToDismissBoxValue.Settled) 0.75f else 1f, label = "")

                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(color)
                                .padding(horizontal = 20.dp),
                            contentAlignment = if (markingRead) Alignment.CenterStart else Alignment.CenterEnd
                        ) {
                            if (markingRead) {
                                val isRead = readState == ChapterReadState.Read
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        if (isRead) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                        }
                                    )
                                    Text(
                                        if (isRead) "Mark unread" else "Mark read",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            } else {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                )
                            }
                        }
                    },
                    content = {
                        val navController = LocalNavActions.current
                        val revealTap = rememberRevealTapState()
                        val toggleChapter = { onSelectionChange(selection.toggleChapter(chapterFolder)) }
                        val read = readState == ChapterReadState.Read
                        val translationState = translationStates[chapterFolder] ?: ChapterTranslationUiState.None
                        val titleColor by animateColorAsState(
                            if (read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            animationSpec = tween(500),
                        )
                        DownloadChapterMenu(
                            read = if (selecting) null else when (readState) {
                                ChapterReadState.Read -> true
                                ChapterReadState.Unread -> false
                                else -> null
                            },
                            onToggleRead = toggleRead,
                            onDelete = { if (!selecting) showPopup = true },
                            translate = if (selecting || !canTranslate || sidecars[chapterFolder] == null) null else {
                                val running = translationState.isRunning
                                ChapterTranslateMenu(running) {
                                    if (running) onCancelTranslate(chapterFolder) else onTranslate(chapterFolder)
                                }
                            },
                        ) {
                        ListItem(
                            content = { Text(c?.chapterName.orEmpty(), color = titleColor) },
                            supportingContent = {
                                Column {
                                    Text(translationState.statusLine() ?: "Pages Count ${chapter.size}")
                                    if (canTranslate && chapterFolder in sidecars && sidecars[chapterFolder] == null) {
                                        Text(
                                            "no source info",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                            leadingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (selecting) {
                                        Checkbox(checked = chapterFolder in selection, onCheckedChange = { toggleChapter() })
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    chapter.minByOrNull { it.name }?.let { ChapterThumbnail(it, read = read) }
                                }
                            },
                            trailingContent = {
                                val chevron: @Composable () -> Unit = { if (!selecting) Icon(Icons.Default.ChevronRight, null) }
                                if (canTranslate) ChapterTrailingStatus(translationState, download = chevron) else chevron()
                            },
                            onLongClick = if (selecting) null else {
                                {
                                    onStartSelecting()
                                    toggleChapter()
                                }
                            },
                            onClick = {
                                if (selecting) {
                                    toggleChapter()
                                    return@ListItem
                                }
                                chapterHolder.downloadedChapterPaths = sortedChapterPaths(file.value)
                                // The reader reveals itself from where the row was touched
                                val folder = c?.chapterFolder
                                val tap = revealTap.lastFraction
                                if (folder != null && tap != null) ChapterRevealOrigins.record(folder, tap)
                                ReadViewModel.navigateToMangaReader(
                                    navController,
                                    mangaTitle = c?.folderName,
                                    filePath = c?.chapterFolder,
                                    downloaded = true
                                )
                            },
                            colors = ListItemDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(4.dp),
                            ),
                            elevation = ListItemDefaults.elevation(4.dp),
                            modifier = Modifier
                                .padding(4.dp)
                                .readPulse(readState)
                                .trackRevealTap(revealTap)
                        )
                        }
                    }
                )
                }
            } }
        }
    }
}

/** First page of a downloaded chapter; read chapters fade to grey under an eye strip. */
@Composable
private fun ChapterThumbnail(firstPage: DownloadedChapters, read: Boolean) {
    val readness by animateFloatAsState(if (read) 1f else 0f, animationSpec = tween(500))
    val filter = remember(readness) { if (readness == 0f) null else ColorFilter.colorMatrix(fadedMatrix(readness)) }
    Box(
        modifier = Modifier
            .size(width = 34.dp, height = 46.dp)
            .clip(RoundedCornerShape(5.dp))
    ) {
        ChapterPageThumbnail(
            path = firstPage.data,
            colorFilter = filter,
            modifier = Modifier.fillMaxSize()
        )
        AnimatedVisibility(
            visible = read,
            enter = slideInVertically(tween(300, delayMillis = 200)) { it } + fadeIn(tween(300, delayMillis = 200)),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .background(Color.Black.copy(alpha = .66f))
            ) {
                Icon(Icons.Default.Visibility, contentDescription = "Read", tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
    }
}

/** Greyscale and 40% darker at [amount] 1, untouched at 0. */
private fun fadedMatrix(amount: Float): ColorMatrix = ColorMatrix().apply {
    setToSaturation(1f - amount)
    val brightness = 1f - 0.4f * amount
    for (row in 0..2) for (col in 0..3) this[row, col] = this[row, col] * brightness
}

@Composable
private fun UnreadBadge(count: Int, modifier: Modifier = Modifier) {
    val scale by animateFloatAsState(
        if (count > 0) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
    )
    if (scale <= 0f && count == 0) return
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier
            .graphicsLayer {
                // The bouncy spring overshoots below 0 on the way out, which would mirror the badge
                scaleX = scale.coerceAtLeast(0f)
                scaleY = scale.coerceAtLeast(0f)
            }
            .heightIn(min = 18.dp)
    ) {
        OdometerNumber(
            value = count,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

/** One tertiary outline pulse when the chapter turns read while on screen. */
@Composable
private fun Modifier.readPulse(state: ChapterReadState?): Modifier {
    val pulse = remember { Animatable(0f) }
    var previous by remember { mutableStateOf(state) }
    LaunchedEffect(state) {
        val turnedRead = previous == ChapterReadState.Unread && state == ChapterReadState.Read
        previous = state
        if (turnedRead) {
            pulse.animateTo(1f, tween(275))
            pulse.animateTo(0f, tween(825))
        }
    }
    val color = MaterialTheme.colorScheme.tertiary
    return border(2.dp, color.copy(alpha = color.alpha * pulse.value), MaterialTheme.shapes.large)
}

@Composable
private fun DownloadFilterChips(
    filter: DownloadFilter,
    onFilterChange: (DownloadFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.padding(horizontal = 8.dp)
    ) {
        DownloadFilter.entries.forEach { f ->
            FilterChip(
                selected = filter == f,
                onClick = { onFilterChange(f) },
                label = { Text(f.name) },
                leadingIcon = if (filter == f) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else null,
            )
        }
    }
}

internal fun sortedChapterPaths(chapters: Map<String, List<DownloadedChapters>>): List<String> =
    chapters.entries
        .sortedByDescending { (_, pageList) ->
            pageList.firstOrNull()?.chapterName?.filter { it.isDigit() }?.toIntOrNull() ?: 0
        }
        .map { (chapterFolder, _) -> chapterFolder }