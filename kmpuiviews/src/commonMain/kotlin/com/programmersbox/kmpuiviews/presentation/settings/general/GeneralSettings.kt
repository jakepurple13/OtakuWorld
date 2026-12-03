package com.programmersbox.kmpuiviews.presentation.settings.general

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.BlurOff
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.GridChoice
import com.programmersbox.datastore.MiddleNavigationAction
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.rememberFloatingNavigation
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.item
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import com.programmersbox.kmpuiviews.presentation.components.settings.ListSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.SwitchSetting
import com.programmersbox.kmpuiviews.presentation.components.visibleName
import com.programmersbox.kmpuiviews.presentation.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.presentation.settings.behavior.previewIcon
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.cancel
import otakuworld.kmpuiviews.generated.resources.download_keep_unread
import otakuworld.kmpuiviews.generated.resources.download_mark_read
import otakuworld.kmpuiviews.generated.resources.download_mark_watched
import otakuworld.kmpuiviews.generated.resources.general_menu_title
import otakuworld.kmpuiviews.generated.resources.layout_grid_adaptive
import otakuworld.kmpuiviews.generated.resources.layout_grid_adaptive_desc
import otakuworld.kmpuiviews.generated.resources.layout_grid_fixed
import otakuworld.kmpuiviews.generated.resources.layout_grid_fixed_desc
import otakuworld.kmpuiviews.generated.resources.layout_grid_full_adaptive
import otakuworld.kmpuiviews.generated.resources.layout_grid_full_adaptive_desc
import otakuworld.kmpuiviews.generated.resources.layout_library_grid
import otakuworld.kmpuiviews.generated.resources.layout_list_detail_summary
import otakuworld.kmpuiviews.generated.resources.layout_middle_button
import otakuworld.kmpuiviews.generated.resources.layout_multiple_hint
import otakuworld.kmpuiviews.generated.resources.layout_nav_docked
import otakuworld.kmpuiviews.generated.resources.layout_nav_floating
import otakuworld.kmpuiviews.generated.resources.layout_navigation_bar
import otakuworld.kmpuiviews.generated.resources.share_chapters
import otakuworld.kmpuiviews.generated.resources.show_download_button
import otakuworld.kmpuiviews.generated.resources.show_list_detail_pane_for_lists
import otakuworld.kmpuiviews.generated.resources.when_downloading

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@ExperimentalMaterial3Api
@ExperimentalComposeUiApi
@Composable
fun GeneralSettings(
    customSettings: @Composable () -> Unit = {},
) {
    val navActions = LocalNavActions.current

    SettingsScaffold(
        title = stringResource(Res.string.general_menu_title),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CategoryGroupListItem {
            segmentedListItem(
                onClick = { navActions.navigate(Screen.ThemeSettings) },
                leadingContent = { Icon(Icons.Default.Palette, null) },
                content = { Text("Theme Settings") },
            )

            segmentedListItem(
                onClick = { navActions.navigate(Screen.DetailsSettings) },
                leadingContent = { Icon(Icons.Default.Animation, null) },
                content = { Text("Details Settings") },
            )

            segmentedListItem(
                onClick = { navActions.navigate(Screen.Settings.Blur) },
                leadingContent = { Icon(Icons.Default.BlurOn, null) },
                content = { Text("Blur Settings") },
            )
        }

        customSettings()
    }
}

@Composable
fun BlurSetting(handling: NewSettingsHandling) {
    var showBlur by handling.rememberShowBlur()

    SwitchSetting(
        settingTitle = { Text("Show Blur") },
        summaryValue = { Text("Use blurring to get a glassmorphic look") },
        settingIcon = {
            Icon(
                imageVector = if (showBlur) Icons.Default.BlurOn else Icons.Default.BlurOff,
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
        },
        value = showBlur,
        updateValue = { showBlur = it }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GridTypeSettings(handling: NewSettingsHandling) {
    var gridChoice by handling.rememberGridChoice()

    val options = listOf(
        Triple(GridChoice.FullAdaptive, stringResource(Res.string.layout_grid_full_adaptive), 4),
        Triple(GridChoice.Adaptive, stringResource(Res.string.layout_grid_adaptive), 3),
        Triple(GridChoice.Fixed, stringResource(Res.string.layout_grid_fixed), 3),
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        LayoutHeader(stringResource(Res.string.layout_library_grid))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { (choice, label, columns) ->
                        PictureTile(
                            selected = gridChoice == choice,
                            onClick = { gridChoice = choice },
                            label = label,
                            modifier = Modifier.weight(1f),
                        ) { MiniGrid(columns) }
                    }
                }
                AnimatedContent(gridChoice, label = "gridDescription") {
                    Text(
                        stringResource(
                            when (it) {
                                GridChoice.FullAdaptive -> Res.string.layout_grid_full_adaptive_desc
                                GridChoice.Adaptive -> Res.string.layout_grid_adaptive_desc
                                GridChoice.Fixed -> Res.string.layout_grid_fixed_desc
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LayoutHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
    )
}

@Composable
private fun MiniGrid(columns: Int) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .height(44.dp)
            .fillMaxWidth(),
    ) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(columns) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(13.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(LocalContentColor.current.copy(alpha = 0.35f))
                    )
                }
            }
        }
    }
}

@Composable
private fun PictureTile(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    picture: @Composable () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        motion.defaultEffectsSpec(),
    )
    val content by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        motion.defaultEffectsSpec(),
    )
    val outline by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        motion.defaultEffectsSpec(),
    )
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = container,
        contentColor = content,
        border = BorderStroke(2.dp, outline),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(8.dp),
        ) {
            picture()
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 5.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun ColorBlindTypeSettings(handling: NewSettingsHandling) {
    var colorBlindType by handling.rememberColorBlindType()

    ListSetting(
        settingTitle = { Text("Color Blindness") },
        settingIcon = { Icon(Icons.Default.ColorLens, null, modifier = Modifier.fillMaxSize()) },
        value = colorBlindType,
        updateValue = { it, d ->
            d.value = false
            colorBlindType = it
        },
        options = ColorBlindnessType.entries,
        summaryValue = {
            Text(
                when (colorBlindType) {
                    ColorBlindnessType.None -> "None - No Color Blindness"
                    ColorBlindnessType.Protanopia -> "Protanopia - Red-green color blindness"
                    ColorBlindnessType.Deuteranopia -> "Deuteranopia - Blue-yellow color blindness"
                    ColorBlindnessType.Tritanopia -> "Tritanopia - Green-blue color blindness"
                }
            )
        },
        confirmText = { TextButton(onClick = { it.value = false }) { Text(stringResource(Res.string.cancel)) } },
        dialogTitle = { Text("Color Blindness") },
        dialogIcon = { Icon(Icons.Default.ColorLens, null) },
    )
}

@Composable
fun ShareChapterSettings(handling: NewSettingsHandling) {
    var shareChapter by handling.rememberShareChapter()

    SwitchSetting(
        settingTitle = { Text(stringResource(Res.string.share_chapters)) },
        settingIcon = { Icon(Icons.Default.Share, null, modifier = Modifier.fillMaxSize()) },
        value = shareChapter,
        updateValue = { shareChapter = it }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DetailPaneSettings(handling: NewSettingsHandling) {
    var showListDetail by handling.rememberShowListDetail()

    SegmentedListItem(
        checked = showListDetail,
        onCheckedChange = { showListDetail = it },
        shapes = ListItemDefaults.segmentedShapes(0, 1),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        content = { Text(stringResource(Res.string.show_list_detail_pane_for_lists)) },
        supportingContent = { Text(stringResource(Res.string.layout_list_detail_summary)) },
        leadingContent = {
            Icon(
                if (showListDetail) Icons.AutoMirrored.Filled.List else Icons.AutoMirrored.Filled.ListAlt,
                null,
            )
        },
        trailingContent = { Switch(checked = showListDetail, onCheckedChange = null) },
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
fun ShowDownloadSettings(handling: NewSettingsHandling) {
    var showDownload by handling.rememberShowDownload()

    SwitchSetting(
        settingTitle = { Text(stringResource(Res.string.show_download_button)) },
        settingIcon = { Icon(Icons.Default.Menu, null, modifier = Modifier.fillMaxSize()) },
        value = showDownload,
        updateValue = { showDownload = it }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MarkReadOnDownloadSettings(handling: NewSettingsHandling) {
    var markRead by handling.markReadOnDownload.rememberPreference()
    val markLabel = stringResource(
        if (koinInject<KmpGenericInfo>().sourceType == "anime") Res.string.download_mark_watched
        else Res.string.download_mark_read
    )

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(Res.string.when_downloading),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(start = 16.dp, bottom = 4.dp)
        )
        listOf(false to stringResource(Res.string.download_keep_unread), true to markLabel)
            .forEachIndexed { index, (value, label) ->
                SegmentedListItem(
                    selected = markRead == value,
                    onClick = { markRead = value },
                    content = { Text(label) },
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    leadingContent = { RadioButton(selected = markRead == value, onClick = null) },
                    shapes = ListItemDefaults.segmentedShapes(index = index, count = 2)
                )
            }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun NavigationBarSettings(handling: NewSettingsHandling) {
    var floatingNavigation by rememberFloatingNavigation()
    var middleNavigationAction by handling.rememberMiddleNavigationAction()

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        LayoutHeader(stringResource(Res.string.layout_navigation_bar))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PictureTile(
                        selected = floatingNavigation,
                        onClick = { floatingNavigation = true },
                        label = stringResource(Res.string.layout_nav_floating),
                        modifier = Modifier.weight(1f),
                    ) { NavBarPicture(floating = true) }
                    PictureTile(
                        selected = !floatingNavigation,
                        onClick = { floatingNavigation = false },
                        label = stringResource(Res.string.layout_nav_docked),
                        modifier = Modifier.weight(1f),
                    ) { NavBarPicture(floating = false) }
                }

                Text(
                    stringResource(Res.string.layout_middle_button),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 2.dp, top = 14.dp, bottom = 8.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MiddleNavigationAction.entries.forEach { action ->
                        FilterChip(
                            selected = middleNavigationAction == action,
                            onClick = { middleNavigationAction = action },
                            label = { Text(action.visibleName) },
                            leadingIcon = {
                                Icon(
                                    action.previewIcon(),
                                    null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                )
                            },
                        )
                    }
                }

                AnimatedVisibility(
                    visible = middleNavigationAction == MiddleNavigationAction.Multiple,
                    enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                    exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                ) {
                    MultipleActionsSetting(handling = handling)
                }
            }
        }
    }
}

@Composable
private fun NavBarPicture(floating: Boolean) {
    val bar = LocalContentColor.current.copy(alpha = 0.45f)
    Box(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface)
    ) {
        if (floating) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .fillMaxWidth(0.5f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(bar)
            )
        } else {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(9.dp)
                    .background(bar)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MultipleActionsSetting(handling: NewSettingsHandling) {
    var multipleActions by handling.rememberMiddleMultipleActions()

    val multipleActionOptions = MiddleNavigationAction
        .entries
        .filter { it != MiddleNavigationAction.Multiple }

    Column {
        Text(
            stringResource(Res.string.layout_multiple_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        )
        Row(
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
        ) {
            HorizontalFloatingToolbar(
                expanded = true,
                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                leadingContent = {
                    var showMenu by remember { mutableStateOf(false) }
                    DropdownMenu(
                        showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        multipleActionOptions.forEach {
                            DropdownMenuItem(
                                text = { Text(it.name) },
                                leadingIcon = {
                                    Icon(
                                        it.item?.icon?.invoke(true) ?: Icons.Default.Add,
                                        null,
                                    )
                                },
                                onClick = {
                                    multipleActions = multipleActions?.copy(
                                        startAction = it,
                                    )
                                    showMenu = false
                                }
                            )
                        }
                    }

                    IconButton(
                        onClick = { showMenu = true }
                    ) {
                        Icon(
                            multipleActions
                                ?.startAction
                                ?.item
                                ?.icon
                                ?.invoke(true)
                                ?: Icons.Default.Add,
                            null
                        )
                    }
                },
                trailingContent = {
                    var showMenu by remember { mutableStateOf(false) }
                    DropdownMenu(
                        showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        multipleActionOptions.forEach {
                            DropdownMenuItem(
                                text = { Text(it.visibleName) },
                                leadingIcon = {
                                    Icon(
                                        it.item?.icon?.invoke(true) ?: Icons.Default.Add,
                                        null,
                                    )
                                },
                                onClick = {
                                    multipleActions = multipleActions?.copy(endAction = it)
                                    showMenu = false
                                }
                            )
                        }
                    }
                    IconButton(
                        onClick = { showMenu = true }
                    ) {
                        Icon(
                            multipleActions
                                ?.endAction
                                ?.item
                                ?.icon
                                ?.invoke(true)
                                ?: Icons.Default.Add,
                            null
                        )
                    }
                },
            ) {
                FilledIconButton(
                    modifier = Modifier.width(64.dp),
                    onClick = {}
                ) {
                    Icon(
                        Icons.Filled.UnfoldLess,
                        contentDescription = "Localized description"
                    )
                }
            }
        }
    }
}
