package com.programmersbox.manga.shared.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowCircleLeft
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowCircleRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.manga.shared.reader.translate.Lemon
import com.programmersbox.manga.shared.reader.translate.OnLemon
import com.programmersbox.manga.shared.reader.translate.TRANSLATE_BUTTON_TAG
import com.programmersbox.manga.shared.reader.translate.TRANSLATE_LABEL
import com.programmersbox.manga.shared.reader.translate.TranslateAnchor
import com.programmersbox.manga.shared.reader.translate.TranslateIconButton
import com.programmersbox.manga.shared.reader.translate.onHold
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.programmersbox.datastore.mangasettings.ReaderBarItem

@OptIn(ExperimentalMaterial3Api::class)
@ExperimentalAnimationApi
@Composable
fun ReaderTopBar(
    currentChapter: String,
    onSettingsClick: () -> Unit,
    showBlur: Boolean,
    modifier: Modifier = Modifier,
    isBookmarked: Boolean,
    onBookmarkClick: (Boolean) -> Unit = {},
    allowBookmark: Boolean = true,
    onRefreshClick: () -> Unit = {},
    onAddToDictionaryClick: () -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    onEditPageClick: (() -> Unit)? = null,
    /** Desktop: null hides 文A, else whether translation is on. */
    translateOn: Boolean? = null,
    onTranslateClick: () -> Unit = {},
    /** The title's own target code (e.g. "ES") in place of 文A, or null. */
    translateLabel: String? = null,
    /** Hold 文A (desktop also its ▾): open the options popover. */
    onTranslateOptions: () -> Unit = {},
    /** The options popover, placed next to 文A so it anchors there. */
    translateOptions: @Composable () -> Unit = {},
    /** Desktop: null hides Compare, else whether it is on. */
    compareOn: Boolean? = null,
    onCompareClick: () -> Unit = {},
    /** Desktop: null hides the Bubbles toggle, else whether the bubble panel is open. */
    bubblePanelOpen: Boolean? = null,
    onBubblePanelClick: () -> Unit = {},
    /** Actions the floating bar shows instead; skipped here. */
    hidden: Set<ReaderBarItem> = emptySet(),
) {
    TopAppBar(
        windowInsets = windowInsets,
        modifier = modifier,
        navigationIcon = { BackButton() },
        title = {
            Text(
                currentChapter,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.basicMarquee()
            )
        },
        actions = {
            if (allowBookmark && ReaderBarItem.Bookmark !in hidden) {
                BookmarkToggle(
                    isBookmarked = isBookmarked,
                    onBookmarkClick = onBookmarkClick,
                )
            }
            if (onEditPageClick != null && ReaderBarItem.EditPage !in hidden) {
                IconButton(
                    onClick = onEditPageClick,
                ) { Icon(Icons.Default.Edit, contentDescription = "Edit page") }
            }
            if (translateOn != null && ReaderBarItem.Translate !in hidden) {
                TranslateAnchor(popover = translateOptions) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TranslateIconButton(
                            on = translateOn,
                            onClick = onTranslateClick,
                            keyHint = "T",
                            label = translateLabel,
                            onHold = onTranslateOptions,
                        )
                        IconButton(
                            onClick = onTranslateOptions,
                            modifier = Modifier.width(24.dp),
                        ) { Icon(Icons.Default.ArrowDropDown, contentDescription = "Translation options (Shift+T)") }
                    }
                }
            }
            if (compareOn != null && ReaderBarItem.Compare !in hidden) {
                IconToggleButton(
                    checked = compareOn,
                    onCheckedChange = { onCompareClick() },
                ) { Icon(Icons.Default.Compare, contentDescription = "Compare original") }
            }
            if (bubblePanelOpen != null && ReaderBarItem.Bubbles !in hidden) {
                IconToggleButton(
                    checked = bubblePanelOpen,
                    onCheckedChange = { onBubblePanelClick() },
                ) { Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Bubbles") }
            }
            if (ReaderBarItem.Reload !in hidden) {
                IconButton(
                    onClick = onRefreshClick,
                ) { Icon(Icons.Default.Refresh, contentDescription = "Reload") }
            }
            if (ReaderBarItem.Dictionary !in hidden) {
                IconButton(
                    onClick = onAddToDictionaryClick,
                ) { Icon(Icons.Default.MenuBook, contentDescription = "Add to Dictionary") }
            }
            if (ReaderBarItem.Settings !in hidden) {
                IconButton(
                    onClick = onSettingsClick,
                ) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (showBlur) Color.Transparent else Color.Unspecified,
            actionIconContentColor = MaterialTheme.colorScheme.onSurface
        )
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BottomBar(
    vm: ReadViewModel,
    onPageSelectClick: () -> Unit,
    onSettingsClick: () -> Unit,
    chapterChange: (name: String, isNext: Boolean) -> Unit,
    onChapterShow: () -> Unit,
    showBlur: Boolean,
    isAmoledMode: Boolean,
    modifier: Modifier = Modifier,
) {
    BottomAppBar(
        modifier = modifier,
        windowInsets = WindowInsets(0.dp),
        containerColor = when {
            showBlur -> Color.Transparent
            isAmoledMode -> MaterialTheme.colorScheme.surface
            else -> BottomAppBarDefaults.containerColor
        }
    ) {
        val prevShown = vm.currentChapter < vm.chapterCount - 1
        val nextShown = vm.currentChapter > 0

        AnimatedVisibility(
            visible = prevShown && vm.chapterCount > 1,
            enter = expandHorizontally(expandFrom = Alignment.Start),
            exit = shrinkHorizontally(shrinkTowards = Alignment.Start)
        ) {
            PreviousButton(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .weight(
                        when {
                            prevShown && nextShown -> 8f / 3f
                            prevShown -> 4f
                            else -> 4f
                        }
                    ),
                previousChapter = { chapterChange(it, false) },
                vm = vm
            )
        }

        GoBackButton(
            modifier = Modifier
                .weight(
                    animateFloatAsState(
                        when {
                            prevShown && nextShown -> 8f / 3f
                            prevShown || nextShown -> 4f
                            else -> 8f
                        }, label = ""
                    ).value
                )
        )

        AnimatedVisibility(
            visible = nextShown && vm.chapterCount > 1,
            enter = expandHorizontally(),
            exit = shrinkHorizontally()
        ) {
            NextButton(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .weight(
                        when {
                            prevShown && nextShown -> 8f / 3f
                            nextShown -> 4f
                            else -> 4f
                        }
                    ),
                nextChapter = { chapterChange(it, true) },
                vm = vm
            )
        }
        //The three buttons above will equal 8f
        //So these two need to add up to 2f
        IconButton(
            onClick = onPageSelectClick,
            modifier = Modifier.weight(1f)
        ) { Icon(Icons.Default.GridOn, null) }

        IconButton(
            onClick = onChapterShow,
            modifier = Modifier.weight(1f)
        ) { Icon(Icons.Default.Numbers, null) }

        IconButton(
            onClick = onSettingsClick,
            modifier = Modifier.weight(1f)
        ) { Icon(Icons.Default.Settings, null) }
    }
}

@Composable
private fun GoBackButton(modifier: Modifier = Modifier) {
    val navController = LocalNavActions.current
    OutlinedButton(
        onClick = { navController.popBackStack() },
        modifier = modifier,
        border = BorderStroke(ButtonDefaults.outlinedButtonBorder(true).width, MaterialTheme.colorScheme.primary)
    ) { Text("Back", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
}

@Composable
private fun NextButton(
    vm: ReadViewModel,
    modifier: Modifier = Modifier,
    nextChapter: (String) -> Unit,
) {
    Button(
        onClick = { vm.loadNextChapter(nextChapter) },
        modifier = modifier
    ) { Text("Next") }
}

@Composable
private fun PreviousButton(
    vm: ReadViewModel,
    modifier: Modifier = Modifier,
    previousChapter: (String) -> Unit,
) {
    TextButton(
        onClick = { vm.loadPreviousChapter(previousChapter) },
        modifier = modifier
    ) { Text("Previous") }
}

@Composable
internal fun FloatingNavigationBar(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    containerColor: Color = NavigationBarDefaults.containerColor,
    contentColor: Color = MaterialTheme.colorScheme.contentColorFor(containerColor),
    tonalElevation: Dp = NavigationBarDefaults.Elevation,
    height: Dp = 80.dp,
    fillWidth: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        shape = shape,
        border = BorderStroke(
            width = 0.5.dp,
            brush = Brush.verticalGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                ),
            ),
        ),
        modifier = modifier,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .height(height)
                .selectableGroup(),
            content = content,
        )
    }
}
/**
 * Bookmark icon that fills top-down when set. Adding a bookmark by tap also pops the icon, bursts six
 * dots around it and plays a haptic; a state change from elsewhere (the bookmark flow loading) only fills.
 */
@Composable
internal fun BookmarkToggle(
    isBookmarked: Boolean,
    onBookmarkClick: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val pop = remember { Animatable(1f) }
    val burst = remember { Animatable(0f) }
    var bursting by remember { mutableStateOf(false) }
    val fill by animateFloatAsState(
        targetValue = if (isBookmarked) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
    )
    val primary = MaterialTheme.colorScheme.primary
    val bouncy = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy)

    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        if (bursting) {
            Canvas(
                Modifier
                    .matchParentSize()
                    .testTag("bookmarkBurst")
            ) {
                val t = burst.value
                val distance = 14.dp.toPx() * t
                BURST_DIRECTIONS.forEach { (x, y) ->
                    drawCircle(
                        color = primary,
                        radius = 1.5.dp.toPx(),
                        center = center + Offset(x * distance, y * distance),
                        alpha = 1f - t,
                    )
                }
            }
        }
        IconToggleButton(
            checked = isBookmarked,
            onCheckedChange = { checked ->
                onBookmarkClick(checked)
                if (checked) {
                    haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                    bursting = true
                    scope.launch {
                        pop.animateTo(1.35f, bouncy)
                        pop.animateTo(1f, bouncy)
                    }
                    scope.launch {
                        burst.snapTo(0f)
                        burst.animateTo(1f, tween(500))
                        bursting = false
                    }
                }
            },
            modifier = Modifier.graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }
        ) {
            Box {
                Icon(
                    imageVector = Icons.Outlined.BookmarkBorder,
                    contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark chapter",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = Icons.Filled.Bookmark,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.drawWithContent {
                        clipRect(bottom = size.height * fill) { this@drawWithContent.drawContent() }
                    }
                )
            }
        }
    }
}

private val BURST_DIRECTIONS = listOf(
    -1f to -.6f, 1f to -.6f, -1f to .4f, 1f to .4f, 0f to -1f, 0f to 1f,
)
