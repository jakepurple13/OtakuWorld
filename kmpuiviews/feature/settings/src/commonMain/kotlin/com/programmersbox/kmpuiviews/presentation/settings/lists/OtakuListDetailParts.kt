package com.programmersbox.kmpuiviews.presentation.settings.lists

import com.programmersbox.kmpuiviews.utils.isLocked
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.AssistChip
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.runtime.key
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.presentation.components.ai.Spark
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.presentation.components.ai.generatingBorder
import com.programmersbox.kmpuiviews.presentation.components.ai.generatingOutlineColors
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import otakuworld.kmpuiviews.generated.resources.ai_error
import otakuworld.kmpuiviews.generated.resources.ai_suggest_names
import otakuworld.kmpuiviews.generated.resources.ai_write_description
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoods
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.kmpuiviews.painterLogo
import com.programmersbox.kmpuiviews.utils.LocalSourcesRepository
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import com.programmersbox.kmpuiviews.utils.rememberBiometricPrompting
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.cancel
import otakuworld.kmpuiviews.generated.resources.confirm
import otakuworld.kmpuiviews.generated.resources.goBack

@Composable
private fun sourceColors() = listOf(
    MaterialTheme.colorScheme.primary,
    MaterialTheme.colorScheme.tertiary,
    MaterialTheme.colorScheme.secondary,
    MaterialTheme.colorScheme.primaryContainer,
    MaterialTheme.colorScheme.tertiaryContainer,
    MaterialTheme.colorScheme.secondaryContainer,
)

@Composable
internal fun ListHeroHeader(
    customList: CustomList,
    coverUrl: String,
    sources: List<Pair<String, Int>>,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    suggestAvailable: Boolean = false,
    onWriteDescription: () -> Unit = {},
    moods: ListMoods? = null,
    customMoods: List<String> = emptyList(),
    canSuggestMoods: Boolean = false,
    suggestingMoods: Boolean = false,
    onPinMood: (String) -> Unit = {},
    onRemoveMood: (String) -> Unit = {},
    onToggleMood: (String) -> Unit = {},
    onCreateMood: (String) -> Unit = {},
    onSuggestMoods: () -> Unit = {},
    features: PlatformFeatures = platformFeatures,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        ImageLoaderChoice(
            imageUrl = coverUrl,
            name = "",
            placeHolder = { painterLogo() },
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .matchParentSize()
                .blur(32.dp)
                .alpha(0.5f)
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0.3f to Color.Transparent,
                        1f to MaterialTheme.colorScheme.surface,
                    )
                )
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 4.dp, end = 4.dp, bottom = 8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.goBack)) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "Edit list") }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(horizontal = 12.dp)
            ) {
                ImageLoaderChoice(
                    imageUrl = coverUrl,
                    name = customList.item.name,
                    placeHolder = { painterLogo() },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(96.dp)
                        .aspectRatio(2f / 3f)
                        .clip(MaterialTheme.shapes.medium)
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.animateContentSize()
                ) {
                    Text(
                        customList.item.name,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    AnimatedVisibility(
                        visible = customList.item.description.isBlank() && suggestAvailable,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        AssistChip(
                            onClick = onWriteDescription,
                            label = { Text(stringResource(Res.string.ai_write_description)) },
                            leadingIcon = { Spark(spinning = false, modifier = Modifier.size(18.dp)) },
                        )
                    }
                    if (customList.item.description.isNotBlank()) {
                        Text(
                            customList.item.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (moods != null) {
                        ListMoodRow(
                            moods = moods,
                            customMoods = customMoods,
                            canSuggest = canSuggestMoods,
                            suggesting = suggestingMoods,
                            listName = customList.item.name,
                            onPin = onPinMood,
                            onRemove = onRemoveMood,
                            onToggle = onToggleMood,
                            onCreate = onCreateMood,
                            onSuggest = onSuggestMoods,
                        )
                    }
                    Text(
                        "${customList.list.size} titles · ${sources.size} sources",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (customList.item.isLocked(features)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Lock,
                                null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                "Locked with biometrics",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (sources.size > 1) {
                SourceMixBar(
                    sources = sources,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun SourceMixBar(
    sources: List<Pair<String, Int>>,
    modifier: Modifier = Modifier,
) {
    val colors = sourceColors()
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(MaterialTheme.shapes.small)
    ) {
        sources.forEachIndexed { index, (_, count) ->
            Box(
                modifier = Modifier
                    .weight(count.toFloat())
                    .fillMaxHeight()
                    .background(colors[index % colors.size])
            )
        }
    }
}

@Composable
internal fun SourceChipsRow(
    sources: List<Pair<String, Int>>,
    total: Int,
    filtered: List<String>,
    allSourcesShown: Boolean,
    onSelectSource: (String) -> Unit,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        item {
            FilterChip(
                selected = allSourcesShown,
                onClick = onShowAll,
                label = { Text("All") },
                trailingIcon = { Text(total.toString()) },
                modifier = Modifier.animateItem(),
            )
        }
        items(sources, key = { it.first }) { (source, count) ->
            FilterChip(
                selected = !allSourcesShown && source in filtered,
                onClick = { onSelectSource(source) },
                label = { Text(LocalSourcesRepository.current.displayNameFor(source)) },
                trailingIcon = { Text(count.toString()) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
internal fun CollapsedListBar(
    customList: CustomList,
    coverUrl: String,
    countLabel: String,
    onBack: () -> Unit,
    containerColor: Color,
    modifier: Modifier = Modifier,
    features: PlatformFeatures = platformFeatures,
    chips: @Composable () -> Unit,
) {
    Surface(
        color = containerColor,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .statusBarsPadding()
                .padding(bottom = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.goBack)) }
                ImageLoaderChoice(
                    imageUrl = coverUrl,
                    name = customList.item.name,
                    placeHolder = { painterLogo() },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(28.dp)
                        .aspectRatio(2f / 3f)
                        .clip(MaterialTheme.shapes.extraSmall)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        customList.item.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        countLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (customList.item.isLocked(features)) {
                    Icon(
                        Icons.Default.Lock,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(18.dp)
                    )
                }
            }
            chips()
        }
    }
}

internal enum class ListToolbarMode { Browse, Search, Select }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ListFloatingToolbar(
    mode: ListToolbarMode,
    searchQuery: TextFieldState,
    searchPlaceholder: String,
    selectedCount: Int,
    canDeleteList: Boolean,
    onSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSort: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onExport: () -> Unit,
    onDeleteList: () -> Unit,
    onRandom: () -> Unit,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onAddToList: () -> Unit,
    onRemove: () -> Unit,
    onInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Keep the last non-zero count and the last FAB mode so the outgoing Select row and the
    // exiting FAB keep what they showed instead of flashing "0 selected" or the wrong icon.
    var shownCount by remember { mutableIntStateOf(selectedCount) }
    if (selectedCount > 0) shownCount = selectedCount
    var fabMode by remember { mutableStateOf(if (mode == ListToolbarMode.Search) ListToolbarMode.Browse else mode) }
    if (mode != ListToolbarMode.Search) fabMode = mode

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            expandedShadowElevation = FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
        ) {
            AnimatedContent(
                targetState = mode,
                contentAlignment = Alignment.CenterStart,
                transitionSpec = {
                    EnterTransition.None
                        .togetherWith(fadeOut(tween(90)))
                        .using(
                            SizeTransform { _, _ ->
                                spring(
                                    dampingRatio = 0.8f,
                                    stiffness = 380f,
                                    visibilityThreshold = IntSize.VisibilityThreshold
                                )
                            }
                        )
                },
                label = "list_toolbar_mode",
            ) { target ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (target) {
                        ListToolbarMode.Browse -> {
                            StaggerIn(0) { IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Search") } }
                            StaggerIn(1) { IconButton(onClick = onSort) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort and view") } }
                            StaggerIn(2) { IconButton(onClick = onShare) { Icon(Icons.Default.Share, "Share") } }
                            StaggerIn(3) {
                                Box {
                                    var showMenu by remember { mutableStateOf(false) }
                                    IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, "More") }
                                    DropdownMenu(
                                        expanded = showMenu,
                                        onDismissRequest = { showMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Edit list") },
                                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                                            onClick = {
                                                showMenu = false
                                                onEdit()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Export") },
                                            leadingIcon = { Icon(Icons.Default.ImportExport, null) },
                                            onClick = {
                                                showMenu = false
                                                onExport()
                                            }
                                        )
                                        if (canDeleteList) {
                                            DropdownMenuItem(
                                                text = { Text("Delete list", color = MaterialTheme.colorScheme.error) },
                                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                                onClick = {
                                                    showMenu = false
                                                    onDeleteList()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        ListToolbarMode.Search -> {
                            val focusRequester = remember { FocusRequester() }
                            LaunchedEffect(Unit) { focusRequester.requestFocus() }
                            StaggerIn(0) { IconButton(onClick = onCloseSearch) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close search") } }
                            StaggerIn(1) {
                                TextField(
                                    state = searchQuery,
                                    placeholder = { Text(searchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                    ),
                                    modifier = Modifier
                                        .widthIn(max = 240.dp)
                                        .focusRequester(focusRequester)
                                )
                            }
                            StaggerIn(2) {
                                IconButton(
                                    onClick = { searchQuery.clearText() },
                                    enabled = searchQuery.text.isNotEmpty(),
                                ) { Icon(Icons.Default.Close, "Clear search") }
                            }
                        }

                        ListToolbarMode.Select -> {
                            StaggerIn(0) { IconButton(onClick = onClearSelection) { Icon(Icons.Default.Close, "Stop selecting") } }
                            StaggerIn(1) { SelectedCountLabel(shownCount, Modifier.padding(horizontal = 4.dp)) }
                            StaggerIn(2) { IconButton(onClick = onSelectAll) { Icon(Icons.Default.SelectAll, "Select all") } }
                            StaggerIn(3) { IconButton(onClick = onAddToList) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to another list") } }
                            AnimatedVisibility(shownCount == 1) {
                                IconButton(onClick = onInfo) { Icon(Icons.Default.Info, "Info") }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = mode != ListToolbarMode.Search,
            enter = expandHorizontally(spring(dampingRatio = 0.7f, stiffness = 450f, visibilityThreshold = IntSize.VisibilityThreshold)) +
                scaleIn(spring(dampingRatio = 0.7f, stiffness = 450f)) +
                fadeIn(),
            exit = shrinkHorizontally(spring(dampingRatio = 0.9f, stiffness = 600f, visibilityThreshold = IntSize.VisibilityThreshold)) +
                scaleOut(tween(150)) +
                fadeOut(tween(150)),
        ) {
            Row {
                Spacer(Modifier.width(8.dp))
                ModeFab(
                    isSelect = fabMode == ListToolbarMode.Select,
                    onClick = if (fabMode == ListToolbarMode.Select) onRemove else onRandom,
                )
            }
        }
    }
}

/**
 * Fades and scales one toolbar item in with a springy overshoot, delayed by its position so a new
 * row fills in left to right. Items shown as part of the toolbar's first appearance (no mode
 * change in flight) start at rest.
 */
@Composable
private fun AnimatedContentScope.StaggerIn(
    index: Int,
    content: @Composable () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val progress = remember {
        Animatable(if (transition.currentState == EnterExitState.PreEnter && !reducedMotion) 0f else 1f)
    }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(50L + index * 35L)
            progress.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = 600f))
        }
    }
    Box(
        Modifier.graphicsLayer {
            val scale = 0.85f + 0.15f * progress.value
            scaleX = scale
            scaleY = scale
            alpha = progress.value.coerceIn(0f, 1f)
        }
    ) { content() }
}

/** "N selected", with the number rolling up when it grows and down when it shrinks. */
@Composable
private fun SelectedCountLabel(count: Int, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        AnimatedContent(
            targetState = count,
            transitionSpec = {
                val up = targetState > initialState
                val slide = spring(
                    dampingRatio = 0.8f,
                    stiffness = 600f,
                    visibilityThreshold = IntOffset.VisibilityThreshold
                )
                (slideInVertically(slide) { if (up) it else -it } + fadeIn())
                    .togetherWith(slideOutVertically(tween(160)) { if (up) -it else it } + fadeOut(tween(160)))
                    .using(SizeTransform(clip = true))
            },
            label = "selected_count",
        ) { Text("$it", style = MaterialTheme.typography.titleSmall) }
        Text(" selected", style = MaterialTheme.typography.titleSmall)
    }
}

/** The toolbar FAB: Shuffle in Browse, Remove in Select. Recolors and turns its icon a quarter turn on swap. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModeFab(
    isSelect: Boolean,
    onClick: () -> Unit,
) {
    val vibrant = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
    val containerColor by animateColorAsState(
        if (isSelect) MaterialTheme.colorScheme.errorContainer else vibrant.fabContainerColor,
        label = "fab_container"
    )
    val contentColor by animateColorAsState(
        if (isSelect) MaterialTheme.colorScheme.onErrorContainer else vibrant.fabContentColor,
        label = "fab_content"
    )
    // VibrantFloatingActionButton fills its slot; inside HorizontalFloatingToolbar that slot is the
    // baseline FAB size, so give it the same box here.
    Box(Modifier.size(56.dp)) {
        FloatingToolbarDefaults.VibrantFloatingActionButton(
            onClick = onClick,
            containerColor = containerColor,
            contentColor = contentColor,
        ) {
            AnimatedContent(
                targetState = isSelect,
                transitionSpec = {
                    fadeIn(tween(200, delayMillis = 60))
                        .togetherWith(fadeOut(tween(140)))
                        .using(SizeTransform(clip = false))
                },
                label = "fab_icon",
            ) { select ->
                val turn = remember { Animatable(if (transition.currentState == EnterExitState.PreEnter) -90f else 0f) }
                LaunchedEffect(Unit) { turn.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 500f)) }
                Box(Modifier.graphicsLayer { rotationZ = turn.value }) {
                    if (select) Icon(Icons.Default.Delete, "Remove from list")
                    else Icon(Icons.Default.Shuffle, "Random title")
                }
            }
        }
    }
}

private val ListSort.label
    get() = when (this) {
        ListSort.RecentlyAdded -> "Recently added"
        ListSort.Title -> "Title A–Z"
        ListSort.Source -> "Source"
    }

private val ListViewMode.label
    get() = when (this) {
        ListViewMode.Grid -> "Grid"
        ListViewMode.BySource -> "Grouped by source"
    }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SortAndViewSheet(
    sort: ListSort,
    viewMode: ListViewMode,
    onSort: (ListSort) -> Unit,
    onViewMode: (ListViewMode) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
        ) {
            Text("Sort", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ListSort.entries.forEach {
                    FilterChip(
                        selected = sort == it,
                        onClick = { onSort(it) },
                        label = { Text(it.label) },
                    )
                }
            }
            Text("View", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ListViewMode.entries.forEach {
                    FilterChip(
                        selected = viewMode == it,
                        onClick = { onViewMode(it) },
                        label = { Text(it.label) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditListSheet(
    customList: CustomList,
    coverUrl: String,
    onChangeCover: () -> Unit,
    onSave: (name: String, description: String) -> Unit,
    addSecurityItem: (String) -> Unit,
    removeSecurityItem: (String) -> Unit,
    onDismiss: () -> Unit,
    suggestAvailable: Boolean = false,
    nameSuggestions: AiTextState = AiTextState.Idle,
    descriptionDraft: AiTextState = AiTextState.Idle,
    onSuggestNames: () -> Unit = {},
    onDraftDescription: () -> Unit = {},
    onClearDrafts: () -> Unit = {},
    autoDraftDescription: Boolean = false,
    features: PlatformFeatures = platformFeatures,
) {
    val biometric = rememberBiometricPrompting()
    var showSecurityDialog by remember { mutableStateOf(false) }
    var showRemoveSecurityDialog by remember { mutableStateOf(false) }

    if (showSecurityDialog) {
        AlertDialog(
            onDismissRequest = { showSecurityDialog = false },
            title = { Text("Require Authentication to View this list?") },
            text = { Text("This will require phone authentication to view this list") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSecurityDialog = false
                        biometric.authenticate(
                            title = "Add Authentication for ${customList.item.name}",
                            subtitle = "Enter Authentication to add",
                            negativeButtonText = "Never Mind",
                            onAuthenticationSucceeded = { addSecurityItem(customList.item.uuid) },
                            onAuthenticationFailed = { showSecurityDialog = false }
                        )
                    }
                ) { Text(stringResource(Res.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showSecurityDialog = false }) { Text(stringResource(Res.string.cancel)) }
            }
        )
    }

    if (showRemoveSecurityDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveSecurityDialog = false },
            title = { Text("Remove Authentication?") },
            text = { Text("This will remove the phone authentication to view this list") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveSecurityDialog = false
                        biometric.authenticate(
                            title = "Remove Authentication for ${customList.item.name}",
                            subtitle = "Enter Authentication to remove",
                            negativeButtonText = "Never Mind",
                            onAuthenticationSucceeded = { removeSecurityItem(customList.item.uuid) },
                            onAuthenticationFailed = { showRemoveSecurityDialog = false }
                        )
                    }
                ) { Text(stringResource(Res.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveSecurityDialog = false }) { Text(stringResource(Res.string.cancel)) }
            }
        )
    }

    var name by remember { mutableStateOf(customList.item.name) }
    var description by remember { mutableStateOf(customList.item.description) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Stale drafts (e.g. kept by the ViewModel across a config change) must not reappear.
    LaunchedEffect(Unit) { onClearDrafts() }

    // Only a draft requested from this sheet may touch the field; the snapshot is taken at request time
    // so an error restores the text even if Loading was conflated away.
    var draftRequested by remember { mutableStateOf(false) }
    var predraftDescription by remember { mutableStateOf<String?>(null) }
    val requestDraft = {
        draftRequested = true
        predraftDescription = description
        onDraftDescription()
    }

    // Generate once the sheet has finished opening, so the streaming text is seen from the start.
    var autoDrafted by remember { mutableStateOf(false) }
    LaunchedEffect(sheetState.currentValue) {
        if (autoDraftDescription && !autoDrafted && sheetState.currentValue == SheetValue.Expanded) {
            autoDrafted = true
            requestDraft()
        }
    }

    // While streaming the field follows the text; after Done it is a plain editable value.
    // On failure the pre-draft text comes back, so no truncated text is left to save.
    LaunchedEffect(descriptionDraft) {
        if (!draftRequested) return@LaunchedEffect
        when (descriptionDraft) {
            AiTextState.Loading -> Unit
            is AiTextState.Streaming -> description = descriptionDraft.text
            is AiTextState.Done -> {
                description = descriptionDraft.text
                predraftDescription = null
            }

            is AiTextState.Error -> {
                predraftDescription?.let { description = it }
                predraftDescription = null
            }

            AiTextState.Idle -> predraftDescription = null
        }
    }
    val descriptionGenerating = descriptionDraft is AiTextState.Loading || descriptionDraft is AiTextState.Streaming
    val namesGenerating = nameSuggestions is AiTextState.Loading || nameSuggestions is AiTextState.Streaming
    // Generations run one at a time, so neither spark starts while the other is working
    val anyGenerating = namesGenerating || descriptionGenerating
    val suggestedNames = (nameSuggestions as? AiTextState.Done)?.text?.lines()?.filter { it.isNotBlank() }.orEmpty()

    ModalBottomSheet(
        onDismissRequest = {
            onClearDrafts()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("Edit list", style = MaterialTheme.typography.titleLarge)

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Card(onClick = onChangeCover) {
                    ImageLoaderChoice(
                        imageUrl = coverUrl,
                        name = customList.item.name,
                        placeHolder = { painterLogo() },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(64.dp)
                            .aspectRatio(2f / 3f)
                    )
                }
                TextButton(onClick = onChangeCover) { Text("Change cover") }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                trailingIcon = if (suggestAvailable) {
                    {
                        IconButton(onClick = onSuggestNames, enabled = !anyGenerating) {
                            val suggestNamesLabel = stringResource(Res.string.ai_suggest_names)
                            Spark(
                                spinning = namesGenerating,
                                modifier = Modifier.semantics { contentDescription = suggestNamesLabel }
                            )
                        }
                    }
                } else null,
                isError = nameSuggestions is AiTextState.Error,
                supportingText = if (nameSuggestions is AiTextState.Error) {
                    { Text(stringResource(Res.string.ai_error)) }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedVisibility(
                visible = suggestedNames.isNotEmpty(),
                enter = expandVertically(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestedNames.forEachIndexed { index, suggestion ->
                        key(suggestion) {
                            NameSuggestionChip(
                                name = suggestion,
                                selected = name == suggestion,
                                index = index,
                                onClick = { name = suggestion },
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                readOnly = descriptionGenerating,
                // The sheet's color behind the label stands in for the outline's cutout, so the
                // flowing border doesn't run through the floating label
                label = { Text("Description", Modifier.background(MaterialTheme.colorScheme.surface)) },
                colors = generatingOutlineColors(descriptionGenerating),
                placeholder = {
                    AnimatedVisibility(
                        visible = !descriptionGenerating,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        Text(
                            if (suggestAvailable) stringResource(Res.string.ai_write_description)
                            else "Add a description"
                        )
                    }
                },
                isError = descriptionDraft is AiTextState.Error,
                supportingText = if (descriptionDraft is AiTextState.Error) {
                    { Text(stringResource(Res.string.ai_error)) }
                } else null,
                minLines = 2,
                trailingIcon = if (suggestAvailable) {
                    {
                        IconButton(onClick = requestDraft, enabled = !anyGenerating) {
                            val writeLabel = stringResource(Res.string.ai_write_description)
                            Spark(
                                spinning = descriptionGenerating,
                                modifier = Modifier.semantics { contentDescription = writeLabel }
                            )
                        }
                    }
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .generatingBorder(
                        descriptionGenerating,
                        OutlinedTextFieldDefaults.shape,
                        // The field sits below the top half of its floating label
                        topInset = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() / 2 },
                    )
            )

            if (features.biometrics) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Require biometrics", modifier = Modifier.weight(1f))
                    Switch(
                        checked = customList.item.useBiometric,
                        onCheckedChange = {
                            if (it) showSecurityDialog = true
                            else showRemoveSecurityDialog = true
                        }
                    )
                }
            }

            Button(
                onClick = {
                    onSave(name.trim(), description.trim())
                    onClearDrafts()
                },
                enabled = name.isNotBlank() && !descriptionGenerating &&
                        (name.trim() != customList.item.name || description.trim() != customList.item.description),
                modifier = Modifier.align(Alignment.End)
            ) { Text("Save") }
        }
    }
}

/** Pops in with a spring, 70 ms after the chip before it. */
@Composable
private fun NameSuggestionChip(
    name: String,
    selected: Boolean,
    index: Int,
    onClick: () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    var revealed by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) delay(70L * index)
        revealed = true
    }
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    )
    AnimatedVisibility(
        visible = revealed,
        enter = if (reducedMotion) fadeIn() else scaleIn(spring(dampingRatio = 0.6f)) + fadeIn(),
    ) {
        SuggestionChip(
            onClick = onClick,
            label = { Text(name) },
            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = container),
        )
    }
}
