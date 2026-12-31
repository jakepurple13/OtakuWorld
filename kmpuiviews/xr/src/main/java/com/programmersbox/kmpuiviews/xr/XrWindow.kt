package com.programmersbox.kmpuiviews.xr

import androidx.activity.ComponentActivity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.xr.compose.platform.SpatialConfiguration
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionCreateSuccess
import androidx.xr.runtime.math.IntSize2d
import androidx.xr.scenecore.SpatialCapability
import androidx.xr.scenecore.scene

/** The size that Home Space gives a new window. */
private val UsualWindow = DpSize(1024.dp, 640.dp)

/**
 * For an activity without spatial UI of its own that opens over another one. In Full Space it would get the size that the
 * other one gave its window, however small that is.
 */
fun ComponentActivity.useUsualWindowSize() {
    if (!SpatialConfiguration.hasXrSpatialFeature(this)) return
    val scene = (Session.create(this) as? SessionCreateSuccess)?.session?.scene ?: return
    if (SpatialCapability.SPATIAL_UI !in scene.spatialCapabilities) return
    scene.mainPanelEntity.sizeInPixels = with(Density(this)) {
        IntSize2d(UsualWindow.width.roundToPx(), UsualWindow.height.roundToPx())
    }
}
