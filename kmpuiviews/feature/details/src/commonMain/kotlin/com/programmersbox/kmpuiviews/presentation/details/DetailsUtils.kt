package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Markunread
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwipeDown
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.BottomAppBarScrollBehavior
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.domain.moodtags.TitleRef
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.presentation.components.ToolTipWrapper
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.components.ListChoiceScreen
import com.programmersbox.kmpuiviews.presentation.components.addedToListsMessage
import com.programmersbox.kmpuiviews.presentation.components.ShareViaQrCode
import com.programmersbox.kmpuiviews.repository.ListRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.addToFavorites
import otakuworld.kmpuiviews.generated.resources.add_to_for_later_list
import otakuworld.kmpuiviews.generated.resources.add_to_list
import otakuworld.kmpuiviews.generated.resources.global_search_by_name
import otakuworld.kmpuiviews.generated.resources.hadAnUpdate
import otakuworld.kmpuiviews.generated.resources.more_options
import otakuworld.kmpuiviews.generated.resources.removeFromFavorites
import otakuworld.kmpuiviews.generated.resources.removeNotification
import otakuworld.kmpuiviews.generated.resources.reverseOrder
import otakuworld.kmpuiviews.generated.resources.save_for_later
import otakuworld.kmpuiviews.generated.resources.search
import otakuworld.kmpuiviews.generated.resources.shortcuts_close
import otakuworld.kmpuiviews.generated.resources.uc_share

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
internal fun AddToList(
    showLists: Boolean,
    showListsChange: (Boolean) -> Unit,
    info: KmpInfoModel,
    listDao: ListRepository,
    scope: CoroutineScope,
) {
    if (showLists) {
        val notifier = koinInject<InAppNotifier>()
        val sheetState = rememberModalBottomSheetState(true)
        BackHandler { showListsChange(false) }

        ModalBottomSheet(
            onDismissRequest = { showListsChange(false) },
            containerColor = MaterialTheme.colorScheme.surface,
            sheetState = sheetState
        ) {
            ListChoiceScreen(
                titles = listOf(TitleRef(info.url, info.title, info.description)),
                subtitle = info.title,
                onConfirm = { lists ->
                    scope.launch {
                        val added = lists.filter { item ->
                            listDao.addToList(
                                item.item.uuid,
                                info.title,
                                info.description,
                                info.url,
                                info.imageUrl,
                                info.source.serviceName
                            )
                        }
                        sheetState.hide()
                        notifier.success(addedToListsMessage(added))
                    }.invokeOnCompletion { showListsChange(false) }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            scope.launch { sheetState.hide() }
                                .invokeOnCompletion { showListsChange(false) }
                        }
                    ) { Icon(Icons.Default.Close, stringResource(Res.string.shortcuts_close)) }
                },
            )
        }
    }
}

@Composable
internal fun DetailActions(
    genericInfo: KmpGenericInfo,
    navController: NavigationActions,
    scope: CoroutineScope,
    info: KmpInfoModel,
    isSaved: Boolean,
    dao: ItemDao,
    isFavorite: Boolean,
    canNotify: Boolean,
    notifyAction: () -> Unit,
    onReverseChaptersClick: () -> Unit,
    onShowLists: () -> Unit,
    addToForLater: () -> Unit,
    onNoteClick: () -> Unit,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    customActions: @Composable () -> Unit = {},
    features: PlatformFeatures = platformFeatures,
) {
    val uriHandler = LocalUriHandler.current

    var showDropDown by remember { mutableStateOf(false) }

    val dropDownDismiss = { showDropDown = false }

    val shouldCheck by koinInject<NewSettingsHandling>()
        .mediaCheckerSettings
        .rememberPreference()

    DropdownMenu(
        expanded = showDropDown,
        onDismissRequest = dropDownDismiss,
    ) {
        RefreshMenuItem(isRefreshing = isRefreshing, onRefresh = onRefresh, dismiss = dropDownDismiss)

        DropdownMenuItem(
            onClick = {
                dropDownDismiss()
                uriHandler.openUri(info.url)
            },
            text = { Text("Open in Browser") },
            leadingIcon = { Icon(Icons.Default.OpenInBrowser, null) }
        )

        DropdownMenuItem(
            onClick = {
                dropDownDismiss()
                addToForLater()
            },
            text = { Text(stringResource(Res.string.add_to_for_later_list)) },
            leadingIcon = { Icon(Icons.Default.WatchLater, null) }
        )

        DropdownMenuItem(
            onClick = {
                dropDownDismiss()
                onShowLists()
            },
            text = { Text(stringResource(Res.string.add_to_list)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) }
        )

        if (!isSaved) {
            DropdownMenuItem(
                onClick = {
                    dropDownDismiss()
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
                text = { Text(stringResource(Res.string.save_for_later)) },
                leadingIcon = { Icon(Icons.Default.Save, null) }
            )
        } else {
            DropdownMenuItem(
                onClick = {
                    dropDownDismiss()
                    scope.launch(Dispatchers.IO) {
                        dao.getNotificationItemFlow(info.url)
                            .firstOrNull()
                            ?.let { dao.deleteNotification(it) }
                    }
                },
                text = { Text(stringResource(Res.string.removeNotification)) },
                leadingIcon = { Icon(Icons.Default.Delete, null) }
            )
        }

        if (isFavorite && shouldCheck.shouldRun && features.chapterNotifications) {
            DropdownMenuItem(
                onClick = {
                    dropDownDismiss()
                    notifyAction()
                },
                text = { Text(if (canNotify) "Check for updates" else "Do not check for updates") },
                leadingIcon = {
                    Icon(
                        if (canNotify) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                        null
                    )
                }
            )
        }

        DropdownMenuItem(
            onClick = {
                dropDownDismiss()
                navController.globalSearch(info.title)
            },
            text = { Text(stringResource(Res.string.global_search_by_name)) },
            leadingIcon = { Icon(Icons.Default.Search, null) }
        )

        DropdownMenuItem(
            onClick = {
                dropDownDismiss()
                onReverseChaptersClick()
            },
            text = { Text(stringResource(Res.string.reverseOrder)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null) }
        )

        DropdownMenuItem(
            onClick = {
                dropDownDismiss()
                onNoteClick()
            },
            text = { Text("Note") },
            leadingIcon = { Icon(Icons.Default.Edit, null) }
        )
    }

    customActions()

    ShareButton(info = info)

    genericInfo.DetailActions(infoModel = info, tint = LocalContentColor.current)

    IconButton(onClick = { showDropDown = true }) {
        Icon(Icons.Default.MoreVert, stringResource(Res.string.more_options))
    }
}

@Composable
internal fun ShareButton(
    info: KmpInfoModel,
) {
    var showQr by remember { mutableStateOf(false) }
    if (showQr) {
        ShareViaQrCode(
            url = info.url,
            title = info.title,
            imageUrl = info.imageUrl,
            apiService = info.source.serviceName,
            onClose = { showQr = false }
        )
    }

    IconButton(
        onClick = { showQr = true }
    ) { Icon(Icons.Default.Share, stringResource(Res.string.uc_share)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailBottomBar(
    navController: NavigationActions,
    onShowLists: () -> Unit,
    info: KmpInfoModel,
    customActions: @Composable () -> Unit,
    removeFromSaved: () -> Unit,
    isSaved: Boolean,
    canNotify: Boolean,
    notifyAction: () -> Unit,
    modifier: Modifier = Modifier,
    isFavorite: Boolean,
    onFavoriteClick: (Boolean) -> Unit,
    bottomAppBarScrollBehavior: BottomAppBarScrollBehavior? = null,
    windowInsets: WindowInsets = WindowInsets(0.dp),
    features: PlatformFeatures = platformFeatures,
) {
    BottomAppBar(
        actions = {
            val shouldCheck by koinInject<NewSettingsHandling>()
                .mediaCheckerSettings
                .rememberPreference()

            ToolTipWrapper(
                info = { Text("Add to List") }
            ) {
                IconButton(
                    onClick = onShowLists,
                ) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(Res.string.add_to_list)) }
            }

            ToolTipWrapper(
                info = { Text("Global Search by Name") }
            ) {
                IconButton(
                    onClick = { navController.globalSearch(info.title) },
                ) { Icon(Icons.Default.Search, stringResource(Res.string.search)) }
            }

            ToolTipWrapper(
                info = { Text(stringResource(if (isFavorite) Res.string.removeFromFavorites else Res.string.addToFavorites)) }
            ) {
                IconButton(onClick = { onFavoriteClick(isFavorite) }) {
                    Icon(
                        if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = stringResource(if (isFavorite) Res.string.removeFromFavorites else Res.string.addToFavorites),
                    )
                }
            }

            AnimatedVisibility(
                visible = isFavorite && shouldCheck.shouldRun && features.chapterNotifications,
                enter = fadeIn() + slideInHorizontally(),
                exit = slideOutHorizontally() + fadeOut()
            ) {
                ToolTipWrapper(info = { Text(if (canNotify) "Check for updates" else "Do not check for updates") }) {
                    IconButton(
                        onClick = notifyAction
                    ) {
                        Icon(
                            if (canNotify) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                            null
                        )
                    }
                }
            }

            customActions()
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = isSaved,
                enter = slideInHorizontally { it },
                exit = slideOutHorizontally { it },
                label = "",
            ) {
                ExtendedFloatingActionButton(
                    onClick = removeFromSaved,
                    text = { Text("Remove from Saved") },
                    icon = { Icon(Icons.Default.BookmarkRemove, null) },
                )
            }
        },
        scrollBehavior = bottomAppBarScrollBehavior,
        windowInsets = windowInsets,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalComposeUiApi::class)
@Composable
fun DetailFloatingActionButtonMenu(
    navController: NavigationActions,
    fabMenuExpanded: Boolean,
    onFabMenuExpandedChange: (Boolean) -> Unit,
    isVisible: Boolean,
    onShowLists: () -> Unit,
    info: KmpInfoModel,
    removeFromSaved: () -> Unit,
    addToSaved: () -> Unit,
    isSaved: Boolean,
    canNotify: Boolean,
    notifyAction: () -> Unit,
    modifier: Modifier = Modifier,
    isFavorite: Boolean,
    onFavoriteClick: (Boolean) -> Unit,
    features: PlatformFeatures = platformFeatures,
) {
    BackHandler(fabMenuExpanded) { onFabMenuExpandedChange(false) }

    FloatingActionButtonMenu(
        expanded = fabMenuExpanded,
        button = {
            ToggleFloatingActionButton(
                checked = fabMenuExpanded,
                onCheckedChange = { onFabMenuExpandedChange(!fabMenuExpanded) },
                modifier = Modifier
                    .semantics {
                        traversalIndex = -1f
                        stateDescription = if (fabMenuExpanded) "Expanded" else "Collapsed"
                        contentDescription = "Toggle menu"
                    }
                    .animateFloatingActionButton(
                        visible = isVisible || fabMenuExpanded,
                        alignment = Alignment.BottomEnd,
                        scaleAnimationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                        alphaAnimationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    )
            ) {
                val imageVector by remember {
                    derivedStateOf {
                        if (checkedProgress > 0.5f) Icons.Filled.Close else Icons.Filled.Add
                    }
                }
                Icon(
                    painter = rememberVectorPainter(imageVector),
                    contentDescription = null,
                    modifier = Modifier.animateIcon({ checkedProgress })
                )
            }
        },
        modifier = modifier
    ) {
        if (isSaved) {
            FloatingActionButtonMenuItem(
                onClick = {
                    onFabMenuExpandedChange(false)
                    removeFromSaved()
                },
                icon = { Icon(Icons.Default.BookmarkRemove, contentDescription = null) },
                text = { Text(text = "Remove from Saved") },
            )
        } else {
            FloatingActionButtonMenuItem(
                onClick = {
                    onFabMenuExpandedChange(false)
                    addToSaved()
                },
                icon = { Icon(Icons.Default.Save, null) },
                text = { Text(stringResource(Res.string.save_for_later)) },
            )
        }

        FloatingActionButtonMenuItem(
            onClick = {
                onFabMenuExpandedChange(false)
                onShowLists()
            },
            icon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
            text = { Text(text = "Add to List") },
        )

        FloatingActionButtonMenuItem(
            onClick = {
                onFabMenuExpandedChange(false)
                navController.globalSearch(info.title)
            },
            icon = { Icon(Icons.Default.Search, contentDescription = null) },
            text = { Text(text = "Global Search by Name") },
        )

        FloatingActionButtonMenuItem(
            onClick = { onFavoriteClick(isFavorite) },
            icon = {
                Icon(
                    if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = null,
                )
            },
            text = { Text(stringResource(if (isFavorite) Res.string.removeFromFavorites else Res.string.addToFavorites)) },
        )

        val shouldCheck by koinInject<NewSettingsHandling>()
            .mediaCheckerSettings
            .rememberPreference()

        if (isFavorite && shouldCheck.shouldRun && features.chapterNotifications) {
            FloatingActionButtonMenuItem(
                onClick = notifyAction,
                icon = {
                    Icon(
                        if (canNotify) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                        null
                    )
                },
                text = { Text(if (canNotify) "Check for updates" else "Do not check for updates") },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChapterListHeader(
    scope: CoroutineScope,
    reverseChapters: Boolean,
    onReverseChaptersClick: (Boolean) -> Unit,
    bottomPadding: Int,
    listState: LazyListState,
    listOfChapters: List<KmpChapterModel>,
    chapters: List<ChapterWatched>,
    detailsActions: DetailsActions,
) {
    ButtonGroup(
        overflowIndicator = { menuState ->
            FilledIconButton(
                onClick = {
                    if (menuState.isShowing) {
                        menuState.dismiss()
                    } else {
                        menuState.show()
                    }
                }
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "Localized description",
                )
            }
        },
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .measureWithLookaheadConstraints(),
    ) {
        clickableItem(
            onClick = {
                scope.launch {
                    listState.animateScrollToItem(
                        index = listOfChapters
                            .indexOfFirst { r -> chapters.any { it.url == r.url } }
                            .let { if (it == -1) listOfChapters.lastIndex else it },
                        scrollOffset = bottomPadding
                    )
                }
            },
            icon = { Icon(Icons.Default.SwipeDown, null) },
            label = "Last Read"
        )

        toggleableItem(
            checked = reverseChapters,
            onCheckedChange = onReverseChaptersClick,
            icon = { Icon(Icons.AutoMirrored.Filled.Sort, null) },
            label = "Reverse"
        )

        clickableItem(
            onClick = {
                scope.launch {
                    listState.animateScrollToItem(index = 0)
                }
            },
            icon = { Icon(Icons.Default.VerticalAlignTop, null) },
            label = "Top"
        )

        clickableItem(
            onClick = detailsActions.rereadClick,
            icon = { Icon(Icons.Default.Markunread, null) },
            label = "Reread"
        )
    }
}

/**
 * ButtonGroup decides how many items fit from its constraints. While the pane scaffold animates
 * widths, the approach pass would get different constraints than lookahead and place an item that
 * lookahead never measured ("LookaheadDelegate has not been measured yet"). Measuring both passes
 * with the lookahead constraints keeps the shown items the same.
 */
private fun Modifier.measureWithLookaheadConstraints(): Modifier {
    var lookaheadConstraints: Constraints? = null
    return layout { measurable, constraints ->
        if (isLookingAhead) lookaheadConstraints = constraints
        val placeable = measurable.measure(
            if (isLookingAhead) constraints else lookaheadConstraints ?: constraints
        )
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}