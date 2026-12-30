package com.programmersbox.novel.shared.reader

import androidx.compose.ui.platform.testTag
import com.programmersbox.kmpuiviews.presentation.ProfileTags
import com.programmersbox.kmpuiviews.theme.SeedColorTheme
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.rememberModalBottomSheetState
import com.programmersbox.kmpuiviews.presentation.components.settings.SwitchSetting
import otakuworld.kmpuiviews.generated.resources.ai_chapter_recap
import otakuworld.kmpuiviews.generated.resources.reader_settings
import otakuworld.kmpuiviews.generated.resources.ai_chapter_recap_summary
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.datastore.asState
import com.programmersbox.novel.shared.novelTextSize
import com.programmersbox.novel.shared.reader.html.BLOCK_STEP
import com.programmersbox.novel.shared.reader.html.ChapterBlocks
import com.programmersbox.novel.shared.reader.html.chapterTap
import com.programmersbox.kmpuiviews.presentation.components.OtakuPullToRefreshBox
import com.programmersbox.kmpuiviews.presentation.components.blurkind.rememberBlurKindState
import com.programmersbox.kmpuiviews.presentation.components.blurkind.setBlurKind
import com.programmersbox.kmpuiviews.presentation.components.blurkind.setBlurKindSource
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.utils.RecordTimeSpentDoing
import com.programmersbox.sharedcomponents.components.HideNavBarWhileOnScreen
import dev.chrisbanes.haze.HazeProgressive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import androidx.compose.foundation.focusable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.novel.shared.reader.translate.HeldParagraph
import com.programmersbox.novel.shared.reader.translate.HeldParagraphSaver
import com.programmersbox.novel.shared.reader.translate.HeldParagraphSheet
import com.programmersbox.novel.shared.reader.translate.TranslateToggle
import com.programmersbox.novel.shared.reader.translate.onChipAction
import com.programmersbox.novel.shared.reader.translate.NovelSetupSheet
import com.programmersbox.novel.shared.reader.translate.NovelTranslateBarItem
import com.programmersbox.novel.shared.reader.translate.NovelTranslateChip
import com.programmersbox.novel.shared.reader.translate.NovelTranslateOptionsPopup
import com.programmersbox.novel.shared.reader.translate.novelChip
import com.programmersbox.novel.shared.reader.translate.novelTranslateKeys
import com.programmersbox.novel.shared.reader.translate.ABOVE_BLOCKS
import com.programmersbox.novel.shared.reader.translate.ScrollAnchor
import com.programmersbox.novel.shared.reader.translate.anchoredItem
import com.programmersbox.novel.shared.reader.translate.anchoredScroll
import com.programmersbox.novel.shared.reader.translate.anchoredText
import com.programmersbox.novel.shared.reader.html.ChapterBlock
import com.programmersbox.novel.shared.novelShowOf
import com.programmersbox.novel.shared.novelTranslationShow
import com.programmersbox.novel.shared.translate.NovelShow
import androidx.compose.runtime.SideEffect
import com.programmersbox.novel.shared.translate.NovelTextDestination
import com.programmersbox.novel.shared.translate.NovelTranslation
import kotlinx.coroutines.flow.flowOf
import org.koin.compose.getKoin
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.banner_marked_read
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@ExperimentalMaterial3Api
@ExperimentalComposeUiApi
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun NovelReadView(
    viewModel: ReadViewModel = koinViewModel(),
) {
    SeedColorTheme(viewModel.seedColor) {
        NovelReadViewContent(viewModel)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@ExperimentalMaterial3Api
@ExperimentalComposeUiApi
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
private fun NovelReadViewContent(
    viewModel: ReadViewModel,
) {
    HideNavBarWhileOnScreen()
    RecordTimeSpentDoing()

    val blurKindState = rememberBlurKindState()

    var insetsController by insetsController(true)


    val scope = rememberCoroutineScope()

    val settings = LocalSettingsHandling.current

    val bodyTextSize by novelTextSize.asState()
    val translationShow by novelTranslationShow.asState()
    val showBlur by settings.rememberShowBlur()
    val isAmoledMode by settings.rememberIsAmoledMode()

    val notifier = koinInject<InAppNotifier>()
    val markedReadTitle = stringResource(Res.string.banner_marked_read)

    fun showToast(chapterName: String) {
        notifier.info(
            title = markedReadTitle,
            subtitle = chapterName,
            key = "reader-chapter",
            durationMillis = 2_000,
        )
    }

    val showItems by remember { derivedStateOf { viewModel.showInfo } }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var showBottomSheet by remember { mutableStateOf(false) }

    var showFloatBar by remember { mutableStateOf(false) }

    var showReaderSettings by remember { mutableStateOf(false) }
    val recapAvailable by viewModel.recaps.available.collectAsState()
    val recapEnabled by viewModel.recapEnabled.collectAsState()

    if (showReaderSettings) {
        ModalBottomSheet(
            onDismissRequest = { showReaderSettings = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Text(
                stringResource(Res.string.reader_settings),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (recapAvailable) {
                SwitchSetting(
                    value = recapEnabled ?: true,
                    settingTitle = { Text(stringResource(Res.string.ai_chapter_recap)) },
                    summaryValue = { Text(stringResource(Res.string.ai_chapter_recap_summary)) },
                    updateValue = viewModel::setRecapEnabled,
                )
            }
        }
    }

    // Null when this build can't translate: then there is no 文A, chip, sheet or shortcut
    val translation = viewModel.translation
    var translateOptionsOpen by remember { mutableStateOf(false) }
    // The options grow from 文A, which is only there while the bars are
    val openTranslateOptions = {
        viewModel.showInfo = true
        translateOptionsOpen = true
    }
    val translateOn = translation?.enabled?.collectAsState()?.value == true
    val toggleTranslation = remember(translation) { translation?.let(::TranslateToggle) }
    val translatedTitle = translation?.chapterTitle?.collectAsState()?.value
    val translateKeys = if (translation != null) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            // The focus target may not be attached during the navigation transition, so retry for a few frames
            repeat(30) {
                withFrameNanos {}
                if (focus.requestFocus()) return@LaunchedEffect
            }
        }
        Modifier
            // Any press puts the keyboard back on the reader, e.g. after a bar button took focus
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) focus.requestFocus()
                    }
                }
            }
            .novelTranslateKeys(onToggle = { toggleTranslation?.invoke() }, onOptions = openTranslateOptions)
            .focusRequester(focus)
            .focusable()
    } else {
        Modifier
    }

    val page = rememberReaderPage(viewModel)
    val barSpace = rememberSaveable(saver = BarSpace.Saver) { BarSpace() }
    val windowSize = LocalWindowInfo.current.containerSize
    var viewportHeight by remember { mutableIntStateOf(0) }

    LaunchedEffect(showItems) {
        insetsController = showItems
        if (showItems) {
            delay(250)
            showFloatBar = true
        } else {
            showFloatBar = false
            translateOptionsOpen = false
        }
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

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
            ) {
                DrawerView(
                    readVm = viewModel,
                    showToast = ::showToast
                )
            }
        },
        gesturesEnabled = (viewModel.list.size > 1) || drawerState.isOpen
    ) {
        Scaffold(
            modifier = translateKeys.testTag(ProfileTags.Reader),
            topBar = {
                AnimatedVisibility(
                    visible = showItems,
                    enter = slideInVertically { -it } + fadeIn(
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
                    ),
                    exit = slideOutVertically { -it } + fadeOut(
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
                    )
                ) {
                    ReaderTopBar(
                        currentChapter = translatedTitle
                            ?: viewModel.currentChapterModel?.name
                            ?: "Ch ${viewModel.list.size - viewModel.currentChapter}",
                        // The sheet only holds the recap toggle, so with no engine there is nothing to open
                        onSettingsClick = { showReaderSettings = true }.takeIf { recapAvailable },
                        showBlur = showBlur,
                        windowInsets = TopAppBarDefaults.windowInsets,
                        modifier = Modifier.setBlurKind(
                            blurKindState = blurKindState,
                        ) {
                            progressive(blurKindState.hazeState.progressive(strongAtTop = true))
                            alpha(blurKindState.hazeState.options.opacity)
                        }
                    )
                }
            },
            bottomBar = {
                AnimatedVisibility(
                    visible = showItems,
                    enter = slideInVertically { it } + fadeIn(
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
                    ),
                    exit = slideOutVertically { it } + fadeOut(
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
                    )
                ) {
                    //TODO: Can't really use key since it doesn't give the button animation
                    //key(scrollAlpha) {
                    FloatingBottomBar(
                        onPageSelectClick = { showBottomSheet = true },
                        onNextChapter = { viewModel.addChapterToWatched(--viewModel.currentChapter, ::showToast) },
                        onPreviousChapter = { viewModel.addChapterToWatched(++viewModel.currentChapter, ::showToast) },
                        onChapterShow = { scope.launch { drawerState.open() } },
                        showBlur = showBlur,
                        isAmoledMode = isAmoledMode,
                        chapterNumber = (viewModel.list.size - viewModel.currentChapter).toString(),
                        chapterCount = viewModel.list.size.toString(),
                        currentPage = 1,
                        pages = 1,
                        previousButtonEnabled = viewModel.currentChapter < viewModel.list.lastIndex && viewModel.list.size > 1,
                        nextButtonEnabled = viewModel.currentChapter > 0 && viewModel.list.size > 1,
                        translate = translation?.let {
                            {
                                NovelTranslateBarItem(
                                    on = translateOn,
                                    onClick = { toggleTranslation?.invoke() },
                                    onHold = openTranslateOptions,
                                    popover = {
                                        if (translateOptionsOpen) {
                                            NovelTranslateOptionsPopup(it) { translateOptionsOpen = false }
                                        }
                                    },
                                )
                            }
                        },
                        modifier = Modifier
                            .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                            .padding(16.dp)
                            .clip(MaterialTheme.shapes.extraLarge)
                            .setBlurKind(blurKindState)
                    )
                    //}
                }
            }
        ) { p ->
            barSpace.update(p, showItems, windowSize)
            Box(
                modifier = Modifier
                    .setBlurKindSource(blurKindState)
                    .onSizeChanged { viewportHeight = it.height },
            ) {
                OtakuPullToRefreshBox(
                    // The page shows its own loading indicator then
                    isRefreshing = viewModel.isLoadingPages && page !is ReaderPage.Loading,
                    onRefresh = viewModel::refresh,
                    paddingValues = p
                ) {
                    ReaderChapters(
                        viewModel = viewModel,
                        livePage = page,
                        textSize = bodyTextSize,
                        viewportHeight = with(LocalDensity.current) { viewportHeight.toDp() },
                        topSpace = barSpace.top,
                        bottomSpace = barSpace.bottom,
                        translationShow = novelShowOf(translationShow),
                    )
                }
            }
            if (translation != null) {
                TranslateOverlay(
                    translation = translation,
                    barShown = showItems,
                    barHeight = barSpace.bottom,
                    onPick = openTranslateOptions,
                    askedAgain = toggleTranslation?.turnedOn ?: 0,
                )
            }
        }
    }
}

/** The status chip over the page, and the sheet that asks before translation turns on. */
@Composable
private fun TranslateOverlay(
    translation: NovelTranslation,
    barShown: Boolean,
    barHeight: Dp,
    onPick: () -> Unit,
    askedAgain: Int,
) {
    val status by translation.status.collectAsState()
    val nextReady by translation.nextReady.collectAsState()
    val languages by translation.languages.collectAsState()
    NovelTranslateChip(
        chip = novelChip(status, languages?.target, nextReady),
        barShown = barShown,
        barHeight = barHeight,
        onAction = { translation.onChipAction(it, onPick) },
        askedAgain = askedAgain,
    )

    val setup by translation.setup.collectAsState()
    val koin = getKoin()
    val destination = remember(koin) { koin.getOrNull<NovelTextDestination>() }
    val sendsText = remember(destination) { destination?.isServer ?: flowOf(false) }.collectAsState(false).value
    val navActions = LocalNavActions.current
    setup?.let {
        NovelSetupSheet(
            setup = it,
            translation = translation,
            sendsText = sendsText,
            onOpenModels = {
                translation.dismissSetup()
                navActions.translationModels()
            },
        )
    }
}

/**
 * The chapters, with the change from one to the next. [livePage] belongs to the current one. The bars cover [topSpace] and
 * [bottomSpace] while they show. A tap anywhere on the page, also there, shows or hides them.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderChapters(
    viewModel: ReadViewModel,
    livePage: ReaderPage,
    textSize: Int,
    viewportHeight: Dp,
    topSpace: Dp,
    bottomSpace: Dp,
    modifier: Modifier = Modifier,
    translation: NovelTranslation? = viewModel.translation,
    translationShow: NovelShow = NovelShow.Translation,
) {
    val held = rememberSaveable(translation, stateSaver = HeldParagraphSaver) { mutableStateOf<HeldParagraph?>(null) }
    AnimatedContent(
        targetState = viewModel.currentChapter,
        transitionSpec = {
            // Next lowers the index (newest-first list), Previous raises it
            val dir = if (targetState < initialState) 1 else -1
            (slideInHorizontally(tween(380)) { dir * it / 8 } + fadeIn(tween(380))) togetherWith
                    (slideOutHorizontally(tween(220)) { -dir * it / 8 } + fadeOut(tween(220))) using
                    SizeTransform(clip = false)
        },
        label = "chapterPage",
        modifier = modifier,
    ) { chapter ->
        // The outgoing page keeps its own content; only the current chapter follows livePage
        var page by remember { mutableStateOf(if (chapter == viewModel.currentChapter) livePage else ReaderPage.Plain("")) }
        // Set in composition so the current page recomposes when its content arrives;
        // the outgoing page is not current in the same pass, so it stays frozen
        if (chapter == viewModel.currentChapter) page = livePage
        val chapterScroll = rememberScrollState()
        val anchor = remember(translation, chapterScroll) {
            translation?.let {
                ScrollAnchor(chapterScroll) { position -> if (chapter == viewModel.currentChapter) it.onPosition(position) }
            }
        }
        // The outgoing page keeps this too
        val translationEnabled = translation?.enabled?.collectAsState()?.value == true
        var translationOn by remember { mutableStateOf(translationEnabled) }
        if (chapter == viewModel.currentChapter) translationOn = translationEnabled
        val covered = with(LocalDensity.current) { topSpace.roundToPx() }
        val em = with(LocalDensity.current) { textSize.sp.toPx() }
        SideEffect {
            anchor?.coveredTop = { if (viewModel.showInfo) covered else 0 }
            anchor?.em = em
            anchor?.plain = page as? ReaderPage.Plain
        }
        // Until the content has a size, and while the page before still fades out below it, the scroll range is not its own
        var laidOutPage by remember { mutableStateOf<ReaderPage?>(null) }
        var laidOutHeight by remember { mutableIntStateOf(0) }
        // Of an HTML chapter
        var blockLimit by rememberSaveable { mutableIntStateOf(BLOCK_STEP) }
        var laidOutLimit by remember { mutableIntStateOf(0) }
        var shownHeight by remember { mutableIntStateOf(0) }
        val contentTransition = updateTransition(page, label = "chapterContent")
        if (chapter == viewModel.currentChapter) {
            LaunchedEffect(chapter) { viewModel.chapterShown(chapter) }
            // Reaching the bottom of a chapter with text counts as reaching the end
            LaunchedEffect(chapter, chapterScroll) {
                snapshotFlow {
                    val shown = page
                    val hasContent = (shown is ReaderPage.Blocks && shown.blocks.size <= laidOutLimit) ||
                            (shown is ReaderPage.Plain && shown.text.isNotEmpty() &&
                                    (!translationOn || shown.paragraphs.size <= laidOutLimit))
                    val isSettled = laidOutPage === shown && laidOutHeight == shownHeight && !contentTransition.isRunning
                    // Translated text can bring the end into view without anyone having read up to it
                    val isScrolledTo = anchor?.changedSinceScroll != true
                    hasContent && isSettled && isScrolledTo && chapterScroll.maxValue > 0 && !chapterScroll.canScrollForward
                }
                    .first { it }
                viewModel.chapterEndReached()
            }
        }
        val chapterTransition = transition
        val rise = with(LocalDensity.current) { 10.dp.roundToPx() }
        val fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val riseSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val fadeOutSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        val toggleBars = { viewModel.showInfo = !viewModel.showInfo }
        val onLaidOut = { shown: ReaderPage, size: IntSize ->
            laidOutPage = shown
            laidOutHeight = size.height
        }
        val animateImages = remember(chapterTransition) { { !chapterTransition.isRunning } }
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Outside the padding, so the space for the bars and the space below a short chapter react too
                .chapterTap(toggleBars)
                .padding(horizontal = 4.dp)
                .anchoredScroll(chapterScroll, anchor)
                // Inside the scroll, so the text starts clear of the bars and still scrolls under them
                .padding(top = topSpace, bottom = bottomSpace)
        ) {
            // Always there, so the anchor also sees the bar and the space below it come and go
            Box(Modifier.anchoredItem(anchor, ABOVE_BLOCKS, isTranslated = false)) {
                ChapterRecapBar(viewModel, chapter, Modifier.padding(bottom = 4.dp))
            }

            contentTransition.AnimatedContent(
                contentKey = { it::class },
                transitionSpec = {
                    // The page is already moving while the chapter changes
                    if (chapterTransition.isRunning) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(fadeInSpec) + slideInVertically(riseSpec) { rise } togetherWith fadeOut(fadeOutSpec)
                    } using null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { shownHeight = it.height },
            ) { shown ->
                val chapterBlocks: @Composable (List<ChapterBlock>, Map<String, String>) -> Unit = { blocks, headers ->
                    // What this composition lays out, even if the limit is raised before that is done
                    val limit = blockLimit
                    ChapterBlocks(
                        blocks = blocks,
                        textSize = textSize.toFloat(),
                        headers = headers,
                        onTap = toggleBars,
                        modifier = Modifier.onSizeChanged {
                            onLaidOut(shown, it)
                            laidOutLimit = limit
                        },
                        animateImages = animateImages,
                        limit = limit,
                        onShowMore = { blockLimit += BLOCK_STEP },
                        translation = translation,
                        show = translationShow,
                        anchor = anchor,
                        onHold = { index ->
                            if (chapter == viewModel.currentChapter) {
                                held.value = HeldParagraph(chapter, viewModel.currentChapterModel?.url.orEmpty(), index)
                            }
                        },
                        held = { held.value?.takeIf { it.chapter == chapter }?.index },
                        isLive = { chapter == viewModel.currentChapter },
                    )
                }
                when (shown) {
                    is ReaderPage.Plain -> if (translationOn && shown.paragraphs.isNotEmpty()) {
                        // The text showed all of the chapter, so the blocks reach at least as far as the reader is
                        val reading = anchor?.paragraphFromText() ?: 0
                        if (reading >= blockLimit) blockLimit = (reading / BLOCK_STEP + 1) * BLOCK_STEP
                        chapterBlocks(shown.paragraphs, emptyMap())
                    } else {
                        Text(
                            shown.text,
                            fontSize = textSize.sp,
                            // 1.5x keeps the default 24sp line height at the default 16sp size
                            lineHeight = (textSize * 1.5f).sp,
                            onTextLayout = anchor?.let { { layout -> it.textLayout = layout } },
                            modifier = Modifier
                                .onSizeChanged { onLaidOut(shown, it) }
                                .fillMaxWidth()
                                .anchoredText(anchor, with(LocalDensity.current) { 4.dp.roundToPx() })
                                .padding(4.dp)
                                .clickable(
                                    indication = null,
                                    interactionSource = null,
                                    onClick = toggleBars
                                ),
                        )
                    }

                    is ReaderPage.Blocks -> chapterBlocks(shown.blocks, shown.headers)

                    else -> ReaderPageState(
                        page = shown,
                        height = (viewportHeight - topSpace - bottomSpace).coerceAtLeast(0.dp),
                        onRetry = viewModel::refresh,
                        onTap = toggleBars,
                    )
                }
            }

            val shownPage = page
            val isWhole = when (shownPage) {
                is ReaderPage.Plain -> !translationOn || shownPage.paragraphs.size <= blockLimit
                is ReaderPage.Blocks -> shownPage.blocks.size <= blockLimit
                else -> false
            }
            if (chapter <= 0 && isWhole) {
                Text(
                    "Last Chapter Reached",
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .fillMaxWidth()
                        .align(Alignment.CenterHorizontally)
                )
            }
        }
    }
    if (translation != null) {
        HeldParagraphSheet(
            held = held,
            translation = translation,
            page = livePage,
            // By address too: after the process died, the same place can hold another chapter
            isOpenChapter = { it.chapter == viewModel.currentChapter && it.url == viewModel.currentChapterModel?.url.orEmpty() },
        )
    }
}

@Composable
expect fun insetsController(defaultValue: Boolean): MutableState<Boolean>

@Composable
internal fun AddToFavoritesDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onAddToFavorites: () -> Unit,
) {
    if (show) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Add to Favorites?") },
            text = {
                Text("You have read a few chapters and seem to have some interest in this manga. Would you like to add it to your favorites?")
            },
            confirmButton = {
                TextButton(
                    onClick = onAddToFavorites
                ) {
                    Icon(Icons.Default.FavoriteBorder, null)
                    Spacer(Modifier.size(4.dp))
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss
                ) { Text("Cancel") }
            }
        )
    }
}