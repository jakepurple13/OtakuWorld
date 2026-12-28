package com.programmersbox.animeworldtv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.material3.dynamicColorScheme

object TvSizes {
    val SafeX = 48.dp
    val SafeY = 28.dp
    val RailClosed = 64.dp
    val RailOpen = 204.dp

    /** Where a page starts when the closed side menu is beside it. */
    val ContentStart = 88.dp
    val PanelWidth = 340.dp
}

/**
 * How big the cards are, in rows and in grids.
 *
 * @param columns how many covers a grid has beside each other. They fit between the menu and the safe area.
 * @param wide a card of Continue watching. The small one isn't lower, or big letters wouldn't fit.
 */
enum class TvCardSize(val columns: Int, val cover: DpSize, val wide: DpSize) {
    Small(8, DpSize(84.dp, 125.dp), DpSize(204.dp, 96.dp)),
    Normal(7, DpSize(98.dp, 146.dp), DpSize(236.dp, 96.dp)),
    Large(6, DpSize(118.dp, 176.dp), DpSize(284.dp, 116.dp)),
}

val LocalCardSize = compositionLocalOf { TvCardSize.Normal }

/** @param seed what the colors are made from. Null for those that aren't, and for the user's own color. */
enum class TvThemeColor(val seed: Color? = null) {
    Crimson,
    Blue(Color.Blue),
    Green(Color.Green),
    Yellow(Color.Yellow),
    Cyan(Color.Cyan),
    Magenta(Color.Magenta),
    Custom,
}

/** What [TvThemeColor.Custom] can be. A list, because picking from one takes the fewest presses. */
enum class TvCustomColor(val color: Color) {
    Coral(Color(0xFFFF7043)),
    Orange(Color(0xFFFF8A00)),
    Amber(Color(0xFFFFC107)),
    Lime(Color(0xFFA4D037)),
    Teal(Color(0xFF00A884)),
    Sky(Color(0xFF29B6F6)),
    Violet(Color(0xFF7C4DFF)),
    Purple(Color(0xFFB455E0)),
    Pink(Color(0xFFFF5FA2)),
}

internal val TvColors = darkColorScheme(
    background = Color(0xFF111016),
    onBackground = Color(0xFFF3EFF4),
    // Panels
    surface = Color(0xFF201E28),
    onSurface = Color(0xFFF3EFF4),
    // The open side menu
    surfaceVariant = Color(0xFF1C1A23),
    // Dim text
    onSurfaceVariant = Color(0xFFC9C2CD),
    // Whatever has focus
    inverseSurface = Color(0xFFF3EFF4),
    inverseOnSurface = Color(0xFF17151C),
    primary = Color(0xFFE12D4B),
    onPrimary = Color.White,
    // The current choice in a list
    primaryContainer = Color(0xFF6B2734),
    onPrimaryContainer = Color(0xFFFFD9DC),
    // Primary soft: the current page in the side menu
    secondary = Color(0xFFFFB2BA),
    // Progress
    tertiary = Color(0xFFFF6D80),
)

/**
 * The colors of the app. Slow the first time, so call it off the main thread.
 *
 * @param custom only for [TvThemeColor.Custom]
 */
fun tvColors(theme: TvThemeColor, custom: Color, amoled: Boolean): ColorScheme {
    val colors = if (theme == TvThemeColor.Crimson) TvColors else colorsFrom(theme.seed ?: custom)
    return if (amoled) colors.copy(background = Color.Black, surfaceVariant = Color.Black) else colors
}

private fun colorsFrom(seed: Color): ColorScheme {
    val made = dynamicColorScheme(
        seedColor = seed,
        isDark = true,
        isAmoled = false,
        style = PaletteStyle.Vibrant,
        // In the newer ones the containers are too bright for the text of a row
        specVersion = ColorSpec.SpecVersion.SPEC_2021,
    )
    return darkColorScheme(
        background = made.background,
        onBackground = made.onBackground,
        surface = made.surfaceContainer,
        onSurface = made.onSurface,
        surfaceVariant = made.surfaceContainerLow,
        onSurfaceVariant = made.onSurfaceVariant,
        inverseSurface = made.inverseSurface,
        inverseOnSurface = made.background,
        // The strong one of the two. The other is so light that a main button would look like one that has focus.
        // As light as white text allows, or it would be hard to see on the colors of a cover.
        primary = generateSequence(0f) { it + .02f }.map { lerp(made.inversePrimary, made.primary, it) }.takeWhile { it.luminance() <= .18f }.last(),
        onPrimary = Color.White,
        // A little darker, for the dimmed text in a row with the current choice
        primaryContainer = lerp(made.primaryContainer, made.background, .2f),
        onPrimaryContainer = made.onPrimaryContainer,
        secondary = made.primary,
        tertiary = made.primary,
    )
}

/** Every TV screen needs this around it: how it looks, and what lets a panel give focus back. */
@Composable
fun TvTheme(
    colors: ColorScheme = TvColors,
    cardSize: TvCardSize = TvCardSize.Normal,
    colorVision: TvColorVision = remember { TvColorVision() },
    content: @Composable () -> Unit,
) {
    val focusTracker = remember { TvFocusTracker() }
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(
            LocalCardSize provides cardSize,
            LocalColorVision provides colorVision,
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalTvFocusTracker provides focusTracker,
            content = content,
        )
    }
}
