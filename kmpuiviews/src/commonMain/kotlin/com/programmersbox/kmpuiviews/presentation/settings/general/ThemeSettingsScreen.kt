package com.programmersbox.kmpuiviews.presentation.settings.general

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.SettingsSystemDaydream
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.materialkolor.material3.rememberDynamicColorScheme
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.SystemThemeMode
import com.programmersbox.datastore.ThemeColor
import com.programmersbox.kmpuiviews.presentation.components.ThemeItem
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroup
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupDefaults
import com.programmersbox.kmpuiviews.presentation.components.settings.PreferenceSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.ShowMoreSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.SwitchSetting
import com.programmersbox.kmpuiviews.presentation.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.theme.UglyDarkColorScheme
import com.programmersbox.kmpuiviews.theme.UglyLightColorScheme
import com.programmersbox.kmpuiviews.utils.seedColor
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import com.materialkolor.PaletteStyle
import com.programmersbox.datastore.rememberSwatchStyle
import com.programmersbox.datastore.rememberSwatchType
import com.programmersbox.kmpuiviews.presentation.settings.general.theme.ColorBlindSection
import com.programmersbox.kmpuiviews.presentation.settings.general.theme.DetailsPaletteSection
import com.programmersbox.kmpuiviews.presentation.settings.general.theme.ThemeCircles
import com.programmersbox.kmpuiviews.presentation.settings.general.theme.ThemePreview
import com.programmersbox.kmpuiviews.presentation.settings.general.theme.splitCamel
import otakuworld.kmpuiviews.generated.resources.theme_colors_title
import otakuworld.kmpuiviews.generated.resources.theme_section_color
import otakuworld.kmpuiviews.generated.resources.theme_palette_style
import otakuworld.kmpuiviews.generated.resources.theme_section_mode
import otakuworld.kmpuiviews.generated.resources.theme_mode_system
import otakuworld.kmpuiviews.generated.resources.theme_mode_light
import otakuworld.kmpuiviews.generated.resources.theme_mode_dark
import otakuworld.kmpuiviews.generated.resources.theme_pure_black
import otakuworld.kmpuiviews.generated.resources.theme_pure_black_summary
import otakuworld.kmpuiviews.generated.resources.theme_expressive
import otakuworld.kmpuiviews.generated.resources.theme_expressive_summary
import otakuworld.kmpuiviews.generated.resources.theme_section_details
import otakuworld.kmpuiviews.generated.resources.theme_use_cover_colors
import otakuworld.kmpuiviews.generated.resources.theme_use_cover_colors_summary
import otakuworld.kmpuiviews.generated.resources.theme_section_accessibility
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.amoled_mode
import otakuworld.kmpuiviews.generated.resources.choose_a_theme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ThemeSettingsScreen() {
    val handling: NewSettingsHandling = koinInject()

    var themeColor by handling.rememberThemeColor()
    var themeMode by handling.rememberSystemThemeMode()
    var isAmoledMode by handling.rememberIsAmoledMode()
    var showExpressiveness by handling.rememberShowExpressiveness()
    var usePalette by handling.rememberUsePalette()
    var swatchType by rememberSwatchType()
    var paletteStyle by rememberSwatchStyle()
    var colorBlindType by handling.rememberColorBlindType()

    val dark = when (themeMode) {
        SystemThemeMode.FollowSystem -> isSystemInDarkTheme()
        SystemThemeMode.Day -> false
        SystemThemeMode.Night -> true
    }

    SettingsScaffold(
        title = stringResource(Res.string.theme_colors_title),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ThemePreview(
            themeColor = themeColor,
            darkActive = dark,
            amoled = isAmoledMode,
            expressive = showExpressiveness,
            style = paletteStyle,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        ThemeHeader(stringResource(Res.string.theme_section_color))
        SectionCard {
            ThemeCircles(
                selected = themeColor,
                amoled = isAmoledMode,
                expressive = showExpressiveness,
                style = paletteStyle,
                onSelect = { themeColor = it },
            )
            Text(
                stringResource(Res.string.theme_palette_style),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 8.dp)
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaletteStyle.KnownStyles.forEach {
                    FilterChip(
                        selected = it == paletteStyle,
                        onClick = { paletteStyle = it },
                        label = { Text(it.name.splitCamel()) },
                    )
                }
            }
        }

        ThemeHeader(stringResource(Res.string.theme_section_mode))
        SectionCard {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SystemThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        onClick = { themeMode = mode },
                        selected = themeMode == mode,
                        icon = {
                            Icon(
                                when (mode) {
                                    SystemThemeMode.FollowSystem -> Icons.Default.SettingsBrightness
                                    SystemThemeMode.Day -> Icons.Default.LightMode
                                    SystemThemeMode.Night -> Icons.Default.DarkMode
                                },
                                null
                            )
                        },
                        label = {
                            Text(
                                when (mode) {
                                    SystemThemeMode.FollowSystem -> stringResource(Res.string.theme_mode_system)
                                    SystemThemeMode.Day -> stringResource(Res.string.theme_mode_light)
                                    SystemThemeMode.Night -> stringResource(Res.string.theme_mode_dark)
                                }
                            )
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = SystemThemeMode.entries.size
                        )
                    )
                }
            }
        }
        CategoryGroup {
            item {
                SwitchSetting(
                    settingTitle = { Text(stringResource(Res.string.theme_pure_black)) },
                    summaryValue = { Text(stringResource(Res.string.theme_pure_black_summary)) },
                    settingIcon = { Icon(Icons.Default.DarkMode, null, modifier = Modifier.fillMaxSize()) },
                    value = isAmoledMode,
                    updateValue = { if (dark) isAmoledMode = it },
                    modifier = Modifier
                        .alpha(if (dark) 1f else 0.38f)
                        .semantics { if (!dark) disabled() }
                )
            }
            item {
                SwitchSetting(
                    settingTitle = { Text(stringResource(Res.string.theme_expressive)) },
                    summaryValue = { Text(stringResource(Res.string.theme_expressive_summary)) },
                    settingIcon = { Icon(Icons.Default.Animation, null, modifier = Modifier.fillMaxSize()) },
                    value = showExpressiveness,
                    updateValue = { showExpressiveness = it }
                )
            }
        }

        ThemeHeader(stringResource(Res.string.theme_section_details))
        CategoryGroup {
            item {
                SwitchSetting(
                    settingTitle = { Text(stringResource(Res.string.theme_use_cover_colors)) },
                    summaryValue = { Text(stringResource(Res.string.theme_use_cover_colors_summary)) },
                    settingIcon = { Icon(Icons.Default.Palette, null, modifier = Modifier.fillMaxSize()) },
                    value = usePalette,
                    updateValue = { usePalette = it }
                )
            }
        }
        DetailsPaletteSection(
            visible = usePalette,
            swatchType = swatchType,
            onSwatchTypeChange = { swatchType = it },
            style = paletteStyle,
            dark = dark,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        ThemeHeader(stringResource(Res.string.theme_section_accessibility))
        ColorBlindSection(
            type = colorBlindType,
            onTypeChange = { colorBlindType = it },
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

@Composable
private fun ThemeHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 24.dp)
    )
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun ThemeSetting(
    handling: NewSettingsHandling,
    isAmoledMode: Boolean,
) {
    var themeSetting by handling.rememberSystemThemeMode()

    PreferenceSetting(
        settingTitle = { Text(stringResource(Res.string.choose_a_theme)) },
        settingIcon = { Icon(Icons.Default.SettingsBrightness, null, modifier = Modifier.fillMaxSize()) },
        summaryValue = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth()
            ) {
                SingleChoiceSegmentedButtonRow {
                    SystemThemeMode.entries.forEachIndexed { index, systemThemeMode ->
                        SegmentedButton(
                            onClick = { themeSetting = systemThemeMode },
                            selected = themeSetting == systemThemeMode,
                            icon = {
                                Icon(
                                    when (systemThemeMode) {
                                        SystemThemeMode.FollowSystem -> Icons.Default.SettingsSystemDaydream
                                        SystemThemeMode.Day -> Icons.Default.LightMode
                                        SystemThemeMode.Night -> Icons.Default.DarkMode
                                    },
                                    null
                                )
                            },
                            label = {
                                Text(
                                    when (systemThemeMode) {
                                        SystemThemeMode.FollowSystem -> "System"
                                        SystemThemeMode.Day -> "Light"
                                        SystemThemeMode.Night -> "Dark"
                                    }
                                )
                            },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = SystemThemeMode.entries.size
                            )
                        )
                    }
                }
            }
        },
    )

    CategoryGroupDefaults.Divider()

    var themeColor by handling.rememberThemeColor()

    ShowMoreSetting(
        settingTitle = { Text("Theme Color") },
        settingIcon = { Icon(Icons.Default.Palette, null, modifier = Modifier.fillMaxSize()) },
        summaryValue = { Text(themeColor.name) },
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .padding(4.dp)
                .fillMaxWidth(),
        ) {
            ThemeColor.entries
                //TODO: For later
                .filter { it != ThemeColor.Custom }
                .forEach {
                    ThemeItem(
                        themeColor = it,
                        onClick = { themeColor = it },
                        selected = it == themeColor,
                        colorScheme = when (it) {
                            ThemeColor.Dynamic -> MaterialTheme.colorScheme
                            ThemeColor.Ugly -> when (themeSetting) {
                                SystemThemeMode.FollowSystem -> if (isSystemInDarkTheme()) UglyDarkColorScheme else UglyLightColorScheme
                                SystemThemeMode.Day -> UglyLightColorScheme
                                SystemThemeMode.Night -> UglyDarkColorScheme
                            }

                            ThemeColor.MyEyes -> when (themeSetting) {
                                SystemThemeMode.FollowSystem -> if (isSystemInDarkTheme()) UglyDarkColorScheme else UglyLightColorScheme
                                SystemThemeMode.Day -> UglyLightColorScheme
                                SystemThemeMode.Night -> UglyDarkColorScheme
                            }

                            else -> rememberDynamicColorScheme(
                                it.seedColor,
                                isDark = when (themeSetting) {
                                    SystemThemeMode.FollowSystem -> isSystemInDarkTheme()
                                    SystemThemeMode.Day -> false
                                    SystemThemeMode.Night -> true
                                },
                                isAmoled = isAmoledMode
                            )
                        }
                    )
                }
        }
    }
}

@Composable
fun AmoledModeSetting(
    isAmoledMode: Boolean,
    onAmoledModeChange: (Boolean) -> Unit,
) {
    SwitchSetting(
        settingTitle = { Text(stringResource(Res.string.amoled_mode)) },
        settingIcon = { Icon(Icons.Default.DarkMode, null, modifier = Modifier.fillMaxSize()) },
        value = isAmoledMode,
        updateValue = onAmoledModeChange
    )
}

@Composable
fun ExpressivenessSetting(handling: NewSettingsHandling) {
    var showExpressiveness by handling.rememberShowExpressiveness()
    SwitchSetting(
        settingTitle = { Text("Show Expressiveness") },
        settingIcon = { Icon(Icons.Default.Animation, null, modifier = Modifier.fillMaxSize()) },
        summaryValue = { Text("Have the animations be expressive!") },
        value = showExpressiveness,
        updateValue = { showExpressiveness = it }
    )
}


