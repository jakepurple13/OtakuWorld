package com.programmersbox.kmpuiviews.spatial

import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

enum class SpatialEdge { Start, Top, Bottom }

/** What a screen floats around the app window. The latest registration wins. */
interface SpatialLayout {
    /** Floats a bar off one edge of the app window. */
    @Composable
    fun FloatingBar(edge: SpatialEdge, content: @Composable () -> Unit)

    /**
     * Sizes the app window and adds a panel on either side of it, as tall as the window. All three sit [lowered] below
     * the center, which makes room for something above them.
     */
    @Composable
    fun Panels(
        main: DpSize,
        start: (@Composable () -> Unit)? = null,
        end: (@Composable () -> Unit)? = null,
        sideWidth: Dp = 360.dp,
        lowered: Dp = 0.dp,
    )

    /** Says that an episode is open, and whether it plays or is about to. The room may get darker for it. */
    @Composable
    fun Watching(isPlaying: Boolean)
}

/** Null means "draw the screen as today". */
val LocalSpatialLayout = staticCompositionLocalOf<SpatialLayout?> { null }

/** Expanded in Full Space, so narrow windows never pick the phone layout. */
@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
fun spatialWindowSize(actual: WindowSizeClass, layout: SpatialLayout?): WindowSizeClass =
    if (layout == null) actual
    else WindowSizeClass.calculateFromSize(
        size = DpSize.Zero,
        // A size below every supported class gets the smallest one, which is the only one here.
        supportedWidthSizeClasses = setOf(WindowWidthSizeClass.Expanded),
        supportedHeightSizeClasses = setOf(actual.heightSizeClass),
    )
