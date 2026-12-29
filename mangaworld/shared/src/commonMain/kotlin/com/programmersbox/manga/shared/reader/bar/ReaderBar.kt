package com.programmersbox.manga.shared.reader.bar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowCircleLeft
import androidx.compose.material.icons.filled.ArrowCircleRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.mangasettings.ReaderBarAlign
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.datastore.mangasettings.ReaderBarShape
import com.programmersbox.datastore.mangasettings.ReaderBarStyle
import com.programmersbox.manga.shared.reader.FloatingNavigationBar
import com.programmersbox.manga.shared.reader.PageIndicator
import com.programmersbox.manga.shared.reader.translate.Lemon
import com.programmersbox.manga.shared.reader.translate.OnLemon
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_BUTTON_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_LABEL
import com.programmersbox.kmpuiviews.presentation.components.translate.TranslateAnchor
import com.programmersbox.manga.shared.reader.translate.TranslateIconButton
import com.programmersbox.kmpuiviews.presentation.components.translate.onHold
import com.programmersbox.mangasettings.isSeparator

data class ReaderBarState(
    val chapterNumber: String,
    val chapterCount: String,
    val currentPage: Int,
    val pages: Int,
    val previousEnabled: Boolean,
    val nextEnabled: Boolean,
    /** Null hides Translate. */
    val translateOn: Boolean?,
    val translateLabel: String? = null,
    /** Null hides Compare. */
    val compareOn: Boolean? = null,
    /** Null hides Bubbles. */
    val bubblePanelOpen: Boolean? = null,
    val isBookmarked: Boolean = false,
    val allowBookmark: Boolean = true,
    val editPageSupported: Boolean = false,
)

class ReaderBarActions(
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onChapters: () -> Unit = {},
    val onPages: () -> Unit = {},
    val onTranslate: () -> Unit = {},
    val onTranslateOptions: () -> Unit = {},
    val translateOptions: @Composable () -> Unit = {},
    val onBookmark: (Boolean) -> Unit = {},
    val onSettings: () -> Unit = {},
    val onEditPage: () -> Unit = {},
    val onCompare: () -> Unit = {},
    val onBubbles: () -> Unit = {},
    val onReload: () -> Unit = {},
    val onDictionary: () -> Unit = {},
    val onExit: () -> Unit = {},
)

object ReaderBarTags {
    fun item(i: ReaderBarItem, index: Int) = "reader_bar_${i.name}_$index"
    const val More = "reader_bar_more"
    const val Surface = "reader_bar_surface"
}

/** What a bar item looks like and does, shared by the Bar, Toolbar and More-menu renderings. */
private class ItemSpec(
    val label: String,
    val icon: @Composable () -> Unit,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val selected: Boolean = false,
    /** The icon is text wider than a normal icon (chapter count, page number, 文A). */
    val textIcon: Boolean = false,
    val translate: Boolean = false,
    /** What a screen reader says; the old Translate wording keeps its on/off state. */
    val description: String = label,
    /** The visible label under the icon. */
    val shownLabel: String = label,
)

internal fun ReaderBarItem.displayName() = when (this) {
    ReaderBarItem.PageGrid -> "Page grid"
    ReaderBarItem.EditPage -> "Edit page"
    else -> name
}

private fun ReaderBarItem.applies(state: ReaderBarState) = when (this) {
    ReaderBarItem.Translate -> state.translateOn != null
    ReaderBarItem.Compare -> state.compareOn != null
    ReaderBarItem.Bubbles -> state.bubblePanelOpen != null
    ReaderBarItem.Bookmark -> state.allowBookmark
    ReaderBarItem.EditPage -> state.editPageSupported
    else -> true
}

@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
private fun specFor(item: ReaderBarItem, state: ReaderBarState, actions: ReaderBarActions): ItemSpec {
    val label = item.displayName()
    fun icon(vector: androidx.compose.ui.graphics.vector.ImageVector): @Composable () -> Unit = { Icon(vector, null) }
    return when (item) {
        ReaderBarItem.Previous -> ItemSpec(label, icon(Icons.Default.ArrowCircleLeft), actions.onPrevious, state.previousEnabled)
        ReaderBarItem.Next -> ItemSpec(label, icon(Icons.Default.ArrowCircleRight), actions.onNext, state.nextEnabled)
        ReaderBarItem.Chapters -> ItemSpec(
            label, { Text("#${state.chapterNumber}/${state.chapterCount}") }, actions.onChapters, textIcon = true,
        )

        ReaderBarItem.Pages -> ItemSpec(
            label, { PageIndicator(currentPage = state.currentPage + 1, pageCount = state.pages) }, actions.onPages, textIcon = true,
        )

        ReaderBarItem.Translate -> {
            val on = state.translateOn == true
            ItemSpec(
                label,
                { Text(state.translateLabel ?: TRANSLATE_LABEL, fontWeight = if (on) FontWeight.Bold else null) },
                actions.onTranslate, selected = on, textIcon = true, translate = true,
                description = if (on) "Turn off page translation" else "Translate page",
                shownLabel = if (on) "On" else "Translate",
            )
        }

        ReaderBarItem.Bookmark -> ItemSpec(
            label,
            icon(if (state.isBookmarked) Icons.Default.Bookmark else Icons.Outlined.BookmarkBorder),
            { actions.onBookmark(!state.isBookmarked) },
        )

        ReaderBarItem.PageGrid -> ItemSpec(label, icon(Icons.Default.GridOn), actions.onPages)
        ReaderBarItem.Settings -> ItemSpec(label, icon(Icons.Default.Settings), actions.onSettings)
        ReaderBarItem.EditPage -> ItemSpec(label, icon(Icons.Default.Edit), actions.onEditPage)
        ReaderBarItem.Compare -> ItemSpec(label, icon(Icons.Default.Compare), actions.onCompare, selected = state.compareOn == true)
        ReaderBarItem.Bubbles -> ItemSpec(label, icon(Icons.Default.ChatBubbleOutline), actions.onBubbles, selected = state.bubblePanelOpen == true)
        ReaderBarItem.Reload -> ItemSpec(label, icon(Icons.Default.Refresh), actions.onReload)
        ReaderBarItem.Dictionary -> ItemSpec(label, icon(Icons.Default.MenuBook), actions.onDictionary)
        ReaderBarItem.Exit -> ItemSpec(label, icon(Icons.Default.Home), actions.onExit)
        ReaderBarItem.Gap, ReaderBarItem.Divider -> error("separators have no spec")
    }
}

/** One placed thing on the bar: a layout item (with its index in `layout.items`, so tags stay stable) or ⋯. */
private sealed interface Slot {
    data class Entry(val index: Int, val item: ReaderBarItem) : Slot
    data object More : Slot

    /** The editor's drop slot: an empty space where a dragged item will land. */
    data object Opening : Slot
}

private val ItemWidth = 58.dp
private const val ItemSpacing = 8
private const val BarPadding = 16
private val IslandSpacing = 8.dp

/** [dividerWidth]: what a Divider takes, so an editor's wider grab area doesn't squeeze the island's items. */
private fun islandWidth(slots: List<Slot>, dividerWidth: Dp): Dp {
    val content = slots.sumOf { slot ->
        (if (slot is Slot.Entry && slot.item == ReaderBarItem.Divider) dividerWidth else ItemWidth).value.toDouble()
    }
    return content.dp + (ItemSpacing * (slots.size - 1).coerceAtLeast(0) + BarPadding).dp
}

/** The corners each bar surface uses; callers clip blur to the same shape. */
@Composable
fun ReaderBarShape.toShape(): Shape = when (this) {
    ReaderBarShape.PillShape -> MaterialTheme.shapes.extraLarge
    ReaderBarShape.Soft -> MaterialTheme.shapes.large
    ReaderBarShape.Square -> MaterialTheme.shapes.small
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderBar(
    layout: ReaderBarLayout,
    state: ReaderBarState,
    actions: ReaderBarActions,
    showBlur: Boolean,
    isAmoledMode: Boolean,
    modifier: Modifier = Modifier,
    /** Blur, applied per surface (each island in Split). */
    surfaceModifier: Modifier = Modifier,
    itemModifier: @Composable (index: Int, item: ReaderBarItem) -> Modifier = { _, _ -> Modifier },
    /** Editor only: an empty slot opens before the item at this index in `layout.items` (`items.size` is the end). */
    openSlotAt: Int? = null,
    /** Applied to the open slot. */
    slotModifier: Modifier = Modifier,
    /** How wide a Divider sits on the bar; the editor widens it into a grab area. */
    dividerWidth: Dp = 1.dp,
) {
    val moreItems = layout.more.filter { !it.isSeparator && it.applies(state) }
    val slots = buildList {
        layout.items.forEachIndexed { index, item ->
            if (index == openSlotAt) add(Slot.Opening)
            if (item.isSeparator || item.applies(state)) add(Slot.Entry(index, item))
        }
        if (openSlotAt != null && openSlotAt >= layout.items.size) add(Slot.Opening)
        if (!layout.moreMenuOff && moreItems.isNotEmpty()) add(Slot.More)
    }
    // Nothing to tap draws nothing, unless the editor is opening a slot (a drop onto an empty bar).
    if (openSlotAt == null && slots.none { it is Slot.More || (it is Slot.Entry && !it.item.isSeparator) }) return

    val shape = layout.shape.toShape()
    val height = if (layout.compact) 64.dp else 80.dp
    val containerColor = when {
        showBlur -> Color.Transparent
        isAmoledMode -> MaterialTheme.colorScheme.surface
        else -> NavigationBarDefaults.containerColor
    }
    val contentColor = MaterialTheme.colorScheme.contentColorFor(containerColor)
        .takeOrElse { MaterialTheme.colorScheme.onSurface }

    var menuOpen by remember { mutableStateOf(false) }
    val content = BarContent(
        menuOpen = menuOpen,
        onMenuOpenChange = { menuOpen = it },
        state = state,
        actions = actions,
        moreItems = moreItems,
        hideLabels = layout.hideLabels,
        contentColor = contentColor,
        itemModifier = itemModifier,
        slotModifier = slotModifier,
        dividerWidth = dividerWidth,
    )

    LookaheadScope {
        val scope = this
        Box(modifier.animateContentSize()) {
            when (layout.style) {
                ReaderBarStyle.Bar -> FloatingNavigationBar(
                    modifier = surfaceModifier.testTag(ReaderBarTags.Surface),
                    shape = shape,
                    containerColor = containerColor,
                    contentColor = contentColor,
                    height = height,
                ) { slots.forEach { content.BarSlot(this, scope, it) } }

                ReaderBarStyle.Split -> {
                    val gap = slots.indexOfFirst { it is Slot.Entry && it.item == ReaderBarItem.Gap }
                    val left = if (gap < 0) slots else slots.subList(0, gap)
                    val right = if (gap < 0) emptyList() else slots.subList(gap + 1, slots.size)
                    // Keyed by side, so each island keeps its own state when the other comes or goes.
                    val islands = listOf("left" to left, "right" to right).filter { it.second.isNotEmpty() }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = when {
                            islands.size > 1 -> Arrangement.SpaceBetween
                            layout.align == ReaderBarAlign.Start -> Arrangement.Start
                            layout.align == ReaderBarAlign.End -> Arrangement.End
                            else -> Arrangement.Center
                        },
                    ) {
                        islands.forEachIndexed { i, (side, island) -> key(side) {
                            if (i > 0) Spacer(Modifier.width(IslandSpacing))
                            // The drop slot's share grows in with the slot itself, so the island doesn't jump wide
                            // while the slot is still opening; it goes at once when the slot closes.
                            val placed = island.filterNot { it is Slot.Opening }
                            val opening = island.size != placed.size
                            val slotShare = remember { Animatable(0f) }
                            LaunchedEffect(opening) {
                                if (opening) {
                                    slotShare.animateTo(ItemWidth.value + if (placed.isEmpty()) 0 else ItemSpacing)
                                } else {
                                    slotShare.snapTo(0f)
                                }
                            }
                            // Weighted by its natural width, so on a narrow screen both islands shrink alike. A closing
                            // slot's share drops at once, before the snap below has run.
                            val natural = islandWidth(placed, dividerWidth) + (if (opening) slotShare.value else 0f).dp
                            FloatingNavigationBar(
                                modifier = surfaceModifier
                                    .weight(natural.value, fill = false)
                                    .width(natural)
                                    .testTag(ReaderBarTags.Surface),
                                shape = shape,
                                containerColor = containerColor,
                                contentColor = contentColor,
                                height = height,
                                fillWidth = false,
                            ) { island.forEach { content.BarSlot(this, scope, it) } }
                        } }
                    }
                }

                ReaderBarStyle.Toolbar -> Box(
                    Modifier.fillMaxWidth(),
                    contentAlignment = when (layout.align) {
                        ReaderBarAlign.Center -> Alignment.Center
                        ReaderBarAlign.Start -> Alignment.CenterStart
                        ReaderBarAlign.End -> Alignment.CenterEnd
                    },
                ) {
                    HorizontalFloatingToolbar(
                        expanded = true,
                        modifier = surfaceModifier.height(height).testTag(ReaderBarTags.Surface),
                        shape = shape,
                        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                            toolbarContainerColor = if (showBlur) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ) { slots.forEach { content.ToolbarSlot(this, scope, it) } }
                }
            }
        }
    }
}

private class BarContent(
    val menuOpen: Boolean,
    val onMenuOpenChange: (Boolean) -> Unit,
    val state: ReaderBarState,
    val actions: ReaderBarActions,
    val moreItems: List<ReaderBarItem>,
    val hideLabels: Boolean,
    val contentColor: Color,
    val itemModifier: @Composable (index: Int, item: ReaderBarItem) -> Modifier,
    val slotModifier: Modifier,
    val dividerWidth: Dp,
) {
    /** Translate in More: ⋯ carries the translate options popover, as 文A does on the bar. */
    private val translateInMore = ReaderBarItem.Translate in moreItems

    /** Sits next to ⋯ in its box, so the menu and the translate options popover anchor on ⋯. */
    @Composable
    private fun MoreAnchor() {
        MoreMenu()
        if (translateInMore) actions.translateOptions()
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    fun BarSlot(row: RowScope, scope: LookaheadScope, slot: Slot) = with(row) {
        when {
            slot is Slot.Entry && slot.item == ReaderBarItem.Gap -> Spacer(Modifier.weight(1f).then(itemModifier(slot.index, slot.item)))
            // The line sits centred in a box [dividerWidth] wide (wider in the editor, as a hit area).
            slot is Slot.Entry && slot.item == ReaderBarItem.Divider -> Box(
                Modifier.animateBounds(scope).fillMaxHeight().width(dividerWidth).then(itemModifier(slot.index, slot.item)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(1.dp).fillMaxHeight(0.4f).background(MaterialTheme.colorScheme.outlineVariant))
            }

            slot is Slot.Opening -> {
                // Grows in from nothing, so the neighbours slide aside.
                var open by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { open = true }
                val weight by animateFloatAsState(if (open) 1f else 0.001f)
                Spacer(Modifier.weight(weight).then(slotModifier))
            }

            slot is Slot.Entry -> BarItem(
                spec = specFor(slot.item, state, actions),
                modifier = Modifier
                    .animateBounds(scope)
                    .then(itemModifier(slot.index, slot.item))
                    .testTag(ReaderBarTags.item(slot.item, slot.index)),
            )

            else -> BarItem(
                spec = ItemSpec("More", { Icon(Icons.Default.MoreVert, null) }, { onMenuOpenChange(true) }),
                modifier = Modifier.animateBounds(scope).testTag(ReaderBarTags.More),
                anchor = { MoreAnchor() },
            )
        }
    }

    @Composable
    private fun RowScope.BarItem(spec: ItemSpec, modifier: Modifier, anchor: @Composable () -> Unit = {}) {
        val colors = if (spec.translate) {
            NavigationBarItemDefaults.colors(
                selectedIconColor = OnLemon,
                selectedTextColor = contentColor,
                indicatorColor = Lemon,
                unselectedIconColor = contentColor,
                unselectedTextColor = contentColor,
            )
        } else {
            NavigationBarItemDefaults.colors(unselectedIconColor = contentColor, unselectedTextColor = contentColor)
        }
        NavigationBarItem(
            selected = spec.selected,
            onClick = spec.onClick,
            enabled = spec.enabled,
            icon = {
                val icon: @Composable () -> Unit = {
                    Box { spec.icon(); anchor() }
                }
                if (spec.translate) {
                    TranslateAnchor(popover = actions.translateOptions) {
                        Box(Modifier.testTag(TRANSLATE_BUTTON_TAG)) { icon() }
                    }
                } else icon()
            },
            label = {
                AnimatedVisibility(visible = !hideLabels) {
                    Text(spec.shownLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            colors = colors,
            modifier = modifier
                .then(if (spec.translate) Modifier.onHold(actions.onTranslateOptions) else Modifier)
                .semantics { contentDescription = spec.description },
        )
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    fun ToolbarSlot(row: RowScope, scope: LookaheadScope, slot: Slot) = with(row) {
        when {
            slot is Slot.Entry && slot.item == ReaderBarItem.Gap ->
                Spacer(Modifier.animateBounds(scope).width(20.dp).then(itemModifier(slot.index, slot.item)))

            slot is Slot.Entry && slot.item == ReaderBarItem.Divider -> Box(
                Modifier.animateBounds(scope).width(dividerWidth).then(itemModifier(slot.index, slot.item)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(1.dp).height(24.dp).background(MaterialTheme.colorScheme.outlineVariant))
            }

            slot is Slot.Opening -> {
                var open by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { open = true }
                val width by animateDpAsState(if (open) ItemWidth else 0.dp)
                Spacer(Modifier.width(width).then(slotModifier))
            }

            slot is Slot.Entry -> ToolbarItem(
                specFor(slot.item, state, actions),
                Modifier.weight(1f, fill = false).animateBounds(scope).then(itemModifier(slot.index, slot.item))
                    .testTag(ReaderBarTags.item(slot.item, slot.index)),
            )

            else -> ToolbarItem(
                ItemSpec("More", { Icon(Icons.Default.MoreVert, null) }, { onMenuOpenChange(true) }),
                Modifier.weight(1f, fill = false).animateBounds(scope).testTag(ReaderBarTags.More),
                anchor = { MoreAnchor() },
            )
        }
    }

    /**
     * The button with its label under it (icon-only with [hideLabels]); ~60dp wide, ~52dp without a label,
     * narrower when the row's weight leaves less (a full bar on a phone).
     */
    @Composable
    private fun ToolbarItem(spec: ItemSpec, modifier: Modifier, anchor: @Composable () -> Unit = {}) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = modifier
                .semantics(mergeDescendants = true) {}
                .widthIn(min = if (hideLabels) 52.dp else 60.dp),
        ) {
            Box { ToolbarButton(spec); anchor() }
            AnimatedVisibility(visible = !hideLabels) {
                Text(
                    spec.shownLabel,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    @Composable
    private fun ToolbarButton(spec: ItemSpec) {
        when {
            spec.translate -> TranslateAnchor(popover = actions.translateOptions) {
                TranslateIconButton(
                    on = spec.selected,
                    onClick = spec.onClick,
                    label = state.translateLabel,
                    onHold = actions.onTranslateOptions,
                )
            }

            spec.textIcon -> TextButton(
                onClick = spec.onClick,
                enabled = spec.enabled,
                modifier = Modifier.semantics { contentDescription = spec.label },
            ) { spec.icon() }

            else -> IconToggleButton(
                checked = spec.selected,
                onCheckedChange = { spec.onClick() },
                enabled = spec.enabled,
                modifier = Modifier.semantics { contentDescription = spec.label },
            ) { spec.icon() }
        }
    }

    @Composable
    private fun MoreMenu() {
        DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpenChange(false) }) {
            moreItems.forEach { item ->
                val spec = specFor(item, state, actions)
                DropdownMenuItem(
                    text = { Text(spec.label) },
                    modifier = Modifier.semantics { contentDescription = spec.description },
                    leadingIcon = if (spec.textIcon) null else spec.icon,
                    enabled = spec.enabled,
                    onClick = {
                        onMenuOpenChange(false)
                        spec.onClick()
                    },
                )
                if (spec.translate) {
                    DropdownMenuItem(
                        text = { Text("Translation options") },
                        onClick = {
                            onMenuOpenChange(false)
                            actions.onTranslateOptions()
                        },
                    )
                }
            }
        }
    }
}
