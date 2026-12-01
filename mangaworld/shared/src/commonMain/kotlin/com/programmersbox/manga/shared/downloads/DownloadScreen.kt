package com.programmersbox.manga.shared.downloads

import com.programmersbox.kmpuiviews.utils.composables.transitions.ChapterRevealOrigins
import com.programmersbox.kmpuiviews.utils.composables.transitions.rememberRevealTapState
import com.programmersbox.kmpuiviews.utils.composables.transitions.trackRevealTap
import androidx.compose.animation.AnimatedContent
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
import com.programmersbox.manga.shared.reader.ReadViewModel
import com.programmersbox.manga.shared.reader.sanitizePath
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalAnimationApi::class,
)
@Composable
fun DownloadScreen(
    viewModel: DownloadViewModel = koinViewModel(),
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    OtakuScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("Downloaded Chapters") },
                navigationIcon = { BackButton() }
            )
        }
    ) { p1 ->
        PermissionRequester(p1, onAccessOpen = viewModel::refresh) {
            DownloadViewer(viewModel, p1)
        }
    }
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
    modifier: Modifier = Modifier,
    thumbnailModifier: Modifier = Modifier,
) {
    val chapterHolder: ChapterHolder = koinInject()
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.animateContentSize(),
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
                Icon(
                    Icons.Default.ArrowDropDown,
                    null,
                    modifier = Modifier.rotate(animateFloatAsState(if (expanded) 180f else 0f, label = "").value)
                )
            },
            checked = expanded,
            onCheckedChange = { expanded = it },
            colors = ListItemDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(4.dp),
            ),
            modifier = Modifier.padding(4.dp)
        )

        if (expanded) {
            file.value.values.forEach { chapter ->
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
                    modifier = Modifier.padding(start = 32.dp),
                    state = dismissState,
                    enableDismissFromStartToEnd = false,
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
                        ListItem(
                            content = { Text(c?.chapterName.orEmpty()) },
                            supportingContent = { Text("Pages Count ${chapter.size}") },
                            trailingContent = { Icon(Icons.Default.ChevronRight, null) },
                            onClick = {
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