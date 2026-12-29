package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.ui.platform.testTag
import com.programmersbox.kmpuiviews.presentation.ProfileTags
import com.programmersbox.kmpuiviews.presentation.components.RegisterPageRefresh
import androidx.compose.animation.AnimatedContent
import com.programmersbox.telemetry.events.OpenedFrom
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.HideSource
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Source
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.ReportDrawnWhen
import com.programmersbox.kmpuiviews.presentation.components.NoSourcesInstalled
import com.programmersbox.kmpuiviews.presentation.components.OtakuHazeScaffold
import com.programmersbox.kmpuiviews.presentation.components.OtakuPullToRefreshBox
import com.programmersbox.kmpuiviews.presentation.components.ToolTipWrapper
import com.programmersbox.kmpuiviews.presentation.components.optionsKmpSheet
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsBolt
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CustomReposSheetHost
import com.programmersbox.kmpuiviews.presentation.settings.extensions.supportsCustomRepos
import com.programmersbox.kmpuiviews.presentation.settings.utils.showSourceChooser
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalSourcesRepository
import com.programmersbox.kmpuiviews.utils.composables.InfiniteListHandler
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope
import com.programmersbox.kmpuiviews.utils.rememberBiometricOpening
import dev.chrisbanes.haze.HazeProgressive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.browse
import otakuworld.kmpuiviews.generated.resources.browse_empty_title_read
import otakuworld.kmpuiviews.generated.resources.browse_empty_title_watch
import otakuworld.kmpuiviews.generated.resources.chooseASource
import otakuworld.kmpuiviews.generated.resources.search
import otakuworld.kmpuiviews.generated.resources.source_search_scroll_to_top
import otakuworld.kmpuiviews.generated.resources.you_re_offline

/** Stands for the tab name in the title, which otherwise follows the source pager. */
private const val NO_SOURCE_PAGE = -1

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
)
@Composable
fun RecentView(
    viewModel: RecentViewModel = koinViewModel(),
) {
    val info = koinInject<KmpGenericInfo>()
    val settingsHandling: NewSettingsHandling = koinInject()
    val dataStoreHandling = koinInject<DataStoreHandling>()
    val nativeCatalogs = koinInject<NativeCatalogs>()
    val state = viewModel.feed.gridState
    val scope = rememberCoroutineScope()
    val navActions = LocalNavActions.current
    val source = viewModel.currentSource
    val pull = rememberPullToRefreshState()

    val showBlur by settingsHandling.rememberShowBlur()

    val isConnected by viewModel.observeNetwork.collectAsStateWithLifecycle(true)

    val showButton by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 0 } }

    val sourceList = viewModel.sources
    // Derived so it updates when the sources load after the current source, not only when the source changes
    val currentIndex by remember {
        derivedStateOf {
            sourceList.indexOfFirst { it.apiService.serviceName == viewModel.currentSource?.serviceName }
        }
    }
    val pagerState = rememberPagerState(
        initialPage = currentIndex.coerceAtLeast(0),
        initialPageOffsetFraction = 0f
    ) { sourceList.size }

    LaunchedEffect(currentIndex) {
        if (currentIndex == -1) return@LaunchedEffect
        pagerState.scrollToPage(currentIndex)
        // Only a page the user swiped to changes the source, never the pager catching up
        snapshotFlow { pagerState.settledPage }
            .collect {
                if (it != currentIndex) {
                    sourceList
                        .getOrNull(it)
                        ?.let { s -> dataStoreHandling.currentService.set(s.apiService.serviceName) }
                }
            }
    }

    fun contentOf(list: BrowseList) = browseContent(
        sourcesLoaded = viewModel.sourcesLoaded,
        hasSources = sourceList.isNotEmpty(),
        hasItems = viewModel.feedOf(list).items.isNotEmpty(),
    )

    val isEmpty = contentOf(viewModel.visibleList) == BrowseContent.Empty
    if (!isEmpty) RegisterPageRefresh(viewModel.feed.isRefreshing, viewModel.feed::reset)

    var optionsSheet by optionsKmpSheet()

    var showSourceChooser by showSourceChooser()

    var showCustomRepos by remember { mutableStateOf(false) }
    if (showCustomRepos) CustomReposSheetHost(onDismissRequest = { showCustomRepos = false })

    val biometric = rememberBiometricOpening()

    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchIconCenter by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(isEmpty) { if (isEmpty) searchOpen = false }

    Box {
        OtakuHazeScaffold(
            // The keyboard must not reach what search covers
            modifier = Modifier
                .focusProperties { onEnter = { if (searchOpen) cancelFocusChange() } }
                .focusGroup(),
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AnimatedVisibility(
                                viewModel.isIncognitoSource,
                                enter = slideInHorizontally() + fadeIn(),
                                exit = fadeOut() + slideOutHorizontally()
                            ) {
                                Icon(Icons.Default.HideSource, null)
                            }

                            AnimatedVisibility(
                                !isConnected,
                                enter = slideInHorizontally() + fadeIn(),
                                exit = fadeOut() + slideOutHorizontally()
                            ) {
                                ToolTipWrapper(
                                    info = { Text(stringResource(Res.string.you_re_offline)) }
                                ) {
                                    Icon(
                                        Icons.Default.CloudOff,
                                        null
                                    )
                                }
                            }
                        }
                    },
                    title = {
                        AnimatedContent(
                            targetState = if (isEmpty) NO_SOURCE_PAGE else pagerState.targetPage,
                            transitionSpec = {
                                if (targetState > initialState) {
                                    slideInVertically { height -> height } + fadeIn() togetherWith
                                            slideOutVertically { height -> -height } + fadeOut()
                                } else {
                                    slideInVertically { height -> -height } + fadeIn() togetherWith
                                            slideOutVertically { height -> height } + fadeOut()
                                }.using(SizeTransform(clip = false))
                            },
                            label = ""
                        ) { targetState ->
                            val pageSource = sourceList.getOrNull(targetState)?.apiService
                            BrowseTitle(
                                sourceName = if (targetState == NO_SOURCE_PAGE) stringResource(Res.string.browse)
                                else pageSource?.displayName.orEmpty(),
                                // Same as visibleList wherever there is a menu, also while the pager is between two sources
                                selected = viewModel.selectedList,
                                secondList = pageSource?.secondList,
                                onSelect = viewModel::selectList,
                            )
                        }
                    },
                    actions = {
                        QuickActionsBolt()
                        AnimatedVisibility(visible = !isEmpty) {
                            IconButton(
                                onClick = { searchOpen = true },
                                enabled = source != null,
                                modifier = Modifier.onGloballyPositioned { searchIconCenter = it.boundsInWindow().center },
                            ) { Icon(Icons.Default.Search, stringResource(Res.string.search)) }
                        }
                        AnimatedVisibility(visible = !isEmpty) {
                            // Read here, not in the page: scrolling can compose a page inside an unconfined coroutine,
                            // where loading a string for the first time never finishes
                            val chooseASource = stringResource(Res.string.chooseASource)
                            // Bounded height, otherwise each page is screen-tall and short swipes snap back
                            VerticalPager(
                                state = pagerState,
                                modifier = Modifier.height(TopAppBarDefaults.TopAppBarExpandedHeight)
                            ) {
                                Box(Modifier.fillMaxHeight()) {
                                    IconButton(
                                        onClick = { showSourceChooser = true },
                                        modifier = Modifier.align(Alignment.Center)
                                    ) { Icon(Icons.Default.Source, chooseASource) }
                                }
                            }
                        }
                        AnimatedVisibility(visible = showButton && !isEmpty) {
                            IconButton(onClick = { scope.launch { state.animateScrollToItem(0) } }) {
                                Icon(Icons.Default.ArrowUpward, stringResource(Res.string.source_search_scroll_to_top))
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = if (showBlur)
                            Color.Transparent
                        else
                            Color.Unspecified
                    ),
                )
            },
            blurTopBar = showBlur,
            topBarBlur = { progressive(it.progressive(strongAtTop = true)) },
        ) { p ->
            OtakuPullToRefreshBox(
                isRefreshing = viewModel.feed.isRefreshing,
                onRefresh = { viewModel.feed.reset() },
                state = pull,
                paddingValues = p,
                enabled = { !isEmpty },
            ) {
                // A result can also be in the list behind it. Only the one that was tapped may fly to Details.
                CompositionLocalProvider(
                    LocalNavigationAnimatedScope provides LocalNavigationAnimatedScope.current.takeIf { !searchOpen }
                ) {
                    BrowseContentSwitcher(
                        selected = viewModel.visibleList,
                        content = ::contentOf,
                        empty = {
                            val installed by LocalSourcesRepository.current.sources.collectAsStateWithLifecycle()
                            NoSourcesInstalled(
                                title = stringResource(
                                    if (info.sourceType == "anime") Res.string.browse_empty_title_watch
                                    else Res.string.browse_empty_title_read
                                ),
                                onGetExtensions = navActions::extensionList,
                                onAddRepo = { showCustomRepos = true }.takeIf { supportsCustomRepos(nativeCatalogs, installed) },
                                contentPadding = p,
                                modifier = Modifier.fillMaxSize(),
                            )
                        },
                        loading = {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .padding(top = p.calculateTopPadding())
                            ) { info.ComposeShimmerItem() }
                        },
                        list = { list ->
                            ReportDrawnWhen { true }
                            val feed = viewModel.feedOf(list)
                            info.ItemListView(
                                list = feed.items,
                                listState = feed.gridState,
                                favorites = viewModel.favoriteList,
                                paddingValues = p,
                                onLongPress = { item, _ ->
                                    optionsSheet = item
                                    //newItemModel(item)
                                    //newItemModel(if (c == ComponentState.Pressed) item else null)
                                    //showBanner = c == ComponentState.Pressed
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag(ProfileTags.RecentList)
                            ) {
                                val from = if (list == BrowseList.Recent) OpenedFrom.RECENT else OpenedFrom.ALL
                                scope.launch { biometric.openIfNotIncognito(it, from) }
                            }

                            val canLoadMore = if (list == BrowseList.Recent) source?.canScroll else source?.canScrollAll
                            // Inside the list's own content, because the handler keeps the first state it is given
                            if (canLoadMore == true && feed.items.isNotEmpty()) {
                                InfiniteListHandler(listState = feed.gridState, buffer = info.scrollBuffer) { feed.loadMore() }
                            }
                        },
                    )
                }
            }
        }

        BrowseSearch(
            visible = searchOpen && !isEmpty,
            sourceName = source?.displayName.orEmpty(),
            viewModel = viewModel,
            onOpen = { scope.launch { biometric.openIfNotIncognito(it, OpenedFrom.ALL) } },
            onLongPress = { optionsSheet = it },
            onClose = { searchOpen = false },
            revealFrom = { searchIconCenter },
        )
    }
}
