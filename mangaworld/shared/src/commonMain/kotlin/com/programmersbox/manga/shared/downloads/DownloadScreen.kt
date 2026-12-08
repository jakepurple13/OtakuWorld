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
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.stateSwapTransition
import com.programmersbox.manga.shared.ChapterHolder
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
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selection by remember { mutableStateOf<DownloadSelection>(emptySet()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Rows dissolving away, by dissolve key, in the order they leave
    var dissolving by remember { mutableStateOf<Map<String, Int>?>(null) }

    val exitSelection = {
        selecting = false
        selection = emptySet()
    }

    // Deleted chapters leave the selection; an empty list leaves selection mode
    LaunchedEffect(fileList) {
        selection = selection.keepOnly(fileList)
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

    OtakuScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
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
                    allSelected = selection.isNotEmpty() && selection.size == fileList.values.sumOf { it.size },
                    enabled = dissolving == null,
                    onSelectAll = { all ->
                        selection = if (all) fileList.values.flatMapTo(mutableSetOf()) { it.keys } else emptySet()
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
            )
        }
    }
}

@Composable
private fun SelectionBar(
    chapterCount: Int,
    mangaCount: Int,
    allSelected: Boolean,
    enabled: Boolean,
    onSelectAll: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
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
            Button(
                onClick = onDelete,
                enabled = chapterCount > 0 && enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Delete", modifier = Modifier.padding(start = 6.dp))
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
) {
    val fileList by viewModel.fileList.collectAsStateWithLifecycle()

    val fileEntries = remember(fileList) { fileList.entries.toList() }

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
private fun ChapterItem(
    file: Map.Entry<String, Map<String, List<DownloadedChapters>>>,
    onDeleted: (DownloadedChapters) -> Unit,
    selecting: Boolean,
    selection: DownloadSelection,
    onSelectionChange: (DownloadSelection) -> Unit,
    onStartSelecting: () -> Unit,
    dissolving: Map<String, Int>?,
    modifier: Modifier = Modifier,
    thumbnailModifier: Modifier = Modifier,
) {
    val chapterHolder: ChapterHolder = koinInject()
    var expanded by remember { mutableStateOf(false) }
    val chapterFolders = file.value.keys
    val mangaState = selection.mangaState(chapterFolders)
    val toggleManga = { onSelectionChange(selection.toggleManga(chapterFolders)) }

    Column(
        modifier = modifier
            .dissolve(dissolving?.get(mangaDissolveKey(file.key)))
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ListItem(
            content = { Text(file.value.values.firstOrNull()?.firstOrNull()?.folderName.orEmpty()) },
            supportingContent = { Text("Chapters Count ${file.value.size}") },
            leadingContent = {
                // Chapters are sorted newest first, so the earliest is last; pages are zero-padded, so the smallest name is page 1.
                val firstPage = file.value.values.lastOrNull()?.minByOrNull { it.name }
                if (firstPage != null) {
                    KamelImage(
                        resource = { asyncPainterResource(sanitizePath(firstPage.data)) },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 36.dp, height = 50.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .then(thumbnailModifier)
                    )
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
            file.value.forEach { (chapterFolder, chapter) ->
                val c = chapter.firstOrNull()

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

                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = {
                        if (it == SwipeToDismissBoxValue.EndToStart) {
                            //delete
                            showPopup = true
                        }
                        false
                    }
                )

                SwipeToDismissBox(
                    modifier = Modifier
                        .padding(start = 32.dp)
                        .dissolve(dissolving?.get(chapterFolder)),
                    state = dismissState,
                    enableDismissFromStartToEnd = false,
                    enableDismissFromEndToStart = !selecting,
                    backgroundContent = {
                        val color by animateColorAsState(
                            when (dismissState.targetValue) {
                                SwipeToDismissBoxValue.EndToStart -> Color.Red
                                else -> Color.Transparent
                            }, label = ""
                        )

                        val scale by animateFloatAsState(if (dismissState.targetValue == SwipeToDismissBoxValue.Settled) 0.75f else 1f, label = "")

                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(color)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                }
                            )
                        }
                    },
                    content = {
                        val navController = LocalNavActions.current
                        val revealTap = rememberRevealTapState()
                        val toggleChapter = { onSelectionChange(selection.toggleChapter(chapterFolder)) }
                        ListItem(
                            content = { Text(c?.chapterName.orEmpty()) },
                            supportingContent = { Text("Pages Count ${chapter.size}") },
                            leadingContent = if (selecting) {
                                { Checkbox(checked = chapterFolder in selection, onCheckedChange = { toggleChapter() }) }
                            } else null,
                            trailingContent = { if (!selecting) Icon(Icons.Default.ChevronRight, null) },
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
                                .trackRevealTap(revealTap)
                        )
                    }
                )
            }
        }
    }
}

internal fun sortedChapterPaths(chapters: Map<String, List<DownloadedChapters>>): List<String> =
    chapters.entries
        .sortedByDescending { (_, pageList) ->
            pageList.firstOrNull()?.chapterName?.filter { it.isDigit() }?.toIntOrNull() ?: 0
        }
        .map { (chapterFolder, _) -> chapterFolder }