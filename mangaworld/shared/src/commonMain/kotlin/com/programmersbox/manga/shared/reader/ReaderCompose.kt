package com.programmersbox.manga.shared.reader

import com.programmersbox.manga.shared.settings.readerbar.ReaderBarSettingsRoute
import androidx.compose.ui.platform.testTag
import com.programmersbox.kmpuiviews.presentation.ProfileTags
import kotlinx.coroutines.flow.first
import com.programmersbox.telemetry.CrashReporter
import androidx.compose.ui.layout.onPlaced
import com.programmersbox.kmpuiviews.theme.SeedColorTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.togetherWith
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import io.kamel.image.KamelImage
import io.kamel.image.asyncPainterResource
import io.ktor.client.request.header
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.datastore.mangasettings.ImageLoaderType
import com.programmersbox.datastore.mangasettings.ReaderType
import com.programmersbox.kmpuiviews.presentation.components.OtakuPullToRefreshBox
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.presentation.components.blurkind.rememberBlurKindState
import com.programmersbox.kmpuiviews.presentation.components.blurkind.setBlurKind
import com.programmersbox.kmpuiviews.presentation.components.blurkind.setBlurKindSource
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.utils.RecordTimeSpentDoing
import com.programmersbox.manga.shared.reader.curl.ExperimentalPageCurlApi
import com.programmersbox.manga.shared.reader.curl.PageCurl
import com.programmersbox.manga.shared.reader.curl.PageCurlState
import com.programmersbox.manga.shared.reader.curl.rememberPageCurlConfig
import com.programmersbox.manga.shared.reader.curl.rememberPageCurlState
import com.programmersbox.manga.shared.settings.orWorkingLoader
import com.programmersbox.mangasettings.MangaNewSettingsHandling
import com.programmersbox.sharedcomponents.components.HideNavBarWhileOnScreen
import dev.chrisbanes.haze.HazeProgressive
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.engawapg.lib.zoomable.ExperimentalZoomableApi
import net.engawapg.lib.zoomable.rememberZoomState
import net.engawapg.lib.zoomable.zoomableWithScroll
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import androidx.compose.runtime.CompositionLocalProvider
import com.programmersbox.manga.pagetranslate.reader.PageTranslationControllerFactory
import com.programmersbox.manga.shared.reader.translate.BubbleRef
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.programmersbox.manga.shared.reader.translate.BubblePanel
import com.programmersbox.manga.shared.reader.translate.BubbleSheet
import com.programmersbox.manga.shared.reader.translate.LocalPageTranslation
import com.programmersbox.manga.shared.reader.translate.PageTranslationHost
import com.programmersbox.manga.shared.reader.translate.TranslateOptionsPopup
import com.programmersbox.manga.shared.reader.translate.TranslateSetupSheet
import com.programmersbox.manga.shared.reader.translate.TranslateStatusChip
import com.programmersbox.manga.shared.translate.MangaPageTranslationRoute
import com.programmersbox.manga.shared.reader.translate.peekable
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.datastore.mangasettings.ReaderBarShape
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.manga.shared.reader.bar.ReaderBar
import com.programmersbox.manga.shared.reader.bar.ReaderBarActions
import com.programmersbox.manga.shared.reader.bar.ReaderBarEditor
import com.programmersbox.manga.shared.reader.bar.ReaderBarState
import com.programmersbox.manga.shared.reader.bar.readerBarDevice
import com.programmersbox.manga.shared.reader.bar.toShape
import com.programmersbox.manga.shared.reader.bar.TranslateOptionsAnchor
import com.programmersbox.manga.shared.reader.bar.translateOptionsAnchor
import com.programmersbox.manga.shared.reader.translate.translateButtonState
import com.programmersbox.manga.shared.reader.translate.translateTargetLabel
import com.programmersbox.manga.shared.reader.translate.twoFingerPeek
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.absoluteValue
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.TransformOrigin

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalZoomableApi::class, ExperimentalPageCurlApi::class)
@ExperimentalMaterial3Api
@ExperimentalComposeUiApi
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun ReadView(
    mangaSettingsHandling: MangaNewSettingsHandling = koinInject(),
    viewModel: ReadViewModel = koinViewModel(),
) {
    SeedColorTheme(viewModel.seedColor) {
        ReadViewContent(mangaSettingsHandling, viewModel)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalZoomableApi::class, ExperimentalPageCurlApi::class)
@ExperimentalMaterial3Api
@ExperimentalComposeUiApi
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
private fun ReadViewContent(
    mangaSettingsHandling: MangaNewSettingsHandling,
    viewModel: ReadViewModel,
) {
    HideNavBarWhileOnScreen()
    RecordTimeSpentDoing()

    val blurKind = rememberBlurKindState()
    val includeInsets by mangaSettingsHandling.rememberIncludeInsetsForReader()
    var insetsController by insetsController(includeInsets)


    val scope = rememberCoroutineScope()

    val navActions = LocalNavActions.current

    val settings = LocalSettingsHandling.current

    val isBookmarked by viewModel.isChapterBookmarked.collectAsStateWithLifecycle(initialValue = false)

    val isAmoledMode by settings.rememberIsAmoledMode()

    var readerType by mangaSettingsHandling.rememberReaderType()

    val userGestureAllowed by mangaSettingsHandling.rememberUserGestureEnabled()

    val pagerState = rememberPagerState(
        initialPage = 0,
        initialPageOffsetFraction = 0f
    ) { viewModel.pageItems.size.coerceAtLeast(1) }

    val listState = rememberLazyListState()
    val curlState = rememberPageCurlState(initialCurrent = 0)
    val zoomState = rememberZoomState()

    var pageMenu by remember { mutableStateOf<PageMenuRequest?>(null) }
    var readerContainerSize by remember { mutableStateOf(IntSize.Zero) }

    // Reads list / pager state, so only call from a press, click or key callback
    fun readerPageAt(pointerY: Float?) = resolveReaderPage(
        readerType = readerType,
        pageItems = viewModel.pageItems,
        currentChapter = viewModel.currentChapter,
        listState = listState,
        pagerState = pagerState,
        curlState = curlState,
        pointerY = pointerY,
        zoomScale = zoomState.scale,
    )

    fun editCurrentPage() {
        readerPageAt(null)?.let { viewModel.openPageEdit(PageEditRequest(it, TransformOrigin.Center, PageEditMode.Edit)) }
    }

    fun onPageMenuAction(menu: PageMenuRequest, mode: PageEditMode) {
        pageMenu = null
        val origin = if (readerContainerSize.width > 0 && readerContainerSize.height > 0) {
            TransformOrigin(menu.anchor.x / readerContainerSize.width, menu.anchor.y / readerContainerSize.height)
        } else {
            TransformOrigin.Center
        }
        viewModel.openPageEdit(PageEditRequest(menu.page, origin, mode))
    }

    val currentChapterPageOffset by remember {
        derivedStateOf {
            viewModel.pageItems.indexOfFirst {
                it is PageItem.Page && it.chapterListIndex == viewModel.currentChapter
            }.coerceAtLeast(0)
        }
    }

    // List and Pager index all of pageItems; FlipPager and CurlPager only the current chapter's pages
    fun toLocalPage(globalIndex: Int) = (globalIndex - currentChapterPageOffset).coerceAtLeast(0)
    fun pagerToGlobal(page: Int) = if (readerType == ReaderType.FlipPager) currentChapterPageOffset + page else page
    fun globalToPager(globalIndex: Int) = if (readerType == ReaderType.FlipPager) toLocalPage(globalIndex) else globalIndex

    val currentPage by remember {
        derivedStateOf {
            when (readerType) {
                ReaderType.List -> toLocalPage(listState.firstVisibleItemIndex)
                ReaderType.Pager -> toLocalPage(pagerState.currentPage)
                ReaderType.FlipPager -> pagerState.currentPage
                ReaderType.CurlPager -> curlState.current
            }
        }
    }

    val loadedPagesInCurrentChapter by remember {
        derivedStateOf {
            viewModel.pageItems.count {
                it is PageItem.Page && it.chapterListIndex == viewModel.currentChapter
            }
        }
    }
    val pagesInCurrentChapter by remember { derivedStateOf { loadedPagesInCurrentChapter.coerceAtLeast(1) } }

    // Feeds the reading_session event; the ViewModel sends it when the reader closes
    LaunchedEffect(currentPage, viewModel.currentChapter, loadedPagesInCurrentChapter) {
        viewModel.pageShown(currentPage, loadedPagesInCurrentChapter)
    }

    val paddingPage by mangaSettingsHandling.pagePadding
        .flow
        .collectAsStateWithLifecycle(initialValue = 4)

    val savedImageLoaderType by mangaSettingsHandling.rememberImageLoaderType()
    val imageLoaderType = savedImageLoaderType.orWorkingLoader()
    val crashReporter = koinInject<CrashReporter>()
    LaunchedEffect(imageLoaderType) { crashReporter.setKey("image_loader", imageLoaderType.toString()) }

    val isWidthAdjustable = isReaderWidthAdjustable
    val savedWidthFraction by mangaSettingsHandling.readerWidthFraction.flow.collectAsStateWithLifecycle(1f)
    // Kept locally so dragging the dividers doesn't write to the datastore every frame
    var readerWidthFraction by remember(savedWidthFraction) { mutableFloatStateOf(savedWidthFraction) }

    val chapterBanner = remember { ChapterBannerState() }
    val chapterSlide = remember { Animatable(0f) }
    val chapterSlideSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    // Direction of a slide waiting for the new chapter's pages, so it doesn't play over an empty reader
    var pendingSlide by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(pendingSlide) {
        val direction = pendingSlide ?: return@LaunchedEffect
        snapshotFlow {
            viewModel.pageItems.any { it is PageItem.Page && it.chapterListIndex == viewModel.currentChapter }
        }.first { it }
        chapterSlide.snapTo(direction)
        // Clear only after the slide: changing the key earlier would cancel this effect mid-slide
        chapterSlide.animateTo(0f, chapterSlideSpec)
        pendingSlide = null
    }

    // Called only from Next/Previous buttons and the drawer, never from scrolling across a chapter boundary
    fun onChapterChange(chapterName: String, isNext: Boolean?) {
        chapterBanner.show(chapterName)
        if (isNext != null && readerType != ReaderType.List) {
            pendingSlide = if (isNext) 1f else -1f
        }
    }

    val listShowItems by remember { derivedStateOf { listState.isScrolledToTheEnd() && readerType == ReaderType.List } }
    val pagerShowItems by remember {
        derivedStateOf {
            readerType != ReaderType.List &&
                    viewModel.pageItems.getOrNull(pagerToGlobal(pagerState.currentPage)) is PageItem.ChapterTransition
        }
    }

    val listIndex by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0 } }
    LaunchedEffect(listIndex, pagerState.currentPage, viewModel.showInfo) {
        if (viewModel.firstScroll && (listIndex > 0 || pagerState.currentPage > 0)) {
            viewModel.showInfo = false
            viewModel.firstScroll = false
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            // Only the reader on screen drives the others: the index mappings don't round-trip at boundaries
            if (readerType != ReaderType.Pager && readerType != ReaderType.FlipPager) return@collect
            val globalIndex = pagerToGlobal(page)
            listState.scrollToItem(globalIndex)
            runCatching { curlState.snapTo(toLocalPage(globalIndex)) }
            // FlipPager pages aren't pageItems indices
            if (readerType != ReaderType.Pager) return@collect
            val item = viewModel.pageItems.getOrNull(page)
            if (item is PageItem.ChapterTransition) {
                viewModel.onTransitionReached(item, scrolledBackward = pagerState.lastScrolledBackward)
            }
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect {
            if (readerType != ReaderType.List) return@collect
            pagerState.scrollToPage(globalToPager(it))
            runCatching { curlState.snapTo(toLocalPage(it)) }
        }
    }

    LaunchedEffect(curlState) {
        snapshotFlow { curlState.current }.collect {
            if (readerType != ReaderType.CurlPager) return@collect
            val globalIndex = currentChapterPageOffset + it
            pagerState.scrollToPage(globalToPager(globalIndex))
            listState.scrollToItem(globalIndex)
        }
    }

    // The pager's index means something else in FlipPager, so re-place it from the list on a switch
    LaunchedEffect(readerType) {
        pagerState.scrollToPage(globalToPager(listState.firstVisibleItemIndex))
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo }
            .collect { visibleItems ->
                visibleItems.forEach { itemInfo ->
                    val item = viewModel.pageItems.getOrNull(itemInfo.index) ?: return@forEach
                    if (item is PageItem.ChapterTransition) {
                        viewModel.onTransitionReached(item, scrolledBackward = listState.lastScrolledBackward)
                    }
                }
            }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.firstOrNull()?.index }
            .collect { index ->
                (viewModel.pageItems.getOrNull(index ?: return@collect) as? PageItem.Page)
                    ?.chapterListIndex
                    ?.let { viewModel.updateCurrentChapter(it) }
            }
    }

    val showItems by remember { derivedStateOf { viewModel.showInfo || listShowItems || pagerShowItems } }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var showBottomSheet by remember { mutableStateOf(false) }

    val pageIndicatorStyle by mangaSettingsHandling.rememberPageIndicatorStyle()

    // localIndex is 0-based within the current chapter
    fun jumpToPage(localIndex: Int) {
        val globalIndex = currentChapterPageOffset + localIndex
        when (readerType) {
            ReaderType.List -> scope.launch { listState.animateScrollToItem(globalIndex) }
            ReaderType.Pager -> scope.launch { pagerState.animateScrollToPage(globalIndex) }
            ReaderType.FlipPager -> scope.launch { pagerState.animateScrollToPage(localIndex) }
            ReaderType.CurlPager -> scope.launch { curlState.snapTo(localIndex) }
        }
    }

    LaunchedEffect(showItems) {
        if (includeInsets) insetsController = showItems
    }

    BackHandler(drawerState.isOpen || showBottomSheet) {
        scope.launch {
            when {
                drawerState.isOpen -> drawerState.close()
                showBottomSheet -> showBottomSheet = false
            }
        }
    }

    AddToFavoritesDialog(
        show = viewModel.addToFavorites.shouldShow,
        onDismiss = { viewModel.addToFavorites = viewModel.addToFavorites.copy(hasShown = true) },
        onAddToFavorites = viewModel::addToFavorites
    )

    var settingsPopup by remember { mutableStateOf(false) }

    if (settingsPopup) {
        SettingsSheet(
            onDismiss = { settingsPopup = false },
            mangaSettingsHandling = mangaSettingsHandling,
            readerType = readerType,
            readerTypeChange = { readerType = it },
            onReaderBarClick = {
                settingsPopup = false
                navActions.navigateTo(ReaderBarSettingsRoute)
            },
        )
    }

    if (showBottomSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBottomSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            val currentChapterPageUrls by remember {
                derivedStateOf {
                    viewModel.pageItems
                        .filterIsInstance<PageItem.Page>()
                        .filter { it.chapterListIndex == viewModel.currentChapter }
                        .map { it.url }
                }
            }
            SheetView(
                readVm = viewModel,
                onSheetHide = { showBottomSheet = false },
                currentPage = currentPage,
                pages = currentChapterPageUrls,
                onPageChange = ::jumpToPage,
            )
        }
    }

    val platformActions = rememberReaderPlatformActions()
    val windowSizeClass = LocalWindowSizeClass.current
    val barDevice = readerBarDevice(windowSizeClass.widthSizeClass, windowSizeClass.heightSizeClass, platformActions.barDevices)
    val barLayout by mangaSettingsHandling.rememberReaderBarLayout(barDevice)
    val optionsAnchor = barLayout
        ?.let { translateOptionsAnchor(it, translateOnTopBar = platformActions.translateInToolbar) }
        ?: TranslateOptionsAnchor.None

    // Page translation: no factory registered means no controller, and the reader is unchanged.
    val translationFactory = getKoin().getOrNull<PageTranslationControllerFactory>()
    val translation = remember(viewModel, translationFactory) { viewModel.attachTranslation(translationFactory) }
    // 文A the user placed (bar, More, or desktop's top bar) always shows; tapping it without a translator opens setup.
    val translateOn = translateButtonState(translation, alwaysShow = optionsAnchor != TranslateOptionsAnchor.None)
    val translateLabel = translateTargetLabel(translation)
    // The From / To popover; it opens whether translation is on or not.
    var translateOptionsOpen by remember { mutableStateOf(false) }
    // Shift+T shows the bars so the popover has its anchor; closing it puts them back as they were.
    var barsBeforeOptions by remember { mutableStateOf<Boolean?>(null) }
    // The popover lives in the bars: hiding them closes it, so it doesn't come back when they show again.
    LaunchedEffect(showItems) {
        if (!showItems) {
            translateOptionsOpen = false
            barsBeforeOptions = null
        }
    }
    val chapterPageUrls by remember {
        derivedStateOf {
            viewModel.pageItems
                .filterIsInstance<PageItem.Page>()
                .filter { it.chapterListIndex == viewModel.currentChapter }
                .map { it.url }
        }
    }
    val translateOptions: @Composable () -> Unit = {
        if (translateOptionsOpen && translation != null) {
            TranslateOptionsPopup(
                translation,
                onDismiss = {
                    translateOptionsOpen = false
                    barsBeforeOptions?.let { viewModel.showInfo = it }
                    barsBeforeOptions = null
                },
                visibleUrl = { chapterPageUrls.getOrNull(currentPage) },
                onAddReader = { navActions.navigateTo(MangaPageTranslationRoute) },
            )
        }
    }
    // The tapped bubble's sheet (translation on only: bubbles take taps only then).
    var bubbleSheet by remember { mutableStateOf<BubbleRef?>(null) }
    // The translated page a two-finger hold is peeking at; it shows its original until release.
    var peekUrl by remember { mutableStateOf<String?>(null) }
    // Desktop: held Alt peeks at the original of every visible page.
    var altPeek by remember { mutableStateOf(false) }
    // Desktop: the bubble panel, open by default whenever translation is on; the top bar hides it for the session.
    var bubblePanelOpen by rememberSaveable { mutableStateOf(true) }
    // A panel field is open: the reader's keys go to it.
    var panelEditing by remember { mutableStateOf(false) }
    // The bubble the mouse is over, on the page or in the panel.
    var hoveredBubble by remember { mutableStateOf<BubbleRef?>(null) }
    // Read only when a press comes in, to leave presses in the panel to its open field.
    val scaffoldCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val panelCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // Desktop Compare: the divider's fraction of the page width, or null when off.
    var compareAt by remember { mutableStateOf<Float?>(null) }
    // On / off only, so dragging the divider never recomposes the reader.
    val compareOn by remember { derivedStateOf { compareAt != null } }
    // Compare and the bubble panel are desktop tools, offered only while translation is on.
    val barCompareOn = compareOn.takeIf { platformActions.translateInToolbar && translateOn == true }
    val barBubblePanelOpen = bubblePanelOpen.takeIf { platformActions.translateInToolbar && translateOn == true }
    var compareSlide by remember { mutableStateOf<Job?>(null) }
    val reducedMotion = rememberReducedMotion()
    fun moveCompare(fraction: Float?) {
        compareSlide?.cancel()
        compareSlide = null
        compareAt = fraction
    }
    // Turning on slides the divider in from the right edge.
    fun toggleCompare() {
        if (compareAt != null || reducedMotion) {
            moveCompare(if (compareAt != null) null else COMPARE_START)
            return
        }
        moveCompare(1f)
        compareSlide = scope.launch {
            animate(1f, COMPARE_START, animationSpec = tween(COMPARE_SLIDE_MILLIS)) { value, _ -> compareAt = value }
        }
    }
    // Alt+Tab never leaves the peek stuck.
    val windowInfo = LocalWindowInfo.current
    val windowFocused = windowInfo.isWindowFocused
    LaunchedEffect(windowFocused) { if (!windowFocused) altPeek = false }
    // A popup, sheet or drawer takes the keys, so the reader may never see Alt go up.
    val popupOpen = translateOptionsOpen || bubbleSheet != null || pageMenu != null || settingsPopup ||
            showBottomSheet || drawerState.targetValue == DrawerValue.Open
    LaunchedEffect(popupOpen) { if (popupOpen) altPeek = false }
    // The window's live modifiers end the peek even when a popup took the Alt key up.
    val altShown = { altPeekShown(altPeek, windowInfo.keyboardModifiers.isAltPressed, panelEditing) }
    if (translation != null) {
        LaunchedEffect(translation) {
            translation.enabled.collect {
                if (!it) {
                    peekUrl = null
                    altPeek = false
                    moveCompare(null)
                }
            }
        }
        LaunchedEffect(translation, chapterPageUrls, currentPage) {
            translation.onPageVisible(chapterPageUrls, currentPage)
        }
        bubbleSheet?.let { BubbleSheet(translation, it, onDismiss = { bubbleSheet = null }) }
        val setupNeed by translation.needsSetup.collectAsStateWithLifecycle()
        setupNeed?.let { need ->
            TranslateSetupSheet(
                translation = translation,
                need = need,
                onOpenTranslationSettings = {
                    translation.dismissSetup()
                    navActions.translationSettings()
                },
                onOpenTranslationModels = {
                    translation.dismissSetup()
                    navActions.translationModels()
                },
                onAddReader = {
                    translation.dismissSetup()
                    navActions.navigateTo(MangaPageTranslationRoute)
                },
            )
        }
    }
    val translationHost = remember(translation, zoomState) {
        translation?.let {
            PageTranslationHost(
                translation = it,
                zoomed = { zoomState.scale != 1f },
                onBubbleTap = { url, index -> bubbleSheet = BubbleRef(url, index) },
                selected = { bubbleSheet },
                original = { url -> url == peekUrl || altShown() },
                peeking = { url -> url == peekUrl || altShown() },
                compare = { compareAt },
                onCompare = { moveCompare(it) },
                hovered = { hoveredBubble },
                // Desktop only: Android with a mouse or S-Pen gets no hover rings.
                onBubbleHover = if (platformActions.translateInToolbar) { ref -> hoveredBubble = ref } else null,
            )
        }
    }

    val readerFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // The focus target may not be attached during the navigation transition, so retry for a few frames
        repeat(READER_FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (readerFocus.requestFocus()) return@LaunchedEffect
        }
    }

    fun stepPage(forward: Boolean) {
        scope.launch {
            when (readerType) {
                ReaderType.List -> {
                    val first = listState.firstVisibleItemIndex
                    val target = when {
                        forward -> first + 1
                        listState.firstVisibleItemScrollOffset > 0 -> first
                        else -> first - 1
                    }
                    listState.animateScrollToItem(target.coerceIn(0, (viewModel.pageItems.size - 1).coerceAtLeast(0)))
                }

                ReaderType.Pager, ReaderType.FlipPager ->
                    pagerState.animateScrollToPage(pagerState.currentPage + if (forward) 1 else -1)

                ReaderType.CurlPager -> when {
                    forward && curlState.current < pagesInCurrentChapter - 1 -> curlState.next()
                    !forward && curlState.current > 0 -> curlState.prev()
                }
            }
        }
    }

    fun onReaderKey(action: ReaderKeyAction): Boolean {
        // The page editor or a page menu has the keyboard
        if (pageMenu != null || viewModel.pageEdit != null) return false
        when (action) {
            ReaderKeyAction.NextPage -> stepPage(forward = true)
            ReaderKeyAction.PreviousPage -> stepPage(forward = false)
            ReaderKeyAction.ScreenDown, ReaderKeyAction.ScreenUp -> {
                val down = action == ReaderKeyAction.ScreenDown
                if (readerType == ReaderType.List) {
                    val distance = listState.layoutInfo.viewportSize.height * SCREEN_SCROLL_FRACTION
                    scope.launch { listState.animateScrollBy(if (down) distance else -distance) }
                } else {
                    stepPage(forward = down)
                }
            }

            ReaderKeyAction.FirstPage -> jumpToPage(0)
            ReaderKeyAction.LastPage -> jumpToPage(pagesInCurrentChapter - 1)
            ReaderKeyAction.NextChapter -> if (viewModel.currentChapter > 0 && viewModel.chapterCount > 1) {
                viewModel.loadNextChapter { onChapterChange(it, isNext = true) }
            }

            ReaderKeyAction.PreviousChapter -> if (viewModel.currentChapter < viewModel.chapterCount - 1 && viewModel.chapterCount > 1) {
                viewModel.loadPreviousChapter { onChapterChange(it, isNext = false) }
            }

            ReaderKeyAction.ChapterList -> scope.launch { drawerState.open() }
            ReaderKeyAction.PageGrid -> showBottomSheet = true
            ReaderKeyAction.Bookmark -> if (!viewModel.currentChapterIsDownloaded) viewModel.toggleBookmark(!isBookmarked)
            ReaderKeyAction.SwitchMode -> readerType = readerType.nextReaderType()
            ReaderKeyAction.ToggleBars -> viewModel.showInfo = !viewModel.showInfo
            ReaderKeyAction.Fullscreen -> platformActions.toggleFullscreen?.invoke() ?: return false
            ReaderKeyAction.Settings -> settingsPopup = true
            ReaderKeyAction.ShortcutsList -> {
                // The shortcuts dialog takes the keys, so Alt up may never reach the reader.
                altPeek = false
                platformActions.openShortcuts?.invoke() ?: return false
            }
            ReaderKeyAction.EditPage -> editCurrentPage()
            ReaderKeyAction.Translate -> if (translateOn != null) translation?.toggle() else return false
            // No 文A or ⋯ to anchor on: leave everything as it is.
            ReaderKeyAction.TranslateOptions -> if (translateOn != null && optionsAnchor != TranslateOptionsAnchor.None) {
                // The popover anchors to 文A (or ⋯), which is only there while the bars are.
                if (!translateOptionsOpen) barsBeforeOptions = viewModel.showInfo
                viewModel.showInfo = true
                translateOptionsOpen = true
            } else {
                return false
            }
            ReaderKeyAction.Escape -> when {
                drawerState.isOpen -> scope.launch { drawerState.close() }
                platformActions.exitFullscreen() -> Unit
                else -> navActions.popBackStack()
            }
        }
        return true
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
            ) {
                DrawerView(
                    readVm = viewModel,
                    showToast = { onChapterChange(it, isNext = null) }
                )
            }
        },
        gesturesEnabled = (viewModel.chapterCount > 1 && userGestureAllowed) || drawerState.isOpen
    ) {
        //TODO: Maybe make this an option?
        val scrollAlpha by remember {
            derivedStateOf {
                when (readerType) {
                    ReaderType.List -> {
                        if (listState.firstVisibleItemIndex == 0) {
                            listState.layoutInfo.visibleItemsInfo.firstOrNull()?.let {
                                (it.offset / it.size.toFloat()).absoluteValue
                            } ?: 1f
                        } else {
                            1f
                        }
                    }

                    ReaderType.Pager -> 1f
                    ReaderType.FlipPager -> 1f
                    ReaderType.CurlPager -> 1f
                }
            }
        }

        Scaffold(
            modifier = Modifier
                .onGloballyPositioned { scaffoldCoords[0] = it }
                // Any press puts the keyboard back on the reader, e.g. after a bar button took focus.
                // Not a press in the bubble panel while its field is open: the panel handles those.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type != PointerEventType.Press) continue
                            val panel = panelCoords[0]
                            val scaffold = scaffoldCoords[0]
                            val inPanel = panelEditing && panel != null && scaffold != null && panel.isAttached &&
                                    scaffold.localBoundingBoxOf(panel).contains(event.changes.first().position)
                            if (!inPanel) readerFocus.requestFocus()
                        }
                    }
                }
                .onPreviewKeyEvent { event ->
                    // Alt passes through. Its key up always ends the peek, whatever else is on.
                    event.altPeek()?.let { down ->
                        // Not while a panel field is open: macOS Option types accents there.
                        altPeek = down && !panelEditing && platformActions.translateInToolbar && translation?.enabled?.value == true
                    }
                    false
                }
                .readerKeys({ !panelEditing }) { event ->
                    event.type == KeyEventType.KeyDown &&
                            event.readerKeyAction(readerType)?.let(::onReaderKey) == true
                }
                .focusRequester(readerFocus)
                .focusable()
                .testTag(ProfileTags.Reader),
            topBar = {
                ReaderTopBarSlot(layout = barLayout, showItems = showItems) { hidden ->
                    ReaderTopBar(
                        currentChapter = viewModel
                            .currentChapterModel
                            ?.name
                            ?: remember(viewModel.currentChapter) { viewModel.chapterName(viewModel.currentChapter) }
                            ?: "Ch ${viewModel.chapterCount - viewModel.currentChapter}",
                        onSettingsClick = { settingsPopup = true },
                        onRefreshClick = viewModel::refresh,
                        onAddToDictionaryClick = { navActions.dictionaryForm(null) },
                        showBlur = blurKind.showBlur,
                        isBookmarked = isBookmarked,
                        onBookmarkClick = viewModel::toggleBookmark,
                        allowBookmark = !viewModel.currentChapterIsDownloaded,
                        windowInsets = if (includeInsets) TopAppBarDefaults.windowInsets else WindowInsets(0.dp),
                        onEditPageClick = if (platformActions.showEditPageButton) ::editCurrentPage else null,
                        translateOn = translateOn.takeIf { platformActions.translateInToolbar },
                        onTranslateClick = { translation?.toggle() },
                        translateLabel = translateLabel,
                        onTranslateOptions = { translateOptionsOpen = true },
                        translateOptions = translateOptions,
                        compareOn = barCompareOn,
                        onCompareClick = ::toggleCompare,
                        bubblePanelOpen = barBubblePanelOpen,
                        onBubblePanelClick = { bubblePanelOpen = !bubblePanelOpen },
                        hidden = hidden,
                        modifier = Modifier.setBlurKind(
                            blurKindState = blurKind,
                            hazeScope = {
                                progressive(blurKind.hazeState.progressive(strongAtTop = true))
                                alpha(scrollAlpha * blurKind.hazeState.options.opacity)
                            }
                        )
                    )
                }
            },
            bottomBar = {
                val barShape = (barLayout?.shape ?: ReaderBarShape.PillShape).toShape()
                ReaderFloatingBarSlot(
                    layout = barLayout,
                    state = ReaderBarState(
                        chapterNumber = (viewModel.chapterCount - viewModel.currentChapter).toString(),
                        chapterCount = viewModel.chapterCount.toString(),
                        currentPage = currentPage,
                        pages = animateIntAsState(pagesInCurrentChapter).value,
                        previousEnabled = viewModel.currentChapter < viewModel.chapterCount - 1 && viewModel.chapterCount > 1,
                        nextEnabled = viewModel.currentChapter > 0 && viewModel.chapterCount > 1,
                        translateOn = translateOn,
                        translateLabel = translateLabel,
                        compareOn = barCompareOn,
                        bubblePanelOpen = barBubblePanelOpen,
                        isBookmarked = isBookmarked,
                        allowBookmark = !viewModel.currentChapterIsDownloaded,
                        editPageSupported = platformActions.showEditPageButton,
                    ),
                    actions = ReaderBarActions(
                        onPrevious = { viewModel.loadPreviousChapter { onChapterChange(it, isNext = false) } },
                        onNext = { viewModel.loadNextChapter { onChapterChange(it, isNext = true) } },
                        onChapters = { scope.launch { drawerState.open() } },
                        onPages = { showBottomSheet = true },
                        onTranslate = { translation?.toggle() },
                        onTranslateOptions = { translateOptionsOpen = true },
                        translateOptions = translateOptions,
                        onBookmark = viewModel::toggleBookmark,
                        onSettings = { settingsPopup = true },
                        onEditPage = ::editCurrentPage,
                        onCompare = ::toggleCompare,
                        onBubbles = { bubblePanelOpen = !bubblePanelOpen },
                        onReload = viewModel::refresh,
                        onDictionary = { navActions.dictionaryForm(null) },
                        onExit = { navActions.popBackStack() },
                    ),
                    showItems = showItems,
                    showBlur = blurKind.showBlur,
                    isAmoledMode = isAmoledMode,
                    modifier = Modifier
                        .windowInsetsPadding(if (includeInsets) NavigationBarDefaults.windowInsets else WindowInsets(0.dp))
                        .padding(16.dp),
                    surfaceModifier = Modifier
                        .clip(barShape)
                        .setBlurKind(blurKindState = blurKind),
                )
            },
        ) { p ->
            val density = LocalDensity.current
            var readerContainerWidth by remember { mutableStateOf(0.dp) }
            Row(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .setBlurKindSource(blurKind)
                    .onSizeChanged {
                        readerContainerWidth = with(density) { it.width.toDp() }
                        readerContainerSize = it
                    },
            ) {
                OtakuPullToRefreshBox(
                    isRefreshing = viewModel.isLoadingPages,
                    onRefresh = {}/*viewModel::refresh*/,
                    paddingValues = p
                ) {
                    val spacing = dpToPx(paddingPage).dp
                    val pages by remember {
                        derivedStateOf {
                            viewModel.pageItems
                                .filterIsInstance<PageItem.Page>()
                                .filter { it.chapterListIndex == viewModel.currentChapter }
                                .map { it.url }
                        }
                    }
                    val prefetchUrls by remember {
                        derivedStateOf {
                            when (readerType) {
                                ReaderType.List, ReaderType.Pager -> {
                                    val current = if (readerType == ReaderType.List) listState.firstVisibleItemIndex else pagerState.currentPage
                                    viewModel.pageItems
                                        .asSequence()
                                        .drop(current + 1)
                                        .filterIsInstance<PageItem.Page>()
                                        .take(PREFETCH_AHEAD)
                                        .map { it.url }
                                        .toList()
                                }

                                ReaderType.FlipPager -> pages.drop(pagerState.currentPage + 1).take(PREFETCH_AHEAD)
                                ReaderType.CurlPager -> pages.drop(curlState.current + 1).take(PREFETCH_AHEAD)
                            }
                        }
                    }
                    if (imageLoaderType == ImageLoaderType.Kamel) {
                        PrefetchPages(
                            urls = prefetchUrls,
                            headers = viewModel.headers,
                            onAspectRatio = viewModel::recordAspectRatio
                        )
                    }
                    val readerTypeTransition = updateTransition(readerType, label = "readerType")
                    val modeFadeIn = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                    val modeFadeOut = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                    val boundsSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Rect>()
                    CompositionLocalProvider(LocalPageTranslation provides translationHost) {
                    SharedTransitionLayout {
                    readerTypeTransition.AnimatedContent(
                        transitionSpec = { fadeIn(modeFadeIn) togetherWith fadeOut(modeFadeOut) },
                        modifier = Modifier.graphicsLayer {
                            translationX = chapterSlide.value * size.width
                        } then if (imageLoaderType == ImageLoaderType.Panpf) {
                            Modifier
                        } else {
                            Modifier
                                .trackpadZoom(zoomState)
                                .onSecondaryPress { pos ->
                                    readerPageAt(pos.y)?.let { pageMenu = PageMenuRequest(it, pos, PageMenuStyle.Menu) }
                                }
                                .twoFingerPeek(
                                    enabled = { translation?.enabled?.value == true },
                                    onPeek = { pos -> peekUrl = translation?.peekable(readerPageAt(pos.y)?.url) },
                                    onEnd = { peekUrl = null },
                                )
                                .zoomableWithScroll(
                                    zoomState = zoomState,
                                    enableOneFingerZoom = false,
                                    onTap = { viewModel.showInfo = !viewModel.showInfo },
                                    onLongPress = { pos ->
                                        readerPageAt(pos.y)?.let { pageMenu = PageMenuRequest(it, pos, PageMenuStyle.Sheet) }
                                    },
                                )
                        }
                    ) { type ->
                        // List <-> Pager keeps the page you're on in place; other switches just fade
                        val morph = morphsPages(readerTypeTransition.currentState, readerTypeTransition.targetState)
                        val pageModifier: @Composable (String) -> Modifier = { key ->
                            if (morph) {
                                Modifier.sharedElement(
                                    sharedContentState = rememberSharedContentState(key),
                                    animatedVisibilityScope = this@AnimatedContent,
                                    boundsTransform = BoundsTransform { _, _ -> boundsSpec },
                                )
                            } else {
                                Modifier
                            }
                        }
                        when (type) {
                            ReaderType.List -> {
                                val sidePadding = if (isWidthAdjustable) {
                                    readerSidePadding(readerContainerWidth, readerWidthFraction)
                                } else {
                                    0.dp
                                }
                                val verticalPadding = PaddingValues(
                                    top = if (viewModel.pageItems.isNotEmpty()) 0.dp else p.calculateTopPadding(),
                                    bottom = p.calculateBottomPadding()
                                ).animate()
                                ListView(
                                    listState = listState,
                                    pageItems = viewModel.pageItems,
                                    readVm = viewModel,
                                    itemSpacing = spacing,
                                    paddingValues = PaddingValues(
                                        start = sidePadding,
                                        end = sidePadding,
                                        top = verticalPadding.calculateTopPadding(),
                                        bottom = verticalPadding.calculateBottomPadding()
                                    ),
                                    imageLoaderType = imageLoaderType,
                                    pageModifier = pageModifier,
                                )
                            }

                            ReaderType.Pager -> {
                                PagerView(
                                    pagerState = pagerState,
                                    pageItems = viewModel.pageItems,
                                    vm = viewModel,
                                    itemSpacing = spacing,
                                    imageLoaderType = imageLoaderType,
                                    pageModifier = pageModifier,
                                )
                            }

                            ReaderType.FlipPager -> {
                                FlipPagerView(
                                    pagerState = pagerState,
                                    pages = pages,
                                    vm = viewModel,
                                    imageLoaderType = imageLoaderType,
                                )
                            }

                            ReaderType.CurlPager -> {
                                CurlPagerView(
                                    pagerState = curlState,
                                    pages = pages,
                                    vm = viewModel,
                                    imageLoaderType = imageLoaderType,
                                )
                            }
                        }
                    }
                    }
                    }

                    pageMenu?.let { menu ->
                        when (menu.style) {
                            PageMenuStyle.Sheet -> PageActionsSheet(
                                page = menu.page,
                                pageCount = remember(menu) {
                                    viewModel.pageItems.count { it is PageItem.Page && it.chapterListIndex == menu.page.chapterListIndex }
                                },
                                title = viewModel.title,
                                chapterName = remember(menu) { viewModel.chapterName(menu.page.chapterListIndex) },
                                headers = viewModel.headers,
                                onAction = { onPageMenuAction(menu, it) },
                                onDismiss = { pageMenu = null },
                            )

                            PageMenuStyle.Menu -> PageContextMenu(
                                anchor = menu.anchor,
                                desktop = platformActions.showEditPageButton,
                                onAction = { onPageMenuAction(menu, it) },
                                onDismiss = { pageMenu = null },
                            )
                        }
                    }

                    if (isWidthAdjustable && readerType.supportsWidthAdjust) {
                        ReaderWidthDividers(
                            visible = showItems,
                            widthFraction = { readerWidthFraction },
                            onWidthFractionChange = { readerWidthFraction = it },
                            onDragStopped = { scope.launch { mangaSettingsHandling.readerWidthFraction.updateSetting(it) } },
                        )
                    }
                }

                if (isWidthAdjustable) {
                    ReaderRail(
                        readerType = readerType,
                        viewModel = viewModel,
                        listState = listState,
                        pagerState = pagerState,
                        curlState = curlState,
                        pagesInCurrentChapter = pagesInCurrentChapter,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(
                                top = p.calculateTopPadding() + 8.dp,
                                bottom = p.calculateBottomPadding() + 8.dp,
                            )
                    )
                }

                // Updates when the chapter or its pages reload; read only while the scrubber bubble shows
                val thumbnailUrls by remember {
                    derivedStateOf {
                        viewModel.pageItems
                            .filterIsInstance<PageItem.Page>()
                            .filter { it.chapterListIndex == viewModel.currentChapter }
                            .map { it.url }
                    }
                }
                PageIndicatorOverlay(
                    style = pageIndicatorStyle,
                    currentPage = currentPage,
                    pages = pagesInCurrentChapter,
                    showItems = showItems,
                    scrolling = listState.isScrollInProgress || pagerState.isScrollInProgress,
                    topPadding = (if (showItems) p.calculateTopPadding() else 0.dp).animate().value,
                    bottomPadding = p.calculateBottomPadding().animate().value,
                    onOpenPages = { showBottomSheet = true },
                    onJumpToPage = ::jumpToPage,
                    pageThumbnail = { i ->
                        val url = thumbnailUrls.getOrNull(i)
                        if (url != null) {
                            KamelImage(
                                resource = {
                                    asyncPainterResource(url) {
                                        requestBuilder { viewModel.headers.forEach { (k, v) -> header(k, v) } }
                                    }
                                },
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    },
                )

                // Stacked so the translate chip never covers the chapter banner. Hidden ones take no space.
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = p.calculateTopPadding() + 8.dp)
                ) {
                    ChapterBanner(
                        state = chapterBanner,
                        pageCount = loadedPagesInCurrentChapter.takeUnless { viewModel.isLoadingPages },
                    )

                    if (translation != null) {
                        TranslateStatusChip(
                            translation = translation,
                            pages = chapterPageUrls,
                            currentPage = currentPage,
                            onAddReader = { navActions.navigateTo(MangaPageTranslationRoute) },
                        )
                    }
                }
            }
            // Desktop: the visible page's bubbles, at the end of the reader.
            AnimatedVisibility(
                visible = translation != null && platformActions.translateInToolbar && translateOn == true && bubblePanelOpen,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                if (translation != null) {
                    val panelPadding = p.animate()
                    BubblePanel(
                        translation = translation,
                        url = chapterPageUrls.getOrNull(currentPage),
                        hovered = hoveredBubble,
                        onHover = { hoveredBubble = it },
                        onAddReader = { navActions.navigateTo(MangaPageTranslationRoute) },
                        onEditingChange = { editing ->
                            // Closing the field gives the keys back to the reader.
                            if (panelEditing && !editing) readerFocus.requestFocus()
                            panelEditing = editing
                        },
                        modifier = Modifier
                            .width(320.dp)
                            .fillMaxHeight()
                            .padding(top = panelPadding.calculateTopPadding(), bottom = panelPadding.calculateBottomPadding())
                            // After the padding: a press on the top bar over the panel is outside it, so it ends the edit.
                            .onGloballyPositioned { panelCoords[0] = it },
                    )
                }
            }
            }
        }

        viewModel.pageEdit?.let { request ->
            PageEditorHost(
                request = request,
                title = viewModel.title,
                chapterName = remember(request) { viewModel.chapterName(request.page.chapterListIndex) },
                headers = viewModel.headers,
                copyToClipboard = platformActions.showEditPageButton,
                editorState = viewModel.pageEditorState,
                onEditorStateCreated = { viewModel.pageEditorState = it },
                onDone = {
                    viewModel.closePageEdit()
                    readerFocus.requestFocus()
                },
            )
        }
    }
}

@Composable
fun ListView(
    listState: LazyListState,
    pageItems: List<PageItem>,
    readVm: ReadViewModel,
    itemSpacing: Dp,
    paddingValues: PaddingValues,
    imageLoaderType: ImageLoaderType,
    modifier: Modifier = Modifier,
    pageModifier: @Composable (key: String) -> Modifier = { Modifier },
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(itemSpacing),
        contentPadding = paddingValues,
    ) { reader(pageItems, readVm, imageLoaderType, pageModifier) }
}

@Composable
fun PagerView(
    pagerState: PagerState,
    pageItems: List<PageItem>,
    vm: ReadViewModel,
    itemSpacing: Dp,
    imageLoaderType: ImageLoaderType,
    modifier: Modifier = Modifier,
    pageModifier: @Composable (key: String) -> Modifier = { Modifier },
) {
    val keys by remember(pageItems) { derivedStateOf { pageItems.lazyKeys() } }
    VerticalPager(
        state = pagerState,
        modifier = modifier.fillMaxSize(),
        pageSpacing = itemSpacing,
        beyondViewportPageCount = 1,
        key = { keys.getOrNull(it) ?: it }
    ) { page ->
        when (val item = pageItems.getOrNull(page)) {
            is PageItem.Page -> Box(pageModifier(keys.getOrNull(page) ?: page.toString())) {
                ChapterPage(
                    chapterLink = { item.url },
                    isDownloaded = item.isDownloaded,
                    headers = vm.headers,
                    contentScale = ContentScale.Fit,
                    imageLoaderType = imageLoaderType,
                )
            }

            is PageItem.ChapterTransition -> Box(modifier = Modifier.fillMaxSize()) {
                ChapterTransitionItem(
                    fromChapterName = vm.chapterName(item.fromChapterListIndex),
                    toChapterName = vm.chapterName(item.toChapterListIndex),
                    toChapterListIndex = item.toChapterListIndex,
                    chapterCount = vm.chapterCount,
                    visible = pagerState.settledPage == page,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            null -> Box(modifier = Modifier.fillMaxSize())
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FlipPagerView(
    pagerState: PagerState,
    pages: List<String>,
    vm: ReadViewModel,
    imageLoaderType: ImageLoaderType,
    modifier: Modifier = Modifier,
) {
    FlipPager(
        state = pagerState,
        orientation = FlipPagerOrientation.Vertical,
        key = { it },
        modifier = modifier.fillMaxSize(),
    ) { page ->
        pages.getOrNull(page)?.let {
            ChapterPage(
                chapterLink = { it },
                isDownloaded = vm.currentChapterIsDownloaded,
                headers = vm.headers,
                contentScale = ContentScale.Fit,
                imageLoaderType = imageLoaderType
            )
        } ?: Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (vm.isLoadingPages) {
                CircularWavyProgressIndicator()
            } else {
                Text(
                    "End of chapter",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@OptIn(ExperimentalPageCurlApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CurlPagerView(
    pagerState: PageCurlState,
    pages: List<String>,
    vm: ReadViewModel,
    imageLoaderType: ImageLoaderType,
    modifier: Modifier = Modifier,
) {
    //TODO: Make go reverse
    PageCurl(
        state = pagerState,
        key = { it },
        count = pages.size.coerceAtLeast(2),
        config = rememberPageCurlConfig(
            dragForwardEnabled = true,
            dragBackwardEnabled = true,
            tapForwardEnabled = false,
            tapBackwardEnabled = false,
            backPageColor = MaterialTheme.colorScheme.surface,
            onCustomTap = { _, _ -> true }
        ),
        modifier = modifier.fillMaxSize(),
    ) { page ->
        pages.getOrNull(page)?.let {
            ChapterPage(
                chapterLink = { it },
                isDownloaded = vm.currentChapterIsDownloaded,
                headers = vm.headers,
                contentScale = ContentScale.Fit,
                imageLoaderType = imageLoaderType
            )
        } ?: Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (vm.isLoadingPages) {
                CircularWavyProgressIndicator()
            } else {
                Text(
                    "End of chapter",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

private fun LazyListScope.reader(
    pageItems: List<PageItem>,
    vm: ReadViewModel,
    imageLoaderType: ImageLoaderType,
    pageModifier: @Composable (key: String) -> Modifier = { Modifier },
) {
    val keys = pageItems.lazyKeys()
    pageItems.forEachIndexed { index, item ->
        when (item) {
            is PageItem.Page -> item(
                key = keys[index],
                contentType = "page"
            ) {
                Box(pageModifier(keys[index])) {
                    ChapterPage(
                        chapterLink = { item.url },
                        isDownloaded = item.isDownloaded,
                        headers = vm.headers,
                        contentScale = ContentScale.FillWidth,
                        imageLoaderType = imageLoaderType,
                        aspectRatio = vm.aspectRatioFor(item.url),
                        onAspectRatio = { vm.recordAspectRatio(item.url, it) }
                    )
                }
            }

            is PageItem.ChapterTransition -> item(
                key = keys[index],
                contentType = "transition"
            ) {
                // Prefetched items are composed but not placed, so placement means it's on screen
                var placed by remember { mutableStateOf(false) }
                ChapterTransitionItem(
                    fromChapterName = vm.chapterName(item.fromChapterListIndex),
                    toChapterName = vm.chapterName(item.toChapterListIndex),
                    toChapterListIndex = item.toChapterListIndex,
                    chapterCount = vm.chapterCount,
                    visible = placed,
                    modifier = Modifier.onPlaced { placed = true },
                )
            }
        }
    }
}

private const val PREFETCH_AHEAD = 3
private const val READER_FOCUS_ATTEMPTS = 5

/** Compare turning on: the divider slides in from the right edge to here. */
private const val COMPARE_START = 0.5f
private const val COMPARE_SLIDE_MILLIS = 300

/** PgDn/PgUp scroll this share of the screen, leaving a little overlap to keep your place. */
private const val SCREEN_SCROLL_FRACTION = 0.85f

/**
 * Lazy keys that survive items being trimmed from the front of [pageItems] (unlike list indices),
 * so visible pages keep their state and scroll anchor. Repeats get a suffix to stay unique.
 */
internal fun List<PageItem>.lazyKeys(): List<String> {
    val seen = HashMap<String, Int>()
    return map { item ->
        val base = when (item) {
            is PageItem.Page -> "page_${item.chapterListIndex}_${item.pageIndex}"
            is PageItem.ChapterTransition -> "transition_${item.fromChapterListIndex}_${item.toChapterListIndex}"
        }
        val count = seen[base] ?: 0
        seen[base] = count + 1
        if (count == 0) base else "${base}_$count"
    }
}

/**
 * The reader's top bar, sliding in from the top. [content] gets `hidden`, the actions [layout] puts
 * on the floating bar or in its More menu (`ReaderBarEditor.hiddenFromTopBar`), for the top bar to skip.
 * Nothing draws while [layout] is null (still loading), so the bar never flashes the default's items.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderTopBarSlot(
    layout: ReaderBarLayout?,
    showItems: Boolean,
    content: @Composable (hidden: Set<ReaderBarItem>) -> Unit,
) {
    if (layout == null) return
    AnimatedVisibility(
        visible = showItems,
        enter = slideInVertically { -it } + fadeIn(
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
        ),
        exit = slideOutVertically { -it } + fadeOut(
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
        )
    ) {
        content(ReaderBarEditor.hiddenFromTopBar(layout))
    }
}

/** The user's floating bar, sliding in from the bottom; nothing while [layout] is still loading (null). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderFloatingBarSlot(
    layout: ReaderBarLayout?,
    state: ReaderBarState,
    actions: ReaderBarActions,
    showItems: Boolean,
    showBlur: Boolean,
    isAmoledMode: Boolean,
    modifier: Modifier = Modifier,
    surfaceModifier: Modifier = Modifier,
) {
    if (layout == null) return
    AnimatedVisibility(
        visible = showItems,
        enter = slideInVertically { it } + fadeIn(
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
        ),
        exit = slideOutVertically { it } + fadeOut(
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
        )
    ) {
        ReaderBar(
            layout = layout,
            state = state,
            actions = actions,
            showBlur = showBlur,
            isAmoledMode = isAmoledMode,
            modifier = modifier,
            surfaceModifier = surfaceModifier,
        )
    }
}

@Composable
expect fun insetsController(defaultValue: Boolean): MutableState<Boolean>
