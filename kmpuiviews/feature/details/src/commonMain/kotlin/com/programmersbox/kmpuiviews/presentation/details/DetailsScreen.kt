package com.programmersbox.kmpuiviews.presentation.details


import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.components.RegisterPageRefresh
import androidx.compose.foundation.layout.WindowInsets
import com.programmersbox.telemetry.events.ItemShared
import com.programmersbox.telemetry.Analytics
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import com.programmersbox.kmpuiviews.presentation.components.NormalOtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.placeholder.PlaceholderHighlight
import com.programmersbox.kmpuiviews.presentation.components.placeholder.m3placeholder
import com.programmersbox.kmpuiviews.presentation.components.placeholder.shimmer
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import androidx.compose.animation.core.tween
import com.materialkolor.material3.ktx.animateColorScheme
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.programmersbox.kmpuiviews.presentation.components.ChapterSwipeBackground
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ExperimentalMediaQueryApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmpalette.color
import com.materialkolor.material3.dynamicColorScheme
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.sharedItemKey
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.DetailsChapterSwipeBehavior
import com.programmersbox.datastore.DetailsChapterSwipeBehaviorHandle
import com.programmersbox.datastore.SystemThemeMode
import com.programmersbox.datastore.rememberSwatchStyle
import com.programmersbox.datastore.rememberSwatchType
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.ChapterTrailingStatus
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemon
import com.programmersbox.kmpuiviews.presentation.components.statusLine
import com.programmersbox.kmpuiviews.presentation.components.translateArcColor
import com.programmersbox.kmpuiviews.motion.LocalNavStaggerPlayed
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.utils.TabMenuEntry
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.kmpuiviews.utils.tabTarget
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.utils.LocalHistoryDao
import com.programmersbox.kmpuiviews.utils.LocalItemDao
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.transitions.ChapterRevealOrigins
import com.programmersbox.kmpuiviews.utils.composables.transitions.rememberRevealTapState
import com.programmersbox.kmpuiviews.utils.composables.transitions.trackRevealTap
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.theme.SchemeInputs
import com.programmersbox.kmpuiviews.theme.SeedSchemeCache
import com.programmersbox.sharedcomponents.qrcode.QrCodeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.details_error_auto_search_menu
import otakuworld.kmpuiviews.generated.resources.hadAnUpdate
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import otakuworld.kmpuiviews.generated.resources.view_source_in_browser
import otakuworld.kmpuiviews.generated.resources.uc_share

@Composable
fun DetailsScreen(
    windowSize: WindowSizeClass,
    dao: ItemDao = LocalItemDao.current,
    details: DetailsViewModel = koinViewModel(),
) {
    RegisterPageRefresh(details.isRefreshing, details::refresh, details::stopRefresh)
    CompositionLocalProvider(
        LocalDetailsSharedItemKey provides details.itemModel?.sharedItemKey(),
        LocalDetailsHandedOffCover provides details.handedOffCover,
        LocalNavStaggerPlayed provides rememberSaveable { mutableStateOf(false) },
    ) {
        DetailsScreenInternal(
            windowSize = windowSize,
            dao = dao,
            details = details
        )
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalComposeUiApi::class,
    ExperimentalAnimationApi::class, ExperimentalTime::class
)
@Composable
private fun DetailsScreenInternal(
    //detailInfo: Screen.DetailsScreen.Details,
    windowSize: WindowSizeClass,
    dao: ItemDao = LocalItemDao.current,
    details: DetailsViewModel = koinViewModel(),
) {
    val scope = rememberCoroutineScope()
    val genericInfo = koinInject<KmpGenericInfo>()
    val handling = LocalSettingsHandling.current
    val navActions = LocalNavActions.current
    val qrCodeRepository = koinInject<QrCodeRepository>()
    val shareAnalytics = koinInject<Analytics>()
    val historyDao = LocalHistoryDao.current
    val heatMapDao = koinInject<HeatMapDao>()
    val favoritesRepository: FavoritesRepository = koinInject()
    val dataStoreHandling = koinInject<DataStoreHandling>()
    val listDao = koinInject<ListRepository>()
    val notificationRepository = koinInject<NotificationRepository>()
    val notifier = koinInject<InAppNotifier>()

    val showDownload by handling.rememberShowDownload()
    val usePalette by handling.rememberUsePalette()
    val isAmoledMode by handling.rememberIsAmoledMode()
    val themeSetting by handling.rememberSystemThemeMode()
    val paletteSwatchType by rememberSwatchType()
    val paletteStyle by rememberSwatchStyle()

    // Keep the state shown on open until the enter transition settles, so only one header
    // carries the shared cover/title keys while they are in flight
    val navTransition = LocalNavigationAnimatedScope.current?.transition
    // Checked by state, not isRunning: the transition has not started yet on the first frame
    val entering = navTransition != null &&
            navTransition.currentState != EnterExitState.Visible &&
            navTransition.targetState == EnterExitState.Visible
    val openingState = remember { details.currentState }
    var enterSettled by remember { mutableStateOf(false) }
    LaunchedEffect(entering) { if (!entering) enterSettled = true }

    val contentTransition = updateTransition(
        targetState = if (enterSettled) details.currentState else openingState,
        label = ""
    )

    // Only a real cover color is handed to the reader; without one it keeps the app theme
    val paletteSeed = details
        .palette
        ?.let(paletteSwatchType.swatch)
        ?.color
        ?.takeIf { usePalette }
    // Read by the remembered chapter click action, which outlives this composition's value
    val currentPaletteSeed by rememberUpdatedState(paletteSeed)
    val seedColor = paletteSeed ?: MaterialTheme.colorScheme.primary
    val isDark = when (themeSetting) {
        SystemThemeMode.FollowSystem -> isSystemInDarkTheme()
        SystemThemeMode.Day -> false
        SystemThemeMode.Night -> true
    }
    val isAmoled = isAmoledMode && (!usePalette || details.palette == null)
    val schemeInputs = SchemeInputs(seedColor, isDark, isAmoled, paletteStyle)

    // Building a dynamic scheme is expensive (hundreds of ms on low-end devices), so build it off the
    // main thread and keep the current scheme until it is ready
    val currentColorScheme = MaterialTheme.colorScheme
    // Start from the scheme built before a rotation so the palette doesn't drop out and animate back in
    val cachedScheme = details.colorScheme?.takeIf { it.first == schemeInputs }?.second
    val dynamicColorScheme by produceState(cachedScheme ?: currentColorScheme, schemeInputs) {
        if (cachedScheme != null) return@produceState
        value = withContext(Dispatchers.Default) {
            dynamicColorScheme(
                seedColor = schemeInputs.seedColor,
                isDark = schemeInputs.isDark,
                isAmoled = schemeInputs.isAmoled,
                style = schemeInputs.style
            )
        }
        details.colorScheme = schemeInputs to value
        SeedSchemeCache.put(schemeInputs, value)
    }

    val shareChapter by handling.rememberShareChapter()

    MaterialTheme(
        // Only the change to the cover palette animates; earlier scheme changes switch in one step since
        // animating recomposes everything that reads colors on every frame
        colorScheme = if (details.palette != null) {
            animateColorScheme(colorScheme = dynamicColorScheme, animationSpec = { tween() })
        } else {
            dynamicColorScheme
        }
    ) {
        contentTransition.AnimatedContent(
            transitionSpec = {
                when (val state = targetState) {
                    is DetailState.Success if state.info == (initialState as? DetailState.Success)?.info -> {
                        EnterTransition.None togetherWith ExitTransition.None
                    }

                    // Both headers show the same cover; keep the loading one opaque underneath so the
                    // cover doesn't dip dark halfway through the crossfade
                    is DetailState.Success if initialState is DetailState.Loading -> {
                        fadeIn() togetherWith ExitTransition.KeepUntilTransitionsFinished
                    }

                    else -> fadeIn() togetherWith fadeOut()
                }
            },
            contentKey = {
                when (it) {
                    is DetailState.Success -> it.info
                    else -> it
                }
            }
        ) { target ->
            when (target) {
                is DetailState.Error -> {
                    DetailError(
                        details = details,
                        state = target
                    )
                }

                DetailState.Loading -> {
                    DetailLoading(
                        details = details,
                        windowSize = windowSize
                    )
                }

                is DetailState.Success -> {
                    val infoModel = target.info

                    suspend fun insertRecent() {
                        if (
                            favoritesRepository.isIncognito(infoModel.source.serviceName) ||
                            favoritesRepository.isIncognito(infoModel.url)
                        ) return

                        historyDao.insertRecentlyViewed(
                            RecentModel(
                                title = infoModel.title,
                                url = infoModel.url,
                                imageUrl = infoModel.imageUrl,
                                description = infoModel.description,
                                source = infoModel.source.serviceName,
                                timestamp = Clock.System.now().toEpochMilliseconds()
                            )
                        )

                        val save = dataStoreHandling.historySave.get()
                        if (save != -1) historyDao.removeOldData(save)
                    }

                    DetailContent(
                        dao = dao,
                        details = details,
                        state = target,
                        windowSize = windowSize,
                        shareChapter = shareChapter,
                        showDownload = showDownload,
                        // Remembered so every ChapterItem gets the same instance and can skip recomposition
                        detailsActions = remember(target) {
                            DetailsActions(
                                refresh = details::refresh,
                                isRefreshing = { details.isRefreshing },
                                onClick = { model ->
                                    scope.launch(Dispatchers.IO) {
                                        genericInfo.openChapter(model, infoModel, navActions, currentPaletteSeed?.toArgb()) {
                                            insertRecent()
                                            heatMapDao.upsertHeatMap()
                                        }
                                    }
                                },
                                onDownload = { model ->
                                    genericInfo.downloadChapter(model, target.info.chapters, infoModel, navActions)
                                    scope.launch(Dispatchers.IO) { insertRecent() }
                                },
                                onDeleteDownload = { model ->
                                    genericInfo.deleteDownloadedChapter(model, infoModel)
                                },
                                onTranslate = { chapters, pick -> genericInfo.translateChapters(chapters, infoModel, pick) },
                                onTranslateNext = { from ->
                                    val next = nextChaptersToTranslate(target.info.chapters, from, details.translationStates)
                                    if (next.isEmpty()) notifier.info("Those chapters are already translated")
                                    else genericInfo.translateChapters(next, infoModel)
                                },
                                onCancelTranslate = genericInfo::cancelChapterTranslation,
                                shareChapter = {
                                    scope.launch {
                                        shareAnalytics.log(ItemShared(ItemShared.LINK))
                                        qrCodeRepository.shareUrl(
                                            url = it.url,
                                            title = it.name
                                        )
                                    }
                                },
                                markAsRead = { model, read -> details.markAs(model, read) },
                                favoriteAction = { details.favoriteAction(target.action) },
                                notifyChange = { details.toggleNotify() },
                                globalSearch = { navActions.globalSearch(infoModel.title) },
                                addToList = { item ->
                                    listDao.addToList(
                                        item.item.uuid,
                                        infoModel.title,
                                        infoModel.description,
                                        infoModel.url,
                                        infoModel.imageUrl,
                                        infoModel.source.serviceName
                                    )
                                },
                                addToSaved = {
                                    scope.launch(Dispatchers.IO) {
                                        dao.insertNotification(
                                            NotificationItem(
                                                id = infoModel.hashCode(),
                                                url = infoModel.url,
                                                summaryText = getString(
                                                    Res.string.hadAnUpdate,
                                                    infoModel.title,
                                                    infoModel.chapters.firstOrNull()?.name.orEmpty()
                                                ),
                                                notiTitle = infoModel.title,
                                                imageUrl = infoModel.imageUrl,
                                                source = infoModel.source.serviceName,
                                                contentTitle = infoModel.title
                                            )
                                        )
                                    }
                                },
                                removeFromSaved = {
                                    scope.launch(Dispatchers.IO) {
                                        dao.getNotificationItemFlow(infoModel.url)
                                            .firstOrNull()
                                            ?.let {
                                                dao.deleteNotification(it)
                                                notificationRepository.cancelNotification(it)
                                            }
                                    }
                                },
                                rereadClick = details::reread,
                                bookmarkChapter = { details.toggleBookmark(it) },
                                bookmarkedChapterUrls = details.bookmarkedChapterUrls,
                                selection = ChapterSelectionActions(
                                    selectedUrls = details.selectedChapterUrls,
                                    onToggle = details::toggleSelection,
                                    onSelectAll = details::selectAllChapters,
                                    onInvert = details::invertSelection,
                                    onClear = details::clearSelection,
                                    onMarkAs = details::markChaptersAs,
                                    onRestoreRead = details::restoreReadState,
                                    onSetBookmarked = details::setBookmarked,
                                    onRestoreBookmarks = details::restoreBookmarkState,
                                    onBatchDownload = { genericInfo.batchDownloadChapters(it, infoModel) },
                                    supportsBatchDownload = genericInfo.supportsBatchDownload,
                                )
                            )
                        }
                    )
                }
            }
        }
    }
}

/** Opens [model], then runs [recordVisit] if this app can open chapters at all. */
internal suspend fun KmpGenericInfo.openChapter(
    model: KmpChapterModel,
    infoModel: KmpInfoModel,
    navActions: NavigationActions,
    seedColor: Int?,
    recordVisit: suspend () -> Unit,
) {
    chapterOnClick(model, infoModel.chapters, infoModel, navActions, seedColor)
    if (opensChapters) recordVisit()
}

data class DetailsActions(
    val onClick: (KmpChapterModel) -> Unit,
    val onDownload: (KmpChapterModel) -> Unit,
    val onDeleteDownload: (KmpChapterModel) -> Unit,
    val shareChapter: (KmpChapterModel) -> Unit,
    val markAsRead: (KmpChapterModel, Boolean) -> Unit,
    val favoriteAction: () -> Unit,
    val notifyChange: () -> Unit,
    val globalSearch: () -> Unit,
    val addToList: suspend (CustomList) -> Boolean,
    val addToSaved: suspend () -> Unit,
    val removeFromSaved: suspend () -> Unit,
    val rereadClick: () -> Unit,
    val bookmarkChapter: (KmpChapterModel) -> Unit = {},
    val bookmarkedChapterUrls: Set<String> = emptySet(),
    val selection: ChapterSelectionActions = ChapterSelectionActions(),
    /** Translates whole chapters, in the order given. */
    val onTranslate: (List<KmpChapterModel>, pick: Boolean) -> Unit = { _, _ -> },
    val onCancelTranslate: (KmpChapterModel) -> Unit = {},
    /** Translates this chapter and the next ones in reading order; the screen picks which. */
    val onTranslateNext: (KmpChapterModel) -> Unit = {},
    /** Fetches the item again, skipping the cache (the overflow menu's Refresh). */
    val refresh: () -> Unit = {},
    /** Read in composition, so the menu and progress line follow it without recreating these actions. */
    val isRefreshing: () -> Boolean = { false },
)

@OptIn(
    ExperimentalAnimationApi::class,
    ExperimentalComposeUiApi::class,
    ExperimentalFoundationApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalMediaQueryApi::class
)
@Composable
private fun DetailContent(
    dao: ItemDao,
    details: DetailsViewModel,
    state: DetailState.Success,
    windowSize: WindowSizeClass,
    shareChapter: Boolean,
    showDownload: Boolean,
    detailsActions: DetailsActions,
    notesVm: DetailsNotesViewModel = koinViewModel { parametersOf(state.info.url, state.info.title) },
) {
    val isSaved by remember(state.info.url) { dao.doesNotificationExistFlow(state.info.url) }
        .collectAsStateWithLifecycle(false)

    val tldrAvailable by details.tldrAvailable.collectAsStateWithLifecycle()
    val canTranslate by details.canTranslate.collectAsStateWithLifecycle()
    val tldrState by details.tldr.collectAsStateWithLifecycle()
    val tldrTranslating by details.tldrTranslating.collectAsStateWithLifecycle()
    val tldrTranslated by details.tldrTranslated.collectAsStateWithLifecycle()
    val moodMoods by details.moods.moods.collectAsStateWithLifecycle()
    val moodCustom by details.moods.customMoods.collectAsStateWithLifecycle()
    val moodVisible by details.moods.visible.collectAsStateWithLifecycle()
    val moodCanSuggest by details.moods.canSuggest.collectAsStateWithLifecycle()
    val moodSuggesting by details.moods.suggesting.collectAsStateWithLifecycle()
    val moodSheetOpen by details.moods.sheetOpen.collectAsStateWithLifecycle()
    val moodUi = MoodUi(
        visible = moodVisible,
        moods = moodMoods,
        customMoods = moodCustom,
        canSuggest = moodCanSuggest,
        suggesting = moodSuggesting,
        onSuggest = details::suggestMoods,
        onToggle = details.moods::toggle,
        onRemove = details.moods::remove,
        onCreate = details.moods::create,
        suggestFailed = details.moods.suggestFailed,
        sheetOpen = moodSheetOpen,
        onOpenSheet = details.moods::openSheet,
        onCloseSheet = details.moods::closeSheet,
    )
    val tldr = TldrUi(
        available = tldrAvailable,
        state = tldrState,
        translating = tldrTranslating,
        translated = tldrTranslated,
        onShow = details::showTldr,
        onHide = details::hideTldr,
    )

    // Shown while the header loads its cover: the card's handed-off cover, else the saved blur hash
    val coverPlaceholder = remember(details.imageBitmap, details.blurHash) {
        details.imageBitmap?.let(::BitmapPainter) ?: details.blurHash
    }

    when (windowSize.widthSizeClass) {
        WindowWidthSizeClass.Expanded -> {
            DetailsViewLandscape(
                info = state.info,
                isSaved = isSaved,
                shareChapter = shareChapter,
                isFavorite = state.action is DetailFavoriteAction.Remove,
                chapters = details.chapters,
                description = details.description,
                onTranslateDescription = details::translateDescription,
                showDownloadButton = { showDownload },
                canNotify = details.dbModel?.shouldCheckForUpdate == true,
                onPaletteSet = { details.palette = it },
                blurHash = coverPlaceholder,
                // Keep the cover handed off by the card so the palette isn't rebuilt from the same image
                onBitmapSet = { if (details.imageBitmap == null) details.imageBitmap = it },
                detailsActions = detailsActions,
                notesVm = notesVm,
                downloadStates = details.downloadStates,
                translationStates = details.translationStates,
                canTranslate = canTranslate,
                tldr = tldr,
                moods = moodUi,
            )
        }

        else -> {
            DetailsView(
                info = state.info,
                isSaved = isSaved,
                shareChapter = shareChapter,
                isFavorite = state.action is DetailFavoriteAction.Remove,
                chapters = details.chapters,
                description = details.description,
                onTranslateDescription = details::translateDescription,
                showDownloadButton = { showDownload },
                canNotify = details.dbModel?.shouldCheckForUpdate == true,
                onPaletteSet = { details.palette = it },
                // Keep the cover handed off by the card so the palette isn't rebuilt from the same image
                onBitmapSet = { if (details.imageBitmap == null) details.imageBitmap = it },
                blurHash = coverPlaceholder,
                detailsActions = detailsActions,
                notesVm = notesVm,
                downloadStates = details.downloadStates,
                translationStates = details.translationStates,
                canTranslate = canTranslate,
                tldr = tldr,
                moods = moodUi,
            )
        }
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalMaterial3AdaptiveApi::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
private fun DetailLoading(
    details: DetailsViewModel,
    windowSize: WindowSizeClass,
    uriHandler: UriHandler = LocalUriHandler.current,
) {
    val qrCodeRepository = koinInject<QrCodeRepository>()
    val shareAnalytics = koinInject<Analytics>()
    val scope = rememberCoroutineScope()
    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.zIndex(2f),
                title = {
                    Text(
                        details.itemModel?.title.orEmpty(),
                        maxLines = 1
                    )
                },
                navigationIcon = { BackButton() },
                actions = {
                    IconButton(
                        onClick = {
                            scope.launch {
                                shareAnalytics.log(ItemShared(ItemShared.LINK))
                                qrCodeRepository.shareUrl(
                                    details.itemModel?.url.orEmpty(),
                                    details.itemModel?.title.orEmpty()
                                )
                            }
                        }
                    ) { Icon(Icons.Default.Share, stringResource(Res.string.uc_share)) }

                    IconButton(
                        onClick = {
                            details.itemModel?.url?.let { uriHandler.openUri(it) }
                        }
                    ) { Icon(Icons.Default.OpenInBrowser, stringResource(Res.string.view_source_in_browser)) }

                    IconButton(onClick = {}) { Icon(Icons.Default.MoreVert, null) }
                },
            )
        },
        floatingActionButton = {
            if (windowSize.widthSizeClass != WindowWidthSizeClass.Expanded) {
                // Stand-in for DetailFloatingActionButtonMenu's toggle button
                FloatingActionButtonMenu(
                    expanded = false,
                    button = {
                        ToggleFloatingActionButton(
                            checked = false,
                            onCheckedChange = {},
                            modifier = Modifier.m3placeholder(
                                true,
                                shape = MaterialTheme.shapes.large,
                                highlight = PlaceholderHighlight.shimmer()
                            )
                        ) { Icon(Icons.Default.Add, null) }
                    },
                    modifier = Modifier.padding(LocalNavHostPadding.current)
                ) {}
            }
        }
    ) { padding ->
        val itemModel = details.itemModel
        @Composable
        fun Header(possibleDescription: @Composable () -> Unit = {}) = PlaceHolderHeader(
            bitmapPainter = details.blurHash,
            imageUrl = itemModel?.imageUrl,
            title = itemModel?.title,
            sourceName = itemModel?.source?.displayName,
            coverBitmap = details.handedOffCover,
            possibleDescription = possibleDescription,
        )

        // Same layout split as DetailContent
        when (windowSize.widthSizeClass) {
            WindowWidthSizeClass.Expanded -> {
                val navigator = rememberListDetailPaneScaffoldNavigator<Int>()
                ListDetailPaneScaffold(
                    directive = navigator.scaffoldDirective,
                    value = navigator.scaffoldValue,
                    paneExpansionState = rememberPaneExpansionState(keyProvider = navigator.scaffoldValue),
                    paneExpansionDragHandle = { VerticalDragHandle() },
                    listPane = {
                        val b = MaterialTheme.colorScheme.surface
                        val c = MaterialTheme.colorScheme.primary
                        NormalOtakuScaffold(
                            bottomBar = {
                                BottomAppBar(
                                    actions = {
                                        repeat(3) {
                                            IconButton(onClick = {}, enabled = false) {
                                                Icon(
                                                    Icons.Default.MoreVert,
                                                    contentDescription = null,
                                                    modifier = Modifier.m3placeholder(
                                                        true,
                                                        shape = CircleShape,
                                                        highlight = PlaceholderHighlight.shimmer()
                                                    )
                                                )
                                            }
                                        }
                                    },
                                    windowInsets = BottomAppBarDefaults.windowInsets,
                                    modifier = Modifier.padding(LocalNavHostPadding.current)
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
                                Header {
                                    PlaceholderDescription(
                                        description = itemModel?.description,
                                        horizontalPadding = 4.dp,
                                        maxLines = Int.MAX_VALUE
                                    )
                                }
                            }
                        }
                    },
                    detailPane = { PlaceholderChapterList(modifier = Modifier.fillMaxSize()) },
                    modifier = Modifier.padding(padding)
                )
            }

            else -> {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    Header()
                    PlaceholderDescription(
                        description = itemModel?.description,
                        horizontalPadding = 16.dp
                    )
                    PlaceholderChapterList()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailError(
    details: DetailsViewModel,
    uriHandler: UriHandler = LocalUriHandler.current,
    state: DetailState.Error,
) {
    val qrCodeRepository = koinInject<QrCodeRepository>()
    val shareAnalytics = koinInject<Analytics>()
    val scope = rememberCoroutineScope()
    val navActions = LocalNavActions.current
    val autoSearch by details.autoSearchOnError.collectAsStateWithLifecycle()
    var showMenu by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.zIndex(2f),
                title = {
                    Text(
                        details.itemModel?.title.orEmpty(),
                        maxLines = 1
                    )
                },
                navigationIcon = { BackButton() },
                actions = {
                    IconButton(
                        onClick = {
                            scope.launch {
                                shareAnalytics.log(ItemShared(ItemShared.LINK))
                                qrCodeRepository.shareUrl(
                                    details.itemModel?.url.orEmpty(),
                                    details.itemModel?.title.orEmpty()
                                )
                            }
                        }
                    ) { Icon(Icons.Default.Share, stringResource(Res.string.uc_share)) }

                    IconButton(
                        onClick = {
                            details.itemModel?.url?.let { uriHandler.openUri(it) }
                        }
                    ) { Icon(Icons.Default.OpenInBrowser, stringResource(Res.string.view_source_in_browser)) }

                    Box {
                        IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, null) }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.details_error_auto_search_menu)) },
                                onClick = { details.setAutoSearchOnError(!autoSearch) },
                                trailingIcon = {
                                    Checkbox(
                                        checked = autoSearch,
                                        onCheckedChange = { details.setAutoSearchOnError(it) },
                                    )
                                },
                            )
                        }
                    }
                },
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding),
            contentAlignment = Alignment.Center
        ) {
            DetailErrorContent(
                sourceName = details.itemModel?.source?.let { it.displayName.ifEmpty { it.serviceName } }.orEmpty(),
                message = state.e.message,
                isRefreshing = details.isRefreshing,
                otherSources = details.otherSources,
                promoteFindElsewhere = details.promoteFindElsewhere,
                onRetry = details::refresh,
                onFindElsewhere = { navActions.globalSearch(details.itemModel?.title) },
                onOpen = { navActions.replaceDetails(it) },
            )
        }
    }
}

@OptIn(ExperimentalTime::class, ExperimentalMaterial3ExpressiveApi::class)
@ExperimentalMaterial3Api
@Composable
fun ChapterItem(
    c: KmpChapterModel,
    readUrls: Set<String>,
    isBookmarked: Boolean,
    showDownload: () -> Boolean,
    swipeBehavior: DetailsChapterSwipeBehaviorHandle,
    detailsActions: DetailsActions,
    downloadUiState: ChapterDownloadUiState = ChapterDownloadUiState.None,
    translationUiState: ChapterTranslationUiState = ChapterTranslationUiState.None,
    canTranslate: Boolean = false,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelection: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val updatedIsRead by rememberUpdatedState(c.url in readUrls)
    val updatedAnimated = updateTransition(updatedIsRead)

    val revealTap = rememberRevealTapState()

    // The reader reveals itself from where the row was touched
    fun openChapter() {
        revealTap.lastFraction?.let { ChapterRevealOrigins.record(c.url, it) }
        detailsActions.onClick(c)
    }

    fun swipeBehavior(behavior: DetailsChapterSwipeBehavior) {
        when (behavior) {
            DetailsChapterSwipeBehavior.MarkAsRead -> detailsActions.markAsRead(c, !updatedIsRead)
            DetailsChapterSwipeBehavior.Read -> openChapter()
            DetailsChapterSwipeBehavior.Nothing -> {}
        }
    }

    val dismissState = rememberSwipeToDismissBoxState()
    // Apps without chapter translation skip the flash and the animated slot entirely
    val finishFlash = if (canTranslate) rememberTranslationFinishFlash(translationUiState) else Color.Transparent
    val translationStatusLine = if (canTranslate) translationUiState.statusLine() else null
    // Desktop right-click entries; none without chapter translation, so the menu stays as before
    val tabMenuEntries = remember(c, detailsActions, canTranslate) {
        if (!canTranslate) emptyList()
        else {
            val icon: @Composable () -> Unit = {
                Icon(Icons.Default.Translate, null, tint = translateArcColor(MaterialTheme.colorScheme.surface))
            }
            listOf(
                TabMenuEntry("Translate this chapter", { detailsActions.onTranslate(listOf(c), false) }, icon),
                TabMenuEntry("Translate next 5 chapters", { detailsActions.onTranslateNext(c) }, icon),
            )
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        onDismiss = { value ->
            scope.launch {
                launch {
                    when (value) {
                        SwipeToDismissBoxValue.EndToStart -> swipeBehavior(swipeBehavior.detailsChapterSwipeBehaviorEndToStart)
                        SwipeToDismissBoxValue.StartToEnd -> swipeBehavior(swipeBehavior.detailsChapterSwipeBehaviorStartToEnd)
                        SwipeToDismissBoxValue.Settled -> {}
                    }
                }
                dismissState.reset()
            }
        },
        enableDismissFromEndToStart = !selectionMode && swipeBehavior.detailsChapterSwipeBehaviorEndToStart != DetailsChapterSwipeBehavior.Nothing,
        enableDismissFromStartToEnd = !selectionMode && swipeBehavior.detailsChapterSwipeBehaviorStartToEnd != DetailsChapterSwipeBehavior.Nothing,
        backgroundContent = {
            ChapterSwipeBackground(dismissState, swipeBehavior, updatedIsRead)
        },
        modifier = modifier
            .fillMaxWidth()
            .trackRevealTap(revealTap)
            // Selection mode clicks toggle selection, so there is nothing to open in a tab
            .then(if (selectionMode) Modifier else Modifier.tabTarget(::openChapter, extra = tabMenuEntries))
    ) {
        ListItem(
            onClick = { if (selectionMode) onToggleSelection() else openChapter() },
            onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggleSelection()
            },
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(
                        visible = selectionMode,
                        enter = fadeIn() + expandHorizontally(),
                        exit = fadeOut() + shrinkHorizontally()
                    ) {
                        ChapterSelectionIndicator(
                            isSelected = isSelected,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                    ChapterUnreadDot(
                        transition = updatedAnimated,
                        size = if (selectionMode) 6.dp else 12.dp
                    )
                }
            },
            content = {
                Text(
                    c.name,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            overlineContent = (translationStatusLine ?: c.uploaded)
                .takeIf { it.isNotEmpty() }
                ?.let { line ->
                    {
                        Text(
                            line,
                            color = if (translationStatusLine == null) Color.Unspecified else when (translationUiState) {
                                // Lemon text only reads on a dark surface
                                is ChapterTranslationUiState.WaitingForWifi if MaterialTheme.colorScheme.surface.luminance() < 0.5f -> TranslateLemon
                                is ChapterTranslationUiState.Failed -> MaterialTheme.colorScheme.error
                                else -> Color.Unspecified
                            }
                        )
                    }
                },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val downloadIndicator: @Composable () -> Unit = {
                        when (downloadUiState) {
                            is ChapterDownloadUiState.Downloading -> CircularWavyProgressIndicator(
                                progress = { downloadUiState.fraction },
                                stroke = Stroke(width = 2f),
                                modifier = Modifier.size(24.dp),
                            )

                            ChapterDownloadUiState.Queued -> CircularWavyProgressIndicator(
                                stroke = Stroke(width = 2f),
                                modifier = Modifier.size(24.dp),
                            )

                            ChapterDownloadUiState.Downloaded -> Icon(
                                Icons.Default.DownloadDone,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )

                            ChapterDownloadUiState.None -> {}
                        }
                    }
                    if (canTranslate) ChapterTrailingStatus(translationUiState, download = downloadIndicator)
                    else downloadIndicator()
                    AnimatedVisibility(
                        visible = !selectionMode,
                        enter = fadeIn() + expandHorizontally(),
                        exit = fadeOut() + shrinkHorizontally()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { detailsActions.bookmarkChapter(c) }) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                    contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark chapter",
                                    tint = if (isBookmarked) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { detailsActions.shareChapter(c) }) {
                                Icon(Icons.Default.Share, stringResource(Res.string.uc_share))
                            }
                        }
                    }
                }
            },
            selected = if (selectionMode) isSelected else !updatedIsRead,
            colors = if (selectionMode) {
                ListItemDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            } else {
                ListItemDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                )
            }.let { colors ->
                if (finishFlash.alpha == 0f) colors
                else colors.copy(
                    containerColor = finishFlash.compositeOver(colors.containerColor),
                    selectedContainerColor = finishFlash.compositeOver(colors.selectedContainerColor),
                )
            },
            modifier = Modifier
                .wrapContentHeight()
                .fillMaxWidth()
                .semantics { selected = selectionMode && isSelected }
        )
    }
}
