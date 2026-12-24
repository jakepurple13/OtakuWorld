package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.presentation.components.OtakuPullToRefreshBox
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope
import com.programmersbox.kmpuiviews.utils.composables.transitions.ChapterOpenMotion
import com.programmersbox.kmpuiviews.utils.composables.transitions.CircleRevealShape
import com.programmersbox.kmpuiviews.utils.composables.transitions.revealRadius
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.clear_search
import otakuworld.kmpuiviews.generated.resources.goBack
import otakuworld.kmpuiviews.generated.resources.history_no_matches
import otakuworld.kmpuiviews.generated.resources.searchHint

private const val SEARCH_REVEAL_MS = 400

/**
 * Searches the current source, on top of Browse. It opens as a circle growing from [revealFrom], a point in the window,
 * or from its own top end corner without one.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
internal fun BrowseSearch(
    visible: Boolean,
    sourceName: String,
    viewModel: RecentViewModel,
    onOpen: (KmpItemModel) -> Unit,
    onLongPress: (KmpItemModel) -> Unit,
    onClose: () -> Unit,
    revealFrom: () -> Offset? = { null },
) {
    val info = koinInject<KmpGenericInfo>()
    val reducedMotion = rememberReducedMotion()
    val focusManager = LocalFocusManager.current

    val close = {
        focusManager.clearFocus()
        viewModel.clearSearch()
        onClose()
    }
    // Added only while open, so it comes before the handlers of the screens around it
    if (visible) BackHandler { close() }

    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion) fadeIn() else EnterTransition.None,
        exit = if (reducedMotion) fadeOut() else ExitTransition.None,
    ) {
        val reveal by transition.animateFloat(
            transitionSpec = { tween(SEARCH_REVEAL_MS, easing = ChapterOpenMotion.Emphasized) },
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        var positionInWindow by remember { mutableStateOf(Offset.Zero) }

        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(visible) {
            // Coming back from a result must not bring the keyboard up again
            if (visible && viewModel.searchResults.isEmpty()) focusRequester.requestFocus()
        }

        val gridState = rememberLazyGridState()
        // The text of the last search, to tell "nothing found" from "nothing searched yet"
        var submitted by remember(sourceName) { mutableStateOf<String?>(null) }

        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { positionInWindow = it.positionInWindow() }
                .graphicsLayer {
                    if (reducedMotion || reveal >= 1f) return@graphicsLayer
                    val center = revealFrom()?.minus(positionInWindow) ?: Offset(size.width, 0f)
                    clip = true
                    shape = CircleRevealShape(center, revealRadius(size, center) * reveal)
                },
        ) {
            Column {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = SearchBarDefaults.inputFieldShape,
                    modifier = Modifier
                        .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    SearchBarDefaults.InputField(
                        query = viewModel.searchText,
                        onQueryChange = { viewModel.searchText = it },
                        onSearch = {
                            focusManager.clearFocus()
                            submitted = viewModel.searchText
                            gridState.requestScrollToItem(0)
                            viewModel.search()
                        },
                        expanded = true,
                        onExpandedChange = {},
                        placeholder = { Text(stringResource(Res.string.searchHint, sourceName), maxLines = 1) },
                        leadingIcon = {
                            IconButton(onClick = close) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.goBack))
                            }
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AnimatedVisibility(viewModel.searchResults.isNotEmpty()) {
                                    Text(viewModel.searchResults.size.toString(), Modifier.padding(horizontal = 8.dp))
                                }
                                AnimatedVisibility(viewModel.searchText.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.searchText = "" }) {
                                        Icon(Icons.Default.Cancel, stringResource(Res.string.clear_search))
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                }

                OtakuPullToRefreshBox(
                    isRefreshing = viewModel.isSearching,
                    onRefresh = {},
                    enabled = { false },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    // Closing hands the covers back to the list below, see RecentView
                    CompositionLocalProvider(
                        LocalNavigationAnimatedScope provides LocalNavigationAnimatedScope.current.takeIf { visible }
                    ) {
                        info.SearchListView(
                            list = viewModel.searchResults,
                            listState = gridState,
                            favorites = viewModel.favoriteList,
                            onLongPress = { item, _ -> onLongPress(item) },
                            paddingValues = LocalNavHostPadding.current,
                            modifier = Modifier,
                            onClick = onOpen,
                        )
                    }
                    // Blank text is never searched
                    val searched = submitted == viewModel.searchText && viewModel.searchText.isNotBlank()
                    if (viewModel.searchResults.isEmpty() && !viewModel.isSearching && searched) {
                        Text(
                            stringResource(Res.string.history_no_matches),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp),
                        )
                    }
                }
            }
        }
    }
}
