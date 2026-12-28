package com.programmersbox.novel.shared.reader

import androidx.compose.ui.platform.testTag
import com.programmersbox.kmpuiviews.presentation.ProfileTags
import com.programmersbox.kmpuiviews.theme.SeedColorTheme
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.datastore.asState
import com.programmersbox.novel.shared.novelTextSize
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

    LaunchedEffect(showItems) {
        insetsController = showItems
        if (showItems) {
            delay(250)
            showFloatBar = true
        } else {
            showFloatBar = false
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
            modifier = Modifier.testTag(ProfileTags.Reader),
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
                        currentChapter = viewModel
                            .currentChapterModel
                            ?.name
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
                        modifier = Modifier
                            .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                            .padding(FloatingBarMargin)
                            .clip(MaterialTheme.shapes.extraLarge)
                            .setBlurKind(blurKindState)
                    )
                    //}
                }
            }
        ) { p ->
            val barPadding = barPadding()
            Box(
                modifier = Modifier.setBlurKindSource(blurKindState),
            ) {
                OtakuPullToRefreshBox(
                    isRefreshing = viewModel.isLoadingPages,
                    onRefresh = viewModel::refresh,
                    paddingValues = p
                ) {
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
                    ) { chapter ->
                        // The outgoing page keeps its own text; only the current chapter follows pageList
                        var pageText by remember { mutableStateOf(if (chapter == viewModel.currentChapter) viewModel.pageList else "") }
                        // Read in composition so the current page recomposes when its text arrives;
                        // the outgoing page is not current in the same pass, so it stays frozen
                        val livePageText = viewModel.pageList
                        if (chapter == viewModel.currentChapter) pageText = livePageText
                        val chapterScroll = rememberScrollState()
                        if (chapter == viewModel.currentChapter) {
                            LaunchedEffect(chapter) { viewModel.chapterShown(chapter) }
                            // Reaching the bottom of a chapter with text counts as reaching the end
                            LaunchedEffect(chapter, chapterScroll) {
                                snapshotFlow { pageText.isNotEmpty() && chapterScroll.maxValue > 0 && !chapterScroll.canScrollForward }
                                    .first { it }
                                viewModel.chapterEndReached()
                            }
                        }
                        ChapterPage(
                            text = pageText,//AnnotatedString.fromHtml(viewModel.pageList),
                            textSize = bodyTextSize.sp,
                            barPadding = barPadding,
                            scrollState = chapterScroll,
                            isLastChapter = chapter <= 0,
                            onClick = { viewModel.showInfo = !viewModel.showInfo },
                        ) { ChapterRecapBar(viewModel, chapter) }
                    }
                }
            }
        }
    }
}

/** One chapter's text. A tap anywhere on it calls [onClick], also where the bars were. */
@Composable
internal fun ChapterPage(
    text: String,
    textSize: TextUnit,
    barPadding: PaddingValues,
    scrollState: ScrollState,
    isLastChapter: Boolean,
    onClick: () -> Unit,
    recap: @Composable () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxSize()
            // Outside the padding, so the strips where the bars were react too
            .clickable(
                indication = null,
                interactionSource = null,
                onClick = onClick
            )
            .padding(horizontal = 4.dp)
            .verticalScroll(scrollState)
            // Inside the scroll, so the text starts clear of the bars and still scrolls under them
            .padding(barPadding)
    ) {
        recap()

        //FIXME: Fix this
        Text(
            text,
            fontSize = textSize,
            // 1.5x keeps the default 24sp line height at the default 16sp size
            lineHeight = textSize * 1.5f,
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
        )

        if (isLastChapter) {
            Text(
                "Last Chapter Reached",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally)
            )
        }
    }
}

/** The room the reader's bars take while they show. It stays the same when they hide, so the text doesn't jump. */
@Composable
internal fun barPadding(insets: WindowInsets = barInsets()): PaddingValues {
    val system = insets.asPaddingValues()
    return PaddingValues(
        top = system.calculateTopPadding() + TopAppBarDefaults.TopAppBarExpandedHeight,
        bottom = system.calculateBottomPadding() + FloatingBarHeight + FloatingBarMargin * 2,
    )
}

internal val FloatingBarMargin = 16.dp

/** The system bars' insets, the same whether the reader shows or hides those bars. */
@Composable
internal expect fun barInsets(): WindowInsets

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