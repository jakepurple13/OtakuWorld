package com.programmersbox.kmpuiviews.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.material3.ktx.animateColorScheme
import com.materialkolor.material3.rememberDynamicColorScheme
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.SystemThemeMode
import com.programmersbox.datastore.ThemeColor
import com.programmersbox.datastore.rememberSwatchStyle
import com.programmersbox.kmpuiviews.createColorScheme
import com.programmersbox.kmpuiviews.utils.seedColor

@Composable
fun generateColorScheme(
    settingsHandling: NewSettingsHandling,
    animate: Boolean = true,
): ColorScheme {
    val isAmoledMode by settingsHandling.rememberIsAmoledMode()
    val isExpressive by settingsHandling.rememberShowExpressiveness()
    val themeSetting by settingsHandling.rememberSystemThemeMode()
    val themeColor by settingsHandling.rememberThemeColor()
    val swatchStyle by rememberSwatchStyle()
    val darkTheme = when (themeSetting) {
        SystemThemeMode.FollowSystem -> isSystemInDarkTheme()
        SystemThemeMode.Day -> false
        SystemThemeMode.Night -> true
    }

    val colorScheme = themeColorScheme(
        themeColor = themeColor,
        dark = darkTheme,
        amoled = isAmoledMode,
        expressive = isExpressive,
        style = swatchStyle,
    )

    if (!animate) return colorScheme

    return animateColorScheme(remember(isAmoledMode, isExpressive, themeColor, themeSetting, colorScheme) { colorScheme })
}

@Composable
fun themeColorScheme(
    themeColor: ThemeColor,
    dark: Boolean,
    amoled: Boolean,
    expressive: Boolean,
    style: PaletteStyle,
): ColorScheme = when (themeColor) {
    ThemeColor.Dynamic -> {
        createColorScheme(dark, expressive).let {
            if (amoled && dark) {
                it.copy(
                    surface = Color.Black,
                    onSurface = Color.White,
                    background = Color.Black,
                    onBackground = Color.White,
                )
            } else {
                it
            }
        }
    }

    ThemeColor.Ugly -> if (dark) FullyUglyDarkColorScheme else FullyUglyLightColorScheme
    ThemeColor.MyEyes -> if (dark) UglyDarkColorScheme else UglyLightColorScheme

    else -> rememberDynamicColorScheme(
        seedColor = themeColor.seedColor,
        isAmoled = amoled,
        isDark = dark,
        style = style,
        specVersion = ColorSpec.SpecVersion.SPEC_2025
    )
}
