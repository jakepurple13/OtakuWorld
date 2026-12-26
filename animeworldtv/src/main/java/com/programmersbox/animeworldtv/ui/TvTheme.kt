package com.programmersbox.animeworldtv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

object TvSizes {
    val SafeX = 48.dp
    val SafeY = 28.dp
    val RailClosed = 64.dp
    val RailOpen = 204.dp

    /** Where a page starts when the closed side menu is beside it. */
    val ContentStart = 88.dp
    val PanelWidth = 340.dp
    val CoverWidth = 98.dp
    val CoverHeight = 146.dp
    val WideCardWidth = 236.dp
    val WideCardHeight = 96.dp
}

private val TvColors = darkColorScheme(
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

/** Every TV screen needs this around it: the colors, and what lets a panel give focus back. */
@Composable
fun TvTheme(content: @Composable () -> Unit) {
    val focusTracker = remember { TvFocusTracker() }
    MaterialTheme(colorScheme = TvColors) {
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalTvFocusTracker provides focusTracker,
            content = content,
        )
    }
}
