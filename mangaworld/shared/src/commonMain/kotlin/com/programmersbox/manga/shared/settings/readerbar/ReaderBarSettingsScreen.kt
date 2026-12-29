package com.programmersbox.manga.shared.settings.readerbar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowCircleLeft
import androidx.compose.material.icons.filled.ArrowCircleRight
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.navigation3.runtime.NavKey
import com.programmersbox.datastore.mangasettings.ReaderBarAlign
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.datastore.mangasettings.ReaderBarShape
import com.programmersbox.datastore.mangasettings.ReaderBarStyle
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.manga.shared.reader.bar.BarFullMessage
import com.programmersbox.manga.shared.reader.bar.BarFullMessageKey
import com.programmersbox.manga.shared.reader.bar.BarZone
import com.programmersbox.manga.shared.reader.bar.EditOutcome
import com.programmersbox.manga.shared.reader.bar.ReaderBar
import com.programmersbox.manga.shared.reader.bar.ReaderBarActions
import com.programmersbox.manga.shared.reader.bar.ReaderBarEditor
import com.programmersbox.manga.shared.reader.bar.ReaderBarState
import com.programmersbox.manga.shared.reader.bar.displayName
import com.programmersbox.manga.shared.reader.bar.readerBarPresets
import com.programmersbox.manga.shared.reader.platformBarDevices
import com.programmersbox.manga.shared.reader.rememberCurrentReaderBarDevice
import com.programmersbox.mangasettings.MangaNewSettingsHandling
import com.programmersbox.mangasettings.MaxBarItems
import com.programmersbox.mangasettings.ReaderBarDevice
import com.programmersbox.mangasettings.defaultReaderBarLayout
import com.programmersbox.mangasettings.isSeparator
import com.programmersbox.sharedcomponents.components.HideNavBarWhileOnScreen
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.koin.compose.koinInject
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object ReaderBarSettingsRoute : NavKey

object ReaderBarSettingsTags {
    const val Count = "rb_count"
    const val MoreSwitch = "rb_more_switch"
    const val Ghost = "rb_ghost"
    fun chip(i: ReaderBarItem) = "rb_chip_${i.name}"
    fun device(d: ReaderBarDevice) = "rb_device_${d.name}"
    fun preset(n: String) = "rb_preset_$n"
}

@Composable
fun ReaderBarSettings(mangaSettingsHandling: MangaNewSettingsHandling) {
    HideNavBarWhileOnScreen()
    val notifier = koinInject<InAppNotifier>()
    // Edit page, Compare and Bubbles only exist in the desktop reader.
    val desktop = ReaderBarDevice.Desktop in platformBarDevices
    ReaderBarSettingsHost(
        mangaSettingsHandling = mangaSettingsHandling,
        devices = platformBarDevices,
        startDevice = rememberCurrentReaderBarDevice(),
        editPageSupported = desktop,
        translateToolsSupported = desktop,
        onMessage = { notifier.info(it, key = BarFullMessageKey) },
    )
}

/** Loads and saves the layout of the picked device. Edits run as transforms on the stored value, so quick edits all land. */
@Composable
internal fun ReaderBarSettingsHost(
    mangaSettingsHandling: MangaNewSettingsHandling,
    devices: List<ReaderBarDevice>,
    startDevice: ReaderBarDevice,
    editPageSupported: Boolean,
    translateToolsSupported: Boolean,
    onMessage: (String) -> Unit,
    translateSupported: Boolean = platformFeatures.translation,
) {
    // The default layout holds Translate on every platform, so it is taken out where the reader can't translate.
    fun ReaderBarLayout.shown() = if (translateSupported) this else copy(
        items = items - ReaderBarItem.Translate,
        more = more - ReaderBarItem.Translate,
    )

    var device by rememberSaveable { mutableStateOf(startDevice) }
    val stored by remember(mangaSettingsHandling, device) {
        val d = device
        mangaSettingsHandling.readerBarLayout(d).map { d to it }
    }.collectAsState(initial = null)
    val hidePages by remember(mangaSettingsHandling) {
        mangaSettingsHandling.preferences.data.map { it.hidePageNumberInBar }
    }.collectAsState(initial = false)

    // Until the picked device's layout loads, the editor waits rather than show the last device's layout.
    val layout = stored?.takeIf { it.first == device }?.second?.shown()
    ReaderBarSettingsContent(
        device = device,
        devices = devices,
        layout = layout,
        onDeviceChange = { device = it },
        onEdit = { edit ->
            val editDevice = device
            var outcome: EditOutcome? = null
            mangaSettingsHandling.updateReaderBarLayout(editDevice) { current -> edit(current.shown()).also { outcome = it }.layout }
            checkNotNull(outcome)
        },
        onMessage = onMessage,
        editPageSupported = editPageSupported,
        translateToolsSupported = translateToolsSupported,
        hidePages = hidePages,
    )
}

/** Sample reader state for the preview. Every placed item shows, even one this platform's reader hides, so it keeps its slot. */
private val PreviewState = ReaderBarState(
    chapterNumber = "12",
    chapterCount = "40",
    currentPage = 3,
    pages = 22,
    previousEnabled = true,
    nextEnabled = true,
    translateOn = false,
    compareOn = false,
    bubblePanelOpen = false,
    allowBookmark = true,
    editPageSupported = true,
)

/**
 * The editor screen. The top bar and device picker stay put while [layout] is null (the picked device's
 * layout still loading); only the editor below them waits.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderBarSettingsContent(
    device: ReaderBarDevice,
    devices: List<ReaderBarDevice>,
    layout: ReaderBarLayout?,
    onDeviceChange: (ReaderBarDevice) -> Unit,
    /** Applies an edit to the current stored layout and returns its outcome. */
    onEdit: suspend ((ReaderBarLayout) -> EditOutcome) -> EditOutcome,
    onMessage: (String) -> Unit,
    editPageSupported: Boolean,
    translateToolsSupported: Boolean,
    hidePages: Boolean,
    /** What covers the list's bottom (the system nav bar); a drag scrolls from just above it. */
    bottomInsets: WindowInsets = WindowInsets.navigationBars,
) {
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    // The list scrolls under the top bar, so its visible part starts at the top bar's bottom edge.
    var viewportTop by remember { mutableFloatStateOf(0f) }
    SettingsScaffold(
        title = "Reader bar",
        verticalArrangement = Arrangement.spacedBy(12.dp),
        scrollState = scrollState,
        topBar = {
            TopAppBar(
                modifier = Modifier.onGloballyPositioned { viewportTop = it.boundsInRoot().bottom },
                title = { Text("Reader bar") },
                navigationIcon = { BackButton() },
                actions = {
                    TextButton(
                        onClick = { scope.launch { onEdit { EditOutcome(defaultReaderBarLayout(device, hidePages)) } } },
                        enabled = layout != null,
                    ) { Text("Reset") }
                },
                scrollBehavior = it,
            )
        },
    ) {
        DevicePicker(
            device = device,
            devices = devices,
            onDeviceChange = onDeviceChange,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )
        if (layout != null) {
            ReaderBarEditorBody(
                layout = layout,
                device = device,
                onEdit = onEdit,
                onMessage = onMessage,
                editPageSupported = editPageSupported,
                translateToolsSupported = translateToolsSupported,
                hidePages = hidePages,
                scrollState = scrollState,
                viewportTop = { viewportTop },
                bottomInsets = bottomInsets,
            )
        }
    }
}

/** Everything under the device picker: the preview bar, More, Available, Look and presets. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun ReaderBarEditorBody(
    layout: ReaderBarLayout,
    device: ReaderBarDevice,
    onEdit: suspend ((ReaderBarLayout) -> EditOutcome) -> EditOutcome,
    onMessage: (String) -> Unit,
    editPageSupported: Boolean,
    translateToolsSupported: Boolean,
    hidePages: Boolean,
    /** The settings list's scroll, which a drag near its top or bottom edge moves. */
    scrollState: ScrollState,
    /** Root y where the list's visible part starts (under the top bar). */
    viewportTop: () -> Float,
    /** What covers the list's bottom (the system nav bar), so the bottom scroll zone sits just above it. */
    bottomInsets: WindowInsets,
) {
    val scope = rememberCoroutineScope()
    val shake = remember { Animatable(0f) }

    fun shakeBar() {
        scope.launch {
            shake.animateTo(0f, keyframes {
                durationMillis = 360
                -14f at 60
                12f at 130
                -8f at 200
                5f at 270
                -2f at 320
            })
        }
    }

    // A drag's gesture outlives recompositions, so drop reads these through state, never a stale capture.
    val currentLayout by rememberUpdatedState(layout)
    val currentOnEdit by rememberUpdatedState(onEdit)
    val currentOnMessage by rememberUpdatedState(onMessage)

    fun refuse() {
        shakeBar()
        currentOnMessage(BarFullMessage)
    }

    /** [added] names the item in the "went to More" message. */
    fun edit(added: ReaderBarItem? = null, block: (ReaderBarLayout) -> EditOutcome) {
        scope.launch {
            val outcome = onEdit(block)
            when {
                outcome.full -> refuse()
                outcome.overflowedToMore && added != null -> onMessage("Bar is full, ${added.displayName()} went to More")
            }
        }
    }

    fun set(block: (ReaderBarLayout) -> ReaderBarLayout) = edit { EditOutcome(block(it)) }

    /**
     * Edits [item], shown at [shownIndex] in [zone], where it sits in the stored layout now: the shown layout can lag
     * behind it. Nothing happens once the item is gone.
     */
    fun editItem(zone: BarZone, item: ReaderBarItem, shownIndex: Int, block: (ReaderBarLayout, Int) -> EditOutcome) =
        edit { current ->
            val list = if (zone == BarZone.Bar) current.items else current.more
            list.currentIndexOf(item, shownIndex)?.let { block(current, it) } ?: EditOutcome(current)
        }

    fun action(label: String, block: () -> Unit) = CustomAccessibilityAction(label) { block(); true }

    val drag = remember { BarDragState() }
    val settle = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val ghostAlpha = remember { Animatable(1f) }
    var settling by remember { mutableStateOf(false) }

    /** The ghost while it fades into the real item, after the drag state has cleared. */
    var landing by remember { mutableStateOf<Hover?>(null) }
    val haptics = LocalHapticFeedback.current
    val pickUp = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    SideEffect {
        drag.setCount(DragZone.Bar, layout.items.size)
        drag.setCount(DragZone.More, if (layout.moreMenuOff) 0 else layout.more.size)
    }
    val hover by remember {
        derivedStateOf {
            val source = drag.dragging ?: return@derivedStateOf null
            val layout = currentLayout
            val target = drag.dropTarget(source)
            val outcome = dropOutcome(layout, source, target.zone, target.index)
            val removing = isRemoval(source, target.zone)
            val opens = !removing && !outcome.full && outcome.layout != layout
            val slot = target.zone?.takeIf { opens }?.let { zone ->
                DropSlot(zone, before = drag.others(zone, source).getOrNull(target.index))
            }
            Hover(source, removing = removing, overFullBar = target.zone == DragZone.Bar && outcome.full, slot = slot)
        }
    }
    // Shake once each time a 7th item enters the bar.
    val overFullBar = hover?.overFullBar == true
    LaunchedEffect(overFullBar) { if (overFullBar) shakeBar() }

    fun centreOf(source: DragSource) = drag.itemBounds(source.zone, source.index)?.center ?: drag.pointer

    /**
     * Lands the drop: the ghost springs to the opened slot (or home, when nothing changes), the edit commits, then the
     * ghost fades into the real item. A removal fades where it was let go.
     */
    fun drop(source: DragSource, zone: DragZone?, index: Int) {
        val shown = hover
        val layout = currentLayout
        val preview = dropOutcome(layout, source, zone, index)
        val changes = !preview.full && preview.layout != layout
        val slotCentre = drag.slotCentre.takeIf { shown?.slot != null }
        drag.dropping = true
        scope.launch {
            if (preview.full) refuse()
            settle.snapTo(drag.pointer)
            settling = true
            if (!isRemoval(source, zone)) {
                settle.animateTo(if (changes) slotCentre ?: drag.pointer else centreOf(source), spring(dampingRatio = 0.7f))
            }
            if (changes && currentOnEdit { dropOutcome(it, source, zone, index) }.full) refuse()
            landing = shown?.copy(slot = null)
            drag.dragging = null
            ghostAlpha.animateTo(0f, tween(150))
            landing = null
            settling = false
            ghostAlpha.snapTo(1f)
        }.invokeOnCompletion { drag.dropping = false }
    }

    val onDrop: (DragSource, DragZone?, Int) -> Unit = ::drop

    // While a drag holds within AutoScrollEdge of the list's top or bottom, scroll it at a steady speed. The ghost is
    // placed from the pointer's root position, so it stays under the pointer as the content moves.
    var rootHeight by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val edge = with(density) { AutoScrollEdge.toPx() }
    val speed = with(density) { AutoScrollSpeed.toPx() }
    val bottomInset = bottomInsets.getBottom(density)
    val scrollDirection by remember(edge, bottomInset) {
        derivedStateOf {
            val y = drag.pointer.y
            when {
                drag.dragging == null || drag.dropping -> 0f
                y < viewportTop() + edge -> -1f
                y > rootHeight - bottomInset - edge -> 1f
                else -> 0f
            }
        }
    }
    // Frames run only while the pointer holds at an edge: it stops when the pointer leaves it or the drag ends. At the
    // end of the list it keeps waiting, so the scroll picks up again if the list grows.
    LaunchedEffect(scrollDirection) {
        if (scrollDirection == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val delta = scrollDirection * speed * (now - last) / 1_000_000_000f
            last = now
            if (delta != 0f) scrollState.scrollBy(delta)
        }
    }

    val counted = layout.items.count { !it.isSeparator }
    val countColor by animateColorAsState(
        if (counted >= MaxBarItems || overFullBar) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
    val boundsSpec = MaterialTheme.motionScheme.fastSpatialSpec<Rect>()
    val boundsTransform = remember(boundsSpec) { BoundsTransform { _, _ -> boundsSpec } }

    Box(
        Modifier.onGloballyPositioned {
            drag.origin = it.positionInRoot() + Offset(0f, scrollState.value.toFloat())
            rootHeight = it.findRootCoordinates().size.height.toFloat()
        }
    ) {
        LookaheadScope {
            val lookahead = this
            // A new instance for each chip, never one shared between them.
            fun chipModifier() = Modifier.animateBounds(lookahead, boundsTransform = boundsTransform)
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            ) {
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier
                        .onGloballyPositioned { drag.registerZone(DragZone.Bar, it.boundsInRoot()) }
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    // The dimmed page behind the bar.
                    Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)))
                    val barSlot = hover?.slot?.takeIf { it.zone == DragZone.Bar }
                    // The preview draws nothing for an empty bar, so say where buttons go until a drag opens a slot.
                    val barEmpty = layout.items.none { !it.isSeparator } && (layout.moreMenuOff || layout.more.isEmpty())
                    if (barEmpty && barSlot == null) {
                        Text(
                            "Drag buttons here",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    ReaderBar(
                        layout = layout,
                        state = PreviewState,
                        actions = ReaderBarActions(),
                        showBlur = false,
                        isAmoledMode = false,
                        modifier = Modifier
                            .padding(12.dp)
                            .graphicsLayer { translationX = shake.value.dp.toPx() },
                        openSlotAt = barSlot?.let { it.before ?: layout.items.size },
                        slotModifier = Modifier.onGloballyPositioned { drag.slotCentre = it.unclippedBoundsInRoot().center },
                        // A wider, invisible hit area so the 1dp Divider line can be grabbed.
                        dividerWidth = 24.dp,
                        itemModifier = { index, item ->
                            Modifier
                                .barDraggable(drag, DragSource(item, DragZone.Bar, index), pickUp, onDrop)
                                .semantics {
                                    customActions = buildList {
                                        fun onItem(block: (ReaderBarLayout, Int) -> EditOutcome) =
                                            editItem(BarZone.Bar, item, index, block)
                                        if (!item.isSeparator && !layout.moreMenuOff) add(action("Move to More") {
                                            onItem { l, i -> ReaderBarEditor.move(l, BarZone.Bar, i, BarZone.More, l.more.size) }
                                        })
                                        if (index > 0) add(action("Move left") {
                                            onItem { l, i -> ReaderBarEditor.move(l, BarZone.Bar, i, BarZone.Bar, i - 1) }
                                        })
                                        if (index < layout.items.lastIndex) add(action("Move right") {
                                            onItem { l, i -> ReaderBarEditor.move(l, BarZone.Bar, i, BarZone.Bar, i + 1) }
                                        })
                                        add(action("Remove") {
                                            onItem { l, i -> EditOutcome(ReaderBarEditor.remove(l, BarZone.Bar, i)) }
                                        })
                                    }
                                }
                        },
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Drag here · drag off to remove",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "$counted / $MaxBarItems",
                        style = MaterialTheme.typography.labelLarge,
                        color = countColor,
                        modifier = Modifier.testTag(ReaderBarSettingsTags.Count),
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("More menu", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(
                        checked = !layout.moreMenuOff,
                        onCheckedChange = { on -> set { ReaderBarEditor.setMoreMenu(it, on) } },
                        modifier = Modifier.testTag(ReaderBarSettingsTags.MoreSwitch),
                    )
                }
                AnimatedVisibility(
                    visible = !layout.moreMenuOff,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    DisposableEffect(drag) { onDispose { drag.unregisterZone(DragZone.More) } }
                    val slot = hover?.slot?.takeIf { it.zone == DragZone.More }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.onGloballyPositioned { drag.registerZone(DragZone.More, it.boundsInRoot()) },
                    ) {
                        SubText("Shown behind ⋯ at the end of the bar. Off: no ⋯, only what fits on the bar.")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (layout.more.isEmpty()) SubText("Drop here to tuck into ⋯")
                            layout.more.forEachIndexed { index, item ->
                                if (slot != null && slot.before == index) ChipSlot(drag, hover?.source)
                                fun onItem(block: (ReaderBarLayout, Int) -> EditOutcome) =
                                    editItem(BarZone.More, item, index, block)
                                val toBar = { onItem { l, i -> ReaderBarEditor.move(l, BarZone.More, i, BarZone.Bar, l.items.size) } }
                                ItemChip(
                                    item = item,
                                    onClick = toBar,
                                    actions = buildList {
                                        add(action("Add to bar", toBar))
                                        if (index > 0) add(action("Move left") {
                                            onItem { l, i -> ReaderBarEditor.move(l, BarZone.More, i, BarZone.More, i - 1) }
                                        })
                                        if (index < layout.more.lastIndex) add(action("Move right") {
                                            onItem { l, i -> ReaderBarEditor.move(l, BarZone.More, i, BarZone.More, i + 1) }
                                        })
                                        add(action("Remove") {
                                            onItem { l, i -> EditOutcome(ReaderBarEditor.remove(l, BarZone.More, i)) }
                                        })
                                    },
                                    modifier = chipModifier()
                                        .barDraggable(drag, DragSource(item, DragZone.More, index), pickUp, onDrop),
                                )
                            }
                            if (slot != null && slot.before == null) ChipSlot(drag, hover?.source)
                        }
                    }
                }

                Text("Available", style = MaterialTheme.typography.titleMedium)
                SubText("Gap pushes buttons apart (in Split style, it makes two islands). Divider draws a line between groups; use as many as you like. Neither counts toward the 6.")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.onGloballyPositioned { drag.registerZone(DragZone.Available, it.boundsInRoot()) },
                ) {
                    ReaderBarEditor.available(layout, editPageSupported, translateToolsSupported).forEachIndexed { index, item ->
                        // The action does what a tap does: a full bar sends the item to More, with the same message.
                        val addToBar = { edit(item) { ReaderBarEditor.tapAdd(it, item) } }
                        ItemChip(
                            item = item,
                            onClick = addToBar,
                            actions = buildList {
                                add(action("Add to bar", addToBar))
                                if (!item.isSeparator && !layout.moreMenuOff) add(action("Move to More") {
                                    edit { ReaderBarEditor.insert(it, item, BarZone.More, it.more.size) }
                                })
                            },
                            modifier = chipModifier()
                                .barDraggable(drag, DragSource(item, DragZone.Available, index), pickUp, onDrop),
                        )
                    }
                }

                Text("Look", style = MaterialTheme.typography.titleMedium)
                LookRow(
                    title = "Style",
                    options = listOf(ReaderBarStyle.Bar, ReaderBarStyle.Toolbar, ReaderBarStyle.Split),
                    selected = layout.style,
                    label = { it.name },
                    onSelect = { set { l -> l.copy(style = it) } },
                )
                LookRow(
                    title = "Labels",
                    options = listOf(false, true),
                    selected = layout.hideLabels,
                    label = { if (it) "Hide" else "Show" },
                    onSelect = { set { l -> l.copy(hideLabels = it) } },
                )
                LookRow(
                    title = "Shape",
                    options = listOf(ReaderBarShape.PillShape, ReaderBarShape.Soft, ReaderBarShape.Square),
                    selected = layout.shape,
                    label = { if (it == ReaderBarShape.PillShape) "Pill" else it.name },
                    onSelect = { set { l -> l.copy(shape = it) } },
                )
                LookRow(
                    title = "Height",
                    options = listOf(false, true),
                    selected = layout.compact,
                    label = { if (it) "Compact" else "Regular" },
                    onSelect = { set { l -> l.copy(compact = it) } },
                )
                LookRow(
                    title = "Position",
                    options = listOf(ReaderBarAlign.Start, ReaderBarAlign.Center, ReaderBarAlign.End),
                    selected = layout.align,
                    label = {
                        when (it) {
                            ReaderBarAlign.Start -> "Left"
                            ReaderBarAlign.Center -> "Center"
                            ReaderBarAlign.End -> "Right"
                        }
                    },
                    // A Bar spans the width, so only Toolbar and Split can sit left or right.
                    enabled = layout.style != ReaderBarStyle.Bar,
                    onSelect = { set { l -> l.copy(align = it) } },
                )

                Text("Start from", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    readerBarPresets(device, hidePages).forEach { preset ->
                        val presetLayout = ReaderBarEditor.supportedOnly(preset.layout, editPageSupported, translateToolsSupported)
                        AssistChip(
                            onClick = { set { presetLayout } },
                            label = { Text(preset.name) },
                            modifier = Modifier.testTag(ReaderBarSettingsTags.preset(preset.name)),
                        )
                    }
                }
            }
        }
        (hover ?: landing)?.let { h ->
            DragGhost(
                item = h.source.item,
                removing = h.removing,
                modifier = Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        // Reads the scroll here, so a scroll this frame re-places the ghost this frame.
                        val origin = drag.origin - Offset(0f, scrollState.value.toFloat())
                        val at = (if (settling) settle.value else drag.pointer) - origin
                        placeable.place(at.round() - IntOffset(placeable.width / 2, placeable.height / 2))
                    }
                }.graphicsLayer { alpha = ghostAlpha.value },
            )
        }
    }
}

@Composable
private fun DevicePicker(
    device: ReaderBarDevice,
    devices: List<ReaderBarDevice>,
    onDeviceChange: (ReaderBarDevice) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (devices.size > 1) {
        SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
            devices.forEachIndexed { index, d ->
                SegmentedButton(
                    selected = d == device,
                    onClick = { onDeviceChange(d) },
                    shape = SegmentedButtonDefaults.itemShape(index, devices.size),
                    icon = { Icon(d.icon(), null, Modifier.size(SegmentedButtonDefaults.IconSize)) },
                    label = { Text(d.name) },
                    modifier = Modifier.testTag(ReaderBarSettingsTags.device(d)),
                )
            }
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = modifier,
        ) {
            Icon(device.icon(), null)
            Text("${device.name} layout", style = MaterialTheme.typography.titleSmall)
        }
    }
}

private fun ReaderBarDevice.icon(): ImageVector = when (this) {
    ReaderBarDevice.Phone -> Icons.Default.Smartphone
    ReaderBarDevice.Tablet -> Icons.Default.Tablet
    ReaderBarDevice.Desktop -> Icons.Default.DesktopWindows
}

@Composable
private fun SubText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ItemChip(
    item: ReaderBarItem,
    onClick: () -> Unit,
    actions: List<CustomAccessibilityAction>,
    modifier: Modifier = Modifier,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(item.displayName()) },
        leadingIcon = { ItemIcon(item) },
        modifier = modifier
            .testTag(ReaderBarSettingsTags.chip(item))
            .semantics { customActions = actions },
    )
}

/** The item's icon, or a vertical line for Divider. */
@Composable
private fun ItemIcon(item: ReaderBarItem) {
    val icon = item.icon()
    if (icon != null) {
        Icon(icon, null, Modifier.size(AssistChipDefaults.IconSize))
    } else {
        Box(Modifier.width(1.dp).height(AssistChipDefaults.IconSize).background(MaterialTheme.colorScheme.outline))
    }
}

/** Null draws a vertical line (Divider). */
private fun ReaderBarItem.icon(): ImageVector? = when (this) {
    ReaderBarItem.Previous -> Icons.Default.ArrowCircleLeft
    ReaderBarItem.Next -> Icons.Default.ArrowCircleRight
    ReaderBarItem.Chapters -> Icons.Default.Numbers
    ReaderBarItem.Pages -> Icons.Default.AutoStories
    ReaderBarItem.Translate -> Icons.Default.Translate
    ReaderBarItem.Bookmark -> Icons.Default.Bookmark
    ReaderBarItem.PageGrid -> Icons.Default.GridOn
    ReaderBarItem.Settings -> Icons.Default.Settings
    ReaderBarItem.EditPage -> Icons.Default.Edit
    ReaderBarItem.Compare -> Icons.Default.Compare
    ReaderBarItem.Bubbles -> Icons.Default.ChatBubbleOutline
    ReaderBarItem.Reload -> Icons.Default.Refresh
    ReaderBarItem.Dictionary -> Icons.Default.MenuBook
    ReaderBarItem.Exit -> Icons.Default.Home
    ReaderBarItem.Gap -> Icons.Default.SpaceBar
    ReaderBarItem.Divider -> null
}

@Composable
private fun <T> LookRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(72.dp))
        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    enabled = enabled,
                    label = { Text(label(option), maxLines = 1) },
                )
            }
        }
    }
}

/**
 * Where [item], shown at [shownIndex], sits in this list now. A separator can repeat, so it counts only while it still
 * sits at [shownIndex]; any other item is found by itself. Null when it's gone.
 */
internal fun List<ReaderBarItem>.currentIndexOf(item: ReaderBarItem, shownIndex: Int): Int? =
    if (item.isSeparator) shownIndex.takeIf { getOrNull(it) == item } else indexOf(item).takeIf { it >= 0 }

/** How near the list's top or bottom a drag must be to scroll it, and how fast it scrolls (per second). */
private val AutoScrollEdge = 48.dp
private val AutoScrollSpeed = 600.dp

/** Where an opened slot sits: before the item at [before] in [zone]'s list, or at the end when [before] is null. */
private data class DropSlot(val zone: DragZone, val before: Int?)

/**
 * [removing]: dropping now sends the item back to Available, so the ghost turns red.
 * [overFullBar]: the bar would refuse it (a 7th item).
 */
private data class Hover(val source: DragSource, val removing: Boolean, val overFullBar: Boolean, val slot: DropSlot?)

/** The gap a chip opens in the More row, as wide as the dragged item; it grows in and reports where the ghost lands. */
@Composable
private fun ChipSlot(drag: BarDragState, source: DragSource?) {
    val density = LocalDensity.current
    val width = source?.let { drag.itemBounds(it.zone, it.index) }?.width?.let { with(density) { it.toDp() } } ?: 80.dp
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { open = true }
    val shown by animateDpAsState(if (open) width else 0.dp)
    Box(
        Modifier
            .size(shown, AssistChipDefaults.Height)
            .onGloballyPositioned { drag.slotCentre = it.unclippedBoundsInRoot().center }
    )
}

/** The dragged item under the pointer: lifted 1.08 with a shadow; red with "Remove" when a drop would take it off. */
@Composable
private fun DragGhost(item: ReaderBarItem, removing: Boolean, modifier: Modifier) {
    var lifted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { lifted = true }
    val lift by animateFloatAsState(if (lifted) 1.08f else 1f)
    val color by animateColorAsState(
        if (removing) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    )
    Surface(
        shape = MaterialTheme.shapes.small,
        color = color,
        shadowElevation = 8.dp,
        modifier = modifier.testTag(ReaderBarSettingsTags.Ghost).graphicsLayer {
            scaleX = lift
            scaleY = lift
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .height(AssistChipDefaults.Height)
                .padding(horizontal = 12.dp),
        ) {
            ItemIcon(item)
            Text(item.displayName(), style = MaterialTheme.typography.labelLarge)
            AnimatedVisibility(visible = removing) {
                Text(
                    "Remove",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onError,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(MaterialTheme.colorScheme.error)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}
