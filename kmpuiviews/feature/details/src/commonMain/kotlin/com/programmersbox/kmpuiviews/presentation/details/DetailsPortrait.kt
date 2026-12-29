package com.programmersbox.kmpuiviews.presentation.details


import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.testTag
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.presentation.ProfileTags
import com.programmersbox.kmpuiviews.presentation.components.plus
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scrim
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmpalette.palette.graphics.Palette
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.ScrollBar
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.minus
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.presentation.notes.NoteBottomSheet
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.LocalItemDao
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.isScrollingUp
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
import otakuworld.kmpuiviews.generated.resources.goBack
import otakuworld.kmpuiviews.generated.resources.hadAnUpdate
import com.programmersbox.kmpuiviews.motion.navStaggerIn
import androidx.compose.foundation.lazy.itemsIndexed

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@ExperimentalComposeUiApi
@ExperimentalMaterial3Api
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun DetailsView(
    info: KmpInfoModel,
    isSaved: Boolean,
    shareChapter: Boolean,
    chapters: List<ChapterWatched>,
    isFavorite: Boolean,
    canNotify: Boolean,
    description: String,
    onTranslateDescription: (MutableState<Boolean>) -> Unit,
    showDownloadButton: () -> Boolean,
    onPaletteSet: (Palette) -> Unit,
    blurHash: BitmapPainter?,
    onBitmapSet: (ImageBitmap) -> Unit,
    detailsActions: DetailsActions,
    notificationRepository: NotificationRepository = koinInject(),
    notesVm: DetailsNotesViewModel,
    downloadStates: Map<String, ChapterDownloadUiState>,
    translationStates: Map<String, ChapterTranslationUiState>,
    canTranslate: Boolean,
    showTranslationStatus: Boolean,
    tldr: TldrUi,
    moods: MoodUi,
    features: PlatformFeatures = platformFeatures,
) {
    val readUrls = remember(chapters) { chapters.mapTo(HashSet()) { it.url } }
    val dao = LocalItemDao.current
    val genericInfo = koinInject<KmpGenericInfo>()
    val navController = LocalNavActions.current

    var reverseChapters by remember { mutableStateOf(false) }

    val settingsHandling = koinInject<NewSettingsHandling>()
    val swipeBehavior by settingsHandling.detailsChapterSwipeBehavior.rememberPreference()

    val notifier = koinInject<InAppNotifier>()

    val listState = rememberLazyListState()

    val fabVisible = listState.isScrollingUp()//remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    val listDao = koinInject<ListRepository>()

    val scope = rememberCoroutineScope()
    var fabMenuExpanded by remember { mutableStateOf(false) }
    val notesPanelToggle = LocalNotesPanelToggle.current
    var showNoteSheet by remember { mutableStateOf(false) }

    //val bottomAppBarScrollBehavior = LocalBottomAppBarScrollBehavior.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var showLists by remember { mutableStateOf(false) }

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

    val currentNote by notesVm.note.collectAsStateWithLifecycle()

    if (showNoteSheet) {
        NoteBottomSheet(
            note = currentNote,
            itemTitle = info.title,
            ai = notesVm.ai,
            onDismiss = { content ->
                notesVm.saveNote(content = content)
                showNoteSheet = false
            },
            onDelete = {
                notesVm.deleteNote()
                showNoteSheet = false
            }
        )
    }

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
                        title = {
                            Text(
                                info.title,
                                modifier = Modifier.basicMarquee()
                            )
                        },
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
                                        } == true
                                        val message = getString(
                                            if (result) Res.string.added_to_list else Res.string.already_in_list,
                                            getString(Res.string.for_later)
                                        )
                                        if (result) notifier.success(message) else notifier.info(message)
                                    }
                                },
                                onNoteClick = { notesPanelToggle?.invoke() ?: run { showNoteSheet = true } },
                                isRefreshing = detailsActions.isRefreshing(),
                                onRefresh = detailsActions.refresh,
                            )
                        },
                        scrollBehavior = scrollBehavior,
                    )
                    DetailsRefreshProgress(detailsActions.isRefreshing())
                    }
                }
            }
        },
        floatingActionButton = {
            DetailFloatingActionButtonMenu(
                navController = navController,
                isVisible = fabVisible && !isSelecting,
                onShowLists = { showLists = true },
                info = info,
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
                addToSaved = {
                    scope.launch(Dispatchers.IO) {
                        dao.insertNotification(
                            NotificationItem(
                                id = info.hashCode(),
                                url = info.url,
                                summaryText = getString(
                                    Res.string.hadAnUpdate,
                                    info.title,
                                    info.chapters.firstOrNull()?.name.orEmpty()
                                ),
                                notiTitle = info.title,
                                imageUrl = info.imageUrl,
                                source = info.source.serviceName,
                                contentTitle = info.title
                            )
                        )
                    }
                },
                canNotify = canNotify,
                notifyAction = detailsActions.notifyChange,
                isFavorite = isFavorite,
                onFavoriteClick = { detailsActions.favoriteAction() },
                fabMenuExpanded = fabMenuExpanded,
                onFabMenuExpandedChange = { fabMenuExpanded = it },
                modifier = Modifier.padding(LocalNavHostPadding.current)
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { p ->
        val bottomPadding = with(LocalDensity.current) {
            LocalNavHostPadding.current.calculateBottomPadding().toPx().toInt()
        }
        val modifiedPaddingValues = p// - LocalNavHostPadding.current
        var descriptionVisibility by remember { mutableStateOf(false) }
        val listOfChapters = remember(reverseChapters) {
            info.chapters.let { if (reverseChapters) it.reversed() else it }
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            state = listState,
            //contentPadding = modifiedPaddingValues,
            contentPadding = LocalNavHostPadding.current +
                    PaddingValues(bottom = if (isSelecting) SelectionToolbarListPadding else 0.dp),
            userScrollEnabled = !fabMenuExpanded,
            modifier = Modifier
                .fillMaxHeight()
                .padding(modifiedPaddingValues - LocalNavHostPadding.current)
                .padding(bottom = 4.dp)
        ) {
            item(key = "header") {
                DetailsHeader(
                    model = info,
                    isFavorite = isFavorite,
                    favoriteClick = { detailsActions.favoriteAction() },
                    onPaletteSet = onPaletteSet,
                    onBitmapSet = onBitmapSet,
                    blurHash = blurHash,
                    moodRow = { MoodRow(moods, info.title) },
                )
            }

            if (info.description.isNotEmpty()) {
                item {
                    Box(Modifier.navStaggerIn(1)) {
                        val progress = remember { mutableStateOf(false) }

                        Text(
                            description,
                            overflow = TextOverflow.Ellipsis,
                            maxLines = if (descriptionVisibility) Int.MAX_VALUE else 3,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .highlightOnChange(info.description)
                                .clip(MaterialTheme.shapes.medium)
                                .combinedClickable(
                                    interactionSource = null,
                                    indication = ripple(),
                                    onClick = { descriptionVisibility = !descriptionVisibility },
                                    onLongClick = { onTranslateDescription(progress) }.takeIf { features.translation }
                                )
                                .padding(horizontal = 16.dp)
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
            }

            if (tldr.visible) {
                item(key = "tldr") {
                    TldrSection(
                        ui = tldr,
                        modifier = Modifier
                            .animateItem()
                            .navStaggerIn(1)
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }

            stickyHeader {
                Box(Modifier.navStaggerIn(2)) {
                    ChapterListHeader(
                        scope = scope,
                        reverseChapters = reverseChapters,
                        onReverseChaptersClick = { reverseChapters = it },
                        bottomPadding = bottomPadding,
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
                    detailsActions = detailsActions,
                    showDownload = showDownloadButton,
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
        Box(Modifier.padding(modifiedPaddingValues)) {
            ScrollBar(listState)
        }

        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(modifiedPaddingValues)
        ) {
            ChapterSelectionToolbarHost(
                visible = isSelecting,
                chapters = info.chapters,
                read = chapters,
                detailsActions = detailsActions,
                downloadStates = downloadStates,
                canDownload = info.source.canDownload,
                translationStates = translationStates,
                canTranslate = canTranslate,
            )
        }

        if (fabMenuExpanded) {
            Scrim(
                contentDescription = null,
                onClick = { fabMenuExpanded = false },
            )
        }
    }
}