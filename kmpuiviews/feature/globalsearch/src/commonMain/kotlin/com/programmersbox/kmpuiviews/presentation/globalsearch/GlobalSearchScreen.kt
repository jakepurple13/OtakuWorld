package com.programmersbox.kmpuiviews.presentation.globalsearch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.NoSourcesInstalled
import com.programmersbox.kmpuiviews.presentation.components.NormalOtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.RegisterPageRefresh
import com.programmersbox.kmpuiviews.presentation.components.SearchLanguagesSheet
import com.programmersbox.kmpuiviews.presentation.components.blurkind.rememberBlurKindState
import com.programmersbox.kmpuiviews.presentation.components.blurkind.setBlurKind
import com.programmersbox.kmpuiviews.presentation.components.blurkind.setBlurKindSource
import com.programmersbox.kmpuiviews.presentation.components.optionsKmpSheet
import com.programmersbox.kmpuiviews.presentation.components.plus
import com.programmersbox.kmpuiviews.utils.ComponentState
import com.programmersbox.kmpuiviews.utils.ComposableUtils
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalSearchFocusRequest
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import com.programmersbox.kmpuiviews.utils.composables.modifiers.combineClickableWithIndication
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuImageElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuTitleElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.customSharedElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.rememberCoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.sharedItemKey
import com.programmersbox.kmpuiviews.utils.rememberBiometricOpening
import com.programmersbox.kmpuiviews.utils.tabTarget
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.clear_search
import otakuworld.kmpuiviews.generated.resources.global_search
import otakuworld.kmpuiviews.generated.resources.gs_no_sources

private const val MAX_WAITING_ROWS = 3

/** Searches every source, with the best match above a row of results for each source. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun GlobalSearchScreen(
    screen: Screen.GlobalSearchScreen,
    isHorizontal: Boolean,
    viewModel: GlobalSearchViewModel = koinViewModel { parametersOf(screen) },
) {
    val session = viewModel.session
    val state by session.state.collectAsStateWithLifecycle()
    val languages by viewModel.languages.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val favoriteUrls by viewModel.favoriteUrls.collectAsStateWithLifecycle()

    val navController = LocalNavActions.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val biometrics = rememberBiometricOpening()
    val blurKindState = rememberBlurKindState()
    var optionsSheet by optionsKmpSheet()

    // Two, so the results are still in place after typing without searching
    val startListState = rememberLazyListState()
    val resultsListState = rememberLazyListState()

    fun search(text: String) {
        if (text.isBlank()) return
        focusManager.clearFocus()
        resultsListState.requestScrollToItem(0)
        viewModel.submit(text)
    }

    // A search that did not come from here, such as after a language change, starts at the top too
    val nothingAnswered = (state as? GlobalSearchUiState.Results)
        ?.sources
        ?.all { it.outcome == SourceOutcome.Searching } == true
    DisposableEffect(nothingAnswered) {
        if (nothingAnswered) resultsListState.requestScrollToItem(0)
        onDispose { }
    }
    // The list would otherwise stay on its first recent search and leave a row added above it out of sight
    val typed = (state as? GlobalSearchUiState.Start)?.typed
    DisposableEffect(typed) {
        startListState.requestScrollToItem(0)
        onDispose { }
    }

    if (state !is GlobalSearchUiState.Start && state !is GlobalSearchUiState.NoSources) {
        RegisterPageRefresh(
            refreshing = (state as? GlobalSearchUiState.Results)?.finished == false,
            onRefresh = session::repeat,
        )
    }

    var showLanguages by remember { mutableStateOf(false) }
    if (showLanguages) {
        SearchLanguagesSheet(
            onDismiss = {
                showLanguages = false
                session.repeatIfSourcesChanged()
            }
        )
    }

    BackHandler(enabled = state is GlobalSearchUiState.Start && session.lastQuery != null) {
        focusManager.clearFocus()
        viewModel.stopEditing()
    }

    NormalOtakuScaffold(
        // The keyboard must not cover the recent searches
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime),
        topBar = {
            SearchTopBar(
                searchText = viewModel.searchText,
                onSearch = { search(viewModel.searchText.text.toString()) },
                modifier = Modifier
                    .then(if (blurKindState.showBlur) Modifier else Modifier.background(MaterialTheme.colorScheme.surface))
                    .setBlurKind(
                        blurKindState = blurKindState,
                        hazeScope = { progressive(blurKindState.hazeState.progressive(strongAtTop = true)) },
                    )
            )
        },
    ) { padding ->
        val contentPadding = padding + LocalNavHostPadding.current

        if (state is GlobalSearchUiState.NoSources) {
            NoSourcesInstalled(
                title = stringResource(Res.string.gs_no_sources),
                onGetExtensions = navController::extensionList,
                onAddRepo = null,
                contentPadding = contentPadding,
                modifier = Modifier
                    .setBlurKindSource(blurKindState)
                    .fillMaxSize(),
            )
            return@NormalOtakuScaffold
        }

        // Saved, so it is still open after a visit to Details
        var showSources by rememberSaveable { mutableStateOf(false) }

        LazyColumn(
            state = if (state is GlobalSearchUiState.Start) startListState else resultsListState,
            contentPadding = contentPadding,
            modifier = Modifier
                .setBlurKindSource(blurKindState)
                .fillMaxSize()
                .onTouchOrWheel(session::hold),
        ) {
            when (val current = state) {
                is GlobalSearchUiState.Start -> startItems(
                    typed = current.typed,
                    recent = recent,
                    languages = languages,
                    onSearch = ::search,
                    onDelete = viewModel::deleteRecent,
                    onLanguages = { showLanguages = true },
                )

                is GlobalSearchUiState.Results -> resultItems(
                    state = current,
                    favoriteUrls = favoriteUrls,
                    isWide = isHorizontal,
                    showSources = showSources,
                    statusBar = { modifier ->
                        SearchStatusBar(
                            state = current,
                            languages = languages,
                            expanded = showSources,
                            onToggle = { showSources = !showSources },
                            onLanguages = { showLanguages = true },
                            modifier = modifier,
                        )
                    },
                    onRetry = session::retry,
                    onSeeAll = { navController.sourceSearch(it.source.apiService.serviceName, current.query) },
                    onOpen = { scope.launch { biometrics.openIfNotIncognito(it, OpenedFrom.SEARCH) } },
                    onLongPress = { optionsSheet = it },
                )

                GlobalSearchUiState.Offline -> item(key = "offline") {
                    OfflineMessage(onTryNow = session::searchNow, modifier = Modifier.animateItem())
                }

                is GlobalSearchUiState.AllFailed -> item(key = "all_failed") {
                    AllFailedMessage(current.sourceCount, onRetryAll = session::retryAll, modifier = Modifier.animateItem())
                }

                is GlobalSearchUiState.NoMatches -> item(key = "no_matches") {
                    NoMatchesMessage(
                        state = current,
                        languages = languages,
                        onRetry = { session.retry(current.failed.map { it.key }.toSet()) },
                        onLanguages = { showLanguages = true },
                        modifier = Modifier.animateItem(),
                    )
                }

                GlobalSearchUiState.NoSources -> Unit
            }
        }
    }
}

private fun LazyListScope.resultItems(
    state: GlobalSearchUiState.Results,
    favoriteUrls: Set<String>,
    isWide: Boolean,
    showSources: Boolean,
    statusBar: @Composable (Modifier) -> Unit,
    onRetry: (Set<String>) -> Unit,
    onSeeAll: (SourceSearch) -> Unit,
    onOpen: (KmpItemModel) -> Unit,
    onLongPress: (KmpItemModel) -> Unit,
) {
    val coverWidth = if (isWide) 128.dp else 104.dp
    val cardCoverWidth = if (isWide) 150.dp else 122.dp

    item(key = "status") { statusBar(Modifier.animateItem()) }

    // Always there, so closing it is animated too
    item(key = "sources") {
        AnimatedVisibility(
            visible = showSources && state.sources.isNotEmpty(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
            modifier = Modifier.animateItem(),
        ) { SourceOutcomeList(state.sources, onRetry) }
    }

    if (state.card != null || state.resultCount == 0) {
        item(key = "card") {
            AnimatedContent(
                targetState = state,
                // From one title to another is up to the card
                contentKey = { it.card != null },
                transitionSpec = { fadeIn() togetherWith fadeOut() using SizeTransform(clip = false) },
                modifier = Modifier.animateItem(),
            ) { shown ->
                if (shown.card == null) {
                    BestMatchPlaceholder(coverWidth = cardCoverWidth)
                } else {
                    // Not in the item's key, which would end the animation from one search to the next
                    key(shown.generation) {
                        BestMatchCard(
                            card = shown.card,
                            favoriteUrls = favoriteUrls,
                            sourceLabel = { copy -> shown.labelOf(copy) },
                            onOpen = onOpen,
                            onLongPress = onLongPress,
                            coverWidth = cardCoverWidth,
                        )
                    }
                }
            }
        }
    }

    items(state.rows, key = { "row_${state.generation}_${it.source.key}" }, contentType = { "row" }) { row ->
        SourceRow(
            row = row,
            favoriteUrls = favoriteUrls,
            onSeeAll = { onSeeAll(row.source) },
            onOpen = onOpen,
            onLongPress = onLongPress,
            coverWidth = coverWidth,
            modifier = Modifier.animateItem(),
        )
    }

    val waiting = state.sources.filter { it.outcome == SourceOutcome.Searching }.take(MAX_WAITING_ROWS)
    items(waiting, key = { "wait_${it.key}" }, contentType = { "wait" }) {
        SourceRowPlaceholder(it, Modifier.animateItem(), coverWidth)
    }
    // Not known yet which sources will be searched
    if (state.sources.isEmpty() && !state.finished) {
        items(MAX_WAITING_ROWS, key = { "wait_$it" }, contentType = { "wait" }) {
            SourceRowPlaceholder(null, Modifier.animateItem(), coverWidth)
        }
    }

    val failed = state.sources.filter { it.outcome == SourceOutcome.Failed }
    if (failed.size > MAX_FAILED_NOTES) {
        item(key = "failed") { FailedNote(failed, state.sources, onRetry, Modifier.animateItem()) }
    } else {
        items(failed, key = { "failed_${it.key}" }, contentType = { "failed" }) {
            FailedNote(listOf(it), state.sources, onRetry, Modifier.animateItem())
        }
    }

    val noMatches = state.sources.filter { it.outcome == SourceOutcome.NoMatches }
    if (state.finished && noMatches.isNotEmpty()) {
        item(key = "none") { NoMatchesNote(noMatches, state.sources, Modifier.animateItem()) }
    }
}

/** What the card calls the source of [copy]. */
private fun GlobalSearchUiState.Results.labelOf(copy: KmpItemModel): SourceLabel = sources
    .firstOrNull { source -> (source.outcome as? SourceOutcome.Found)?.items.orEmpty().any { it === copy } }
    ?.label(sources)
    // A card that is fading out can be from the search before this one
    ?: SourceLabel(copy.source.displayName)

/** Calls [action] when a finger or button goes down, or the mouse wheel turns, whatever else reacts to it. */
private fun Modifier.onTouchOrWheel(action: () -> Unit) = pointerInput(action) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press || event.type == PointerEventType.Scroll) action()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchTopBar(
    searchText: TextFieldState,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }

    // Desktop "address bar" shortcut
    val searchFocus = LocalSearchFocusRequest.current
    LaunchedEffect(searchFocus?.pending) {
        if (searchFocus?.pending == true) {
            searchFocus.consume()
            focusRequester.requestFocus()
        }
    }
    // A request still pending when this screen leaves must not focus the field on a later, unrelated visit.
    DisposableEffect(searchFocus) { onDispose { searchFocus?.consume() } }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(TopAppBarDefaults.windowInsets)
            .padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
    ) {
        BackButton()
        TextField(
            state = searchText,
            placeholder = { Text(stringResource(Res.string.global_search)) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                AnimatedVisibility(searchText.text.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                    IconButton(
                        onClick = {
                            searchText.clearText()
                            focusRequester.requestFocus()
                        }
                    ) { Icon(Icons.Default.Close, stringResource(Res.string.clear_search)) }
                }
            },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { onSearch() },
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester)
        )
    }
}

@Composable
fun SearchCoverCard(
    model: KmpItemModel,
    onLongPress: (ComponentState) -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val coverHandoff = rememberCoverHandoff(model.sharedItemKey())
    val onCardClick = {
        coverHandoff.handOff()
        onClick()
    }
    ElevatedCard(
        modifier = modifier
            .size(
                ComposableUtils.IMAGE_WIDTH,
                ComposableUtils.IMAGE_HEIGHT
            )
            .tabTarget(onOpen = onCardClick, onMore = { onLongPress(ComponentState.Pressed) }, item = model.sharedItemKey())
            .clip(CardDefaults.shape)
            .combineClickableWithIndication(
                onLongPress = onLongPress,
                onClick = onCardClick
            )
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            ImageLoaderChoice(
                imageUrl = model.imageUrl,
                name = model.title,
                //placeHolder = { painterLogo() },
                placeHolder = { rememberVectorPainter(Icons.Default.BrokenImage) },
                contentScale = ContentScale.FillBounds,
                onImageSet = coverHandoff.onImageSet,
                modifier = Modifier
                    .matchParentSize()
                    .customSharedElement(OtakuImageElement(model.sharedItemKey()))
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black
                            ),
                            startY = 50f
                        )
                    )
            ) {
                Text(
                    model.title,
                    style = MaterialTheme
                        .typography
                        .bodyLarge
                        .copy(textAlign = TextAlign.Center, color = Color.White),
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                        .align(Alignment.BottomCenter)
                        .customSharedElement(OtakuTitleElement(model.sharedItemKey()))
                )
            }
        }
    }
}
