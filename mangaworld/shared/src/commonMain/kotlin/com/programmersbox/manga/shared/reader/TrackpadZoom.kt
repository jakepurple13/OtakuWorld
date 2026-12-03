package com.programmersbox.manga.shared.reader

import androidx.compose.ui.Modifier
import net.engawapg.lib.zoomable.ZoomState

/**
 * Desktop only: Nucleus 3 sends trackpad pinch and Ctrl+wheel as Scale events and phased two-finger scrolling as Pan,
 * none of which the zoomable library reads. Place before `zoomableWithScroll` so positions are in its coordinates.
 */
internal expect fun Modifier.trackpadZoom(zoomState: ZoomState): Modifier

private const val PAN_ZOOM_RATE = -0.003f
private const val MIN_PAN_ZOOM = 0.9f
private const val MAX_PAN_ZOOM = 1.1f

/** Scale to ask the zoom state for after a pinch step of [factor] (multiplicative), within 1..[maxScale]. */
internal fun pinchTargetScale(current: Float, factor: Float, maxScale: Float): Float =
    (current * factor).coerceIn(1f, maxScale)

/** Per-step zoom factor for a Cmd/Ctrl + two-finger pan of [panY] px; scrolling up (negative) zooms in. */
internal fun panZoomFactor(panY: Float): Float = (1f + panY * PAN_ZOOM_RATE).coerceIn(MIN_PAN_ZOOM, MAX_PAN_ZOOM)
