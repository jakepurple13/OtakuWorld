package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.ripple
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmpalette.palette.graphics.Palette
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.presentation.ProfileTags
import com.programmersbox.kmpuiviews.presentation.components.NormalOtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.presentation.notes.NoteBottomSheet
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.LocalItemDao
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.added_to_list
import otakuworld.kmpuiviews.generated.resources.already_in_list
import otakuworld.kmpuiviews.generated.resources.for_later
import com.programmersbox.kmpuiviews.motion.navStaggerIn
import androidx.compose.foundation.lazy.itemsIndexed
import otakuworld.kmpuiviews.generated.resources.goBack

@ExperimentalComposeUiApi
@ExperimentalMaterial3Api
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun DetailsViewLandscape(
    info: KmpInfoModel,
    isSaved: Boolean,
    shareChapter: Boolean,
    chapters: List<ChapterWatched>,
    isFavorite: Boolean,
    description: String,
    onTranslateDescription: (MutableState<Boolean>) -> Unit,
    showDownloadButton: () -> Boolean,
    canNotify: Boolean,
    onPaletteSet: (Palette) -> Unit,
    blurHash: BitmapPainter? = null,
    onBitmapSet: (ImageBitmap) -> Unit = {},
    detailsActions: DetailsActions,
    notesVm: DetailsNotesViewModel,
    downloadStates: Map<String, ChapterDownloadUiState>,
    translationStates: Map<String, ChapterTranslationUiState>,
    canTranslate: Boolean,
    showTranslationStatus: Boolean,
    tldr: TldrUi,
    moods: MoodUi,
) {
    val dao = LocalItemDao.current
    val listDao = koinInject<ListRepository>()
    val genericInfo = koinInject<KmpGenericInfo>()
    val navController = LocalNavActions.current
    val downloadStates by genericInfo
        .observeChapterDownloadStates(info.chapters, info.title.ifBlank { info.url })
        .collectAsStateWithLifecycle(emptyMap())

    var reverseChapters by remember { mutableStateOf(false) }

    val notifier = koinInject<InAppNotifier>()
    val listState = rememberLazyListState()

    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    var showLists by remember { mutableStateOf(false) }
    val notesPanelToggle = LocalNotesPanelToggle.current
    var showNoteSheet by remember { mutableStateOf(false) }

    val selection = detailsActions.selection
    val isSelecting = selection.selectedUrls.isNotEmpty()

    BackHandler(isSelecting) { selection.onClear() }

    AddToList(
        showLists = showLists,
        showListsChange = { showLists = it },
        info = info,
        listDao = listDao,
        scope = scope,
    )

    OtakuScaffold(
        topBar = {
            AnimatedContent(
                targetState = isSelecting,
                transitionSpec = {
                    if (targetState > initialState) {
                        (slideInVertically { height -> height } + fadeIn()) togetherWith
                                (slideOutVertically { height -> -height } + fadeOut())
                    } else {
                        (slideInVertically { height -> -height } + fadeIn()) togetherWith
                                (slideOutVertically { height -> height } + fadeOut())
                    }
                }
            ) { selecting ->
                if (selecting) {
                    ChapterSelectionTopBar(
                        count = selection.selectedUrls.size,
                        onClear = selection.onClear,
                        scrollBehavior = scrollBehavior,
                    )
                } else {
                    Box {
                    TopAppBar(
                        modifier = Modifier.zIndex(2f),
                        scrollBehavior = scrollBehavior,
                        title = { Text(info.title) },
                        navigationIcon = {
                            IconButton(onClick = { navController.popBackStack() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.goBack))
                            }
                        },
                        actions = {
                            DetailActions(
                                genericInfo = genericInfo,
                                navController = navController,
                                scope = scope,
                                info = info,
                                isSaved = isSaved,
                                dao = dao,
                                isFavorite = isFavorite,
                                canNotify = canNotify,
                                notifyAction = detailsActions.notifyChange,
                                onReverseChaptersClick = { reverseChapters = !reverseChapters },
                                onShowLists = { showLists = true },
                                addToForLater = {
                                    scope.launch {
                                        val result = AppConfig.forLaterUuid?.let {
                                            listDao.addToList(
                                                it,
                                                info.title,
                                                info.description,
                                                info.url,
                                                info.imageUrl,
                                                info.source.serviceName
                                            )
                                        } ?: false

                                        val message = getString(
                                            if (result) {
                                                Res.string.added_to_list
                                            } else {
                                                Res.string.already_in_list
                                            },
                                            getString(Res.string.for_later)
                                        )
                                        if (result) notifier.success(message) else notifier.info(message)
                                    }
                                },
                                onNoteClick = { notesPanelToggle?.invoke() ?: run { showNoteSheet = true } },
                                isRefreshing = detailsActions.isRefreshing(),
                                onRefresh = detailsActions.refresh,
                            )
                        }
                    )
                    DetailsRefreshProgress(detailsActions.isRefreshing())
                    }
                }
            }
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { p ->
        DetailsLandscapeContent(
            info = info,
            shareChapter = shareChapter,
            reverseChapters = reverseChapters,
            onReverse = { reverseChapters = it },
            description = description,
            onTranslateDescription = onTranslateDescription,
            chapters = chapters,
            isFavorite = isFavorite,
            listState = listState,
            isSaved = isSaved,
            showDownloadButton = showDownloadButton,
            canNotify = canNotify,
            onPaletteSet = onPaletteSet,
            blurHash = blurHash,
            onBitmapSet = onBitmapSet,
            detailsActions = detailsActions,
            notesVm = notesVm,
            showNoteSheet = showNoteSheet,
            onNoteSheetDismiss = { showNoteSheet = false },
            downloadStates = downloadStates,
            translationStates = translationStates,
            canTranslate = canTranslate,
            showTranslationStatus = showTranslationStatus,
            tldr = tldr,
            moods = moods,
            modifier = Modifier.padding(p)
        )
    }
}

@OptIn(
    ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class,
    ExperimentalMaterial3WindowSizeClassApi::class, ExperimentalMaterial3ExpressiveApi::class
)
@Composable
private fun DetailsLandscapeContent(
    info: KmpInfoModel,
    shareChapter: Boolean,
    isFavorite: Boolean,
    isSaved: Boolean,
    description: String,
    onTranslateDescription: (MutableState<Boolean>) -> Unit,
    chapters: List<ChapterWatched>,
    reverseChapters: Boolean,
    onReverse: (Boolean) -> Unit,
    listState: LazyListState,
    showDownloadButton: () -> Boolean,
    canNotify: Boolean,
    onPaletteSet: (Palette) -> Unit,
    blurHash: BitmapPainter? = null,
    onBitmapSet: (ImageBitmap) -> Unit = {},
    detailsActions: DetailsActions,
    notesVm: DetailsNotesViewModel,
    showNoteSheet: Boolean,
    onNoteSheetDismiss: () -> Unit,
    downloadStates: Map<String, ChapterDownloadUiState>,
    translationStates: Map<String, ChapterTranslationUiState>,
    canTranslate: Boolean,
    showTranslationStatus: Boolean,
    tldr: TldrUi,
    moods: MoodUi,
    modifier: Modifier = Modifier,
    notificationRepository: NotificationRepository = koinInject(),
    features: PlatformFeatures = platformFeatures,
) {
    val scope = rememberCoroutineScope()
    val readUrls = remember(chapters) { chapters.mapTo(HashSet()) { it.url } }
    val dao = LocalItemDao.current
    var showLists by remember { mutableStateOf(false) }

    val settingsHandling = koinInject<NewSettingsHandling>()
    val swipeBehavior by settingsHandling.detailsChapterSwipeBehavior.rememberPreference()

    AddToList(
        showLists = showLists,
        showListsChange = { showLists = it },
        info = info,
        listDao = koinInject(),
        scope = scope,
    )

    val currentNote by notesVm.note.collectAsStateWithLifecycle()

    if (showNoteSheet) {
        NoteBottomSheet(
            note = currentNote,
            itemTitle = info.title,
            ai = notesVm.ai,
            onDismiss = { content ->
                notesVm.saveNote(content = content)
                onNoteSheetDismiss()
            },
            onDelete = {
                notesVm.deleteNote()
                onNoteSheetDismiss()
            }
        )
    }

    val state = rememberListDetailPaneScaffoldNavigator<Int>()

    ListDetailPaneScaffold(
        directive = state.scaffoldDirective,
        value = state.scaffoldValue,
        paneExpansionState = rememberPaneExpansionState(keyProvider = state.scaffoldValue),
        paneExpansionDragHandle = { state ->
            val interactionSource = remember { MutableInteractionSource() }
            VerticalDragHandle(
                interactionSource = interactionSource,
                modifier = Modifier.paneExpansionDraggable(
                    state = state,
                    minTouchTargetSize = LocalMinimumInteractiveComponentSize.current,
                    interactionSource = interactionSource,
                )
            )
        },
        listPane = {
            val b = MaterialTheme.colorScheme.surface
            val c = MaterialTheme.colorScheme.primary
            NormalOtakuScaffold(
                bottomBar = {
                    DetailBottomBar(
                        navController = LocalNavActions.current,
                        onShowLists = { showLists = true },
                        info = info,
                        customActions = {},
                        removeFromSaved = {
                            scope.launch(Dispatchers.IO) {
                                dao.getNotificationItemFlow(info.url)
                                    .firstOrNull()
                                    ?.let {
                                        dao.deleteNotification(it)
                                        notificationRepository.cancelNotification(it)
                                    }
                            }
                        },
                        isSaved = isSaved,
                        canNotify = canNotify,
                        notifyAction = detailsActions.notifyChange,
                        modifier = Modifier
                            .padding(LocalNavHostPadding.current)
                            .drawWithCache {
                                onDrawBehind {
                                    drawLine(
                                        b,
                                        Offset(0f, 8f),
                                        Offset(size.width, 8f),
                                        4 * density
                                    )
                                }
                            },
                        isFavorite = isFavorite,
                        onFavoriteClick = { detailsActions.favoriteAction() },
                        windowInsets = BottomAppBarDefaults.windowInsets
                    )
                },
                contentWindowInsets = WindowInsets.navigationBars,
                containerColor = Color.Transparent,
                modifier = Modifier.drawBehind { drawRect(Brush.verticalGradient(listOf(c.copy(alpha = 0.85f), b))) }
            ) {
                Column(
                    modifier = Modifier
                        .padding(it)
                        .verticalScroll(rememberScrollState())
                ) {
                    DetailsHeader(
                        model = info,
                        isFavorite = isFavorite,
                        favoriteClick = { detailsActions.favoriteAction() },
                        onPaletteSet = onPaletteSet,
                        blurHash = blurHash,
                        onBitmapSet = onBitmapSet,
                        moodRow = { MoodRow(moods, info.title) },
                        possibleDescription = {
                            Column(Modifier.navStaggerIn(1)) {
                                if (info.description.isNotEmpty()) {
                                    var descriptionVisibility by remember { mutableStateOf(false) }
                                    Box {
                                        val progress = remember { mutableStateOf(false) }

                                        Text(
                                            description,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier
                                                .highlightOnChange(info.description)
                                                .combinedClickable(
                                                    interactionSource = null,
                                                    indication = ripple(),
                                                    onClick = { descriptionVisibility = !descriptionVisibility },
                                                    onLongClick = { onTranslateDescription(progress) }.takeIf { features.translation }
                                                )
                                                .padding(horizontal = 4.dp)
                                                .fillMaxWidth()
                                                .animateContentSize()
                                        )

                                        if (progress.value) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.align(Alignment.Center)
                                            )
                                        }
                                    }
                                }
                                if (tldr.visible) {
                                    TldrSection(
                                        ui = tldr,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    )
                }
            }
        },
        detailPane = {
            val listOfChapters = remember(reverseChapters) {
                info.chapters.let { if (reverseChapters) it.reversed() else it }
            }
            val selection = detailsActions.selection
            val isSelecting = selection.selectedUrls.isNotEmpty()
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = if (isSelecting) SelectionToolbarListPadding else 0.dp),
                    state = listState
                ) {
                    stickyHeader {
                        Box(Modifier.navStaggerIn(2)) {
                            ChapterListHeader(
                                scope = scope,
                                reverseChapters = reverseChapters,
                                onReverseChaptersClick = onReverse,
                                bottomPadding = 0,
                                listState = listState,
                                listOfChapters = listOfChapters,
                                chapters = chapters,
                                detailsActions = detailsActions
                            )
                        }
                    }
                    itemsIndexed(
                        listOfChapters,
                        key = { _, it -> it.url + it.name }
                    ) { index, c ->
                        ChapterItem(
                            c = c,
                            readUrls = readUrls,
                            isBookmarked = c.url in detailsActions.bookmarkedChapterUrls,
                            showDownload = showDownloadButton,
                            detailsActions = detailsActions,
                            swipeBehavior = swipeBehavior,
                            downloadUiState = downloadStates[c.url] ?: ChapterDownloadUiState.None,
                            translationUiState = translationStates[c.url] ?: ChapterTranslationUiState.None,
                            canTranslate = canTranslate,
                            showTranslationStatus = showTranslationStatus,
                            selectionMode = isSelecting,
                            isSelected = c.url in selection.selectedUrls,
                            onToggleSelection = { selection.onToggle(c.url) },
                            modifier = Modifier
                                .animateItem()
                                .then(if (index < 3) Modifier.navStaggerIn(3 + index) else Modifier)
                                .testTag(ProfileTags.ChapterRow)
                        )
                    }
                }

                ChapterSelectionToolbarHost(
                    visible = isSelecting,
                    chapters = info.chapters,
                    read = chapters,
                    detailsActions = detailsActions,
                    downloadStates = downloadStates,
                    canDownload = info.source.canDownload,
                    translationStates = translationStates,
                    canTranslate = canTranslate,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
            /*LazyColumnScrollbar(
                state = listState,
                settings = ScrollbarSettings.Default.copy(
                    thumbThickness = 8.dp,
                    scrollbarPadding = 2.dp,
                    thumbUnselectedColor = MaterialTheme.colorScheme.primary,
                    thumbSelectedColor = MaterialTheme.colorScheme.primary.copy(alpha = .6f),
                ),
            ) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxHeight(),
                    state = listState
                ) {
                    items(listOfChapters) { c ->
                        ChapterItem(
                            infoModel = info,
                            c = c,
                            read = chapters,
                            chapters = info.chapters,
                            shareChapter = shareChapter,
                            markAs = markAs,
                            showDownload = showDownloadButton
                        )
                    }
                }
            }*/
        },
        modifier = modifier,
    )
}