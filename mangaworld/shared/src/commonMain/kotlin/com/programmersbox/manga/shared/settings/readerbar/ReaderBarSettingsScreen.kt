package com.programmersbox.manga.shared.settings.readerbar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.programmersbox.datastore.mangasettings.ReaderBarAlign
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.datastore.mangasettings.ReaderBarShape
import com.programmersbox.datastore.mangasettings.ReaderBarStyle
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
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
        onMessage = { notifier.info(it, key = "reader_bar_full") },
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
) {
    var device by rememberSaveable { mutableStateOf(startDevice) }
    val stored by remember(mangaSettingsHandling, device) {
        val d = device
        mangaSettingsHandling.readerBarLayout(d).map { d to it }
    }.collectAsState(initial = null)
    val hidePages by remember(mangaSettingsHandling) {
        mangaSettingsHandling.preferences.data.map { it.hidePageNumberInBar }
    }.collectAsState(initial = false)

    // Until the picked device's layout loads, show nothing rather than the last device's layout.
    val (layoutDevice, layout) = stored?.takeIf { it.first == device } ?: return
    ReaderBarSettingsContent(
        device = layoutDevice,
        devices = devices,
        layout = layout,
        onDeviceChange = { device = it },
        onEdit = { edit ->
            var outcome = EditOutcome(layout)
            mangaSettingsHandling.updateReaderBarLayout(layoutDevice) { current -> edit(current).also { outcome = it }.layout }
            outcome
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun ReaderBarSettingsContent(
    device: ReaderBarDevice,
    devices: List<ReaderBarDevice>,
    layout: ReaderBarLayout,
    onDeviceChange: (ReaderBarDevice) -> Unit,
    /** Applies an edit to the current stored layout and returns its outcome. */
    onEdit: suspend ((ReaderBarLayout) -> EditOutcome) -> EditOutcome,
    onMessage: (String) -> Unit,
    editPageSupported: Boolean,
    translateToolsSupported: Boolean,
    hidePages: Boolean,
) {
    val scope = rememberCoroutineScope()
    val shake = remember { Animatable(0f) }

    fun refuse() {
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
        onMessage("Bar is full (6 max)")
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

    fun action(label: String, block: () -> Unit) = CustomAccessibilityAction(label) { block(); true }

    val counted = layout.items.count { !it.isSeparator }
    val countColor by animateColorAsState(
        if (counted >= MaxBarItems) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
    val boundsSpec = MaterialTheme.motionScheme.fastSpatialSpec<Rect>()
    val boundsTransform = remember(boundsSpec) { BoundsTransform { _, _ -> boundsSpec } }

    SettingsScaffold(
        title = "Reader bar",
        topBar = {
            TopAppBar(
                title = { Text("Reader bar") },
                navigationIcon = { BackButton() },
                actions = {
                    TextButton(onClick = { set { defaultReaderBarLayout(device, hidePages) } }) { Text("Reset") }
                },
                scrollBehavior = it,
            )
        },
    ) {
        LookaheadScope {
            val lookahead = this
            val chipModifier = Modifier.animateBounds(lookahead, boundsTransform = boundsTransform)
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                DevicePicker(device = device, devices = devices, onDeviceChange = onDeviceChange)

                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    // The dimmed page behind the bar.
                    Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)))
                    ReaderBar(
                        layout = layout,
                        state = PreviewState,
                        actions = ReaderBarActions(),
                        showBlur = false,
                        isAmoledMode = false,
                        modifier = Modifier
                            .padding(12.dp)
                            .graphicsLayer { translationX = shake.value.dp.toPx() },
                        itemModifier = { index, item ->
                            Modifier.semantics {
                                customActions = buildList {
                                    if (!item.isSeparator && !layout.moreMenuOff) add(action("Move to More") {
                                        edit { ReaderBarEditor.move(it, BarZone.Bar, index, BarZone.More, it.more.size) }
                                    })
                                    if (index > 0) add(action("Move left") {
                                        edit { ReaderBarEditor.move(it, BarZone.Bar, index, BarZone.Bar, index - 1) }
                                    })
                                    if (index < layout.items.lastIndex) add(action("Move right") {
                                        edit { ReaderBarEditor.move(it, BarZone.Bar, index, BarZone.Bar, index + 1) }
                                    })
                                    add(action("Remove") { set { ReaderBarEditor.remove(it, BarZone.Bar, index) } })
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
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubText("Shown behind ⋯ at the end of the bar. Off: no ⋯, only what fits on the bar.")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (layout.more.isEmpty()) SubText("Drop here to tuck into ⋯")
                            layout.more.forEachIndexed { index, item ->
                                val toBar = { edit { ReaderBarEditor.move(it, BarZone.More, index, BarZone.Bar, it.items.size) } }
                                ItemChip(
                                    item = item,
                                    onClick = toBar,
                                    actions = buildList {
                                        add(action("Add to bar", toBar))
                                        if (index > 0) add(action("Move left") {
                                            edit { ReaderBarEditor.move(it, BarZone.More, index, BarZone.More, index - 1) }
                                        })
                                        if (index < layout.more.lastIndex) add(action("Move right") {
                                            edit { ReaderBarEditor.move(it, BarZone.More, index, BarZone.More, index + 1) }
                                        })
                                        add(action("Remove") { set { ReaderBarEditor.remove(it, BarZone.More, index) } })
                                    },
                                    modifier = chipModifier,
                                )
                            }
                        }
                    }
                }

                Text("Available", style = MaterialTheme.typography.titleMedium)
                SubText("Gap pushes buttons apart (in Split style, it makes two islands). Divider draws a line between groups; use as many as you like. Neither counts toward the 6.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderBarEditor.available(layout, editPageSupported, translateToolsSupported).forEach { item ->
                        ItemChip(
                            item = item,
                            onClick = { edit(item) { ReaderBarEditor.tapAdd(it, item) } },
                            actions = buildList {
                                add(action("Add to bar") {
                                    edit { ReaderBarEditor.insert(it, item, BarZone.Bar, it.items.size) }
                                })
                                if (!item.isSeparator && !layout.moreMenuOff) add(action("Move to More") {
                                    edit { ReaderBarEditor.insert(it, item, BarZone.More, it.more.size) }
                                })
                            },
                            modifier = chipModifier,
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
    }
}

@Composable
private fun DevicePicker(
    device: ReaderBarDevice,
    devices: List<ReaderBarDevice>,
    onDeviceChange: (ReaderBarDevice) -> Unit,
) {
    if (devices.size > 1) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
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
        leadingIcon = {
            val icon = item.icon()
            if (icon != null) {
                Icon(icon, null, Modifier.size(AssistChipDefaults.IconSize))
            } else {
                Box(Modifier.width(1.dp).height(AssistChipDefaults.IconSize).background(MaterialTheme.colorScheme.outline))
            }
        },
        modifier = modifier
            .testTag(ReaderBarSettingsTags.chip(item))
            .semantics { customActions = actions },
    )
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
