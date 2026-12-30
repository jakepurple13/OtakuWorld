package com.programmersbox.kmpuiviews.xr

import android.annotation.SuppressLint
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.IntSize
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.subspace.SceneCoreEntity
import androidx.xr.compose.subspace.SceneCoreEntitySizeAdapter
import androidx.xr.compose.subspace.SubspaceComposable
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.unit.IntVolumeSize
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.runtime.math.IntSize2d
import androidx.xr.scenecore.ExperimentalSurfaceEntityPixelDimensionsApi
import androidx.xr.scenecore.PixelDensity
import androidx.xr.scenecore.SurfaceEntity
import androidx.xr.scenecore.scene

/**
 * A flat screen for video, as large in space as [modifier] says. The surface always has [pixels] pixels, whatever its
 * size in space, and stretches the picture to its own shape. `SpatialExternalSurface` can't be given a size in pixels.
 * Size it with `requiredWidth` and `requiredHeight`: a Subspace limits `width` and `height` to what the system recommends.
 *
 * @param onCreated Gets the surface once it has its pixels, and the same surface again when [pixels] changes.
 * @param onDestroyed The surface is still valid during the call.
 */
@OptIn(ExperimentalSurfaceEntityPixelDimensionsApi::class)
@Composable
@SubspaceComposable
fun XrVideoSurface(
    pixels: IntSize,
    modifier: SubspaceModifier,
    onCreated: (Surface, IntSize) -> Unit,
    onDestroyed: (Surface) -> Unit,
) {
    val session = checkNotNull(LocalSession.current) { "A video surface needs a Subspace" }
    val entity = remember(session) {
        SurfaceEntity.create(
            session = session,
            stereoMode = SurfaceEntity.StereoMode.MONO,
            parent = session.scene.activitySpace,
        )
    }
    val surface = remember(entity) { entity.getSurface() }
    val alpha = LocalSceneAlpha.current
    val currentOnCreated by rememberUpdatedState(onCreated)
    val currentOnDestroyed by rememberUpdatedState(onDestroyed)

    SceneCoreEntity(
        factory = { entity },
        modifier = modifier,
        update = { it.fade(alpha) },
        sizeAdapter = remember(session) { QuadSizeAdapter(session.scene.virtualPixelDensity) },
    )

    DisposableEffect(entity) {
        onDispose {
            currentOnDestroyed(surface)
            // XR Compose only detaches the entity, and its surface would stay in memory.
            entity.dispose()
        }
    }
    DisposableEffect(entity, pixels) {
        // The pixels come first. A paused player with effects shows a single color otherwise.
        entity.setSurfacePixelDimensions(IntSize2d(pixels.width, pixels.height))
        currentOnCreated(surface, pixels)
        onDispose { }
    }
}

/**
 * SceneCore 1.1.0-alpha03 ignores the alpha of a surface. Soft edges wider than half the picture reach over its middle and
 * make all of it fainter, and at [HiddenFeather] nothing is left. The documented range ends at 0.5, so the surface is also
 * turned off at the end, in case a headset doesn't go further.
 */
@SuppressLint("Range")
private fun SurfaceEntity.fade(alpha: Float) {
    val feather = HiddenFeather * (1 - alpha.coerceIn(0f, 1f))
    edgeFeatheringParams = SurfaceEntity.EdgeFeatheringParams.RectangleFeather(feather, feather)
    setEnabled(alpha > 0f)
}

private const val HiddenFeather = 3f

private class QuadSizeAdapter(private val density: PixelDensity) : SceneCoreEntitySizeAdapter<SurfaceEntity> {
    override fun onLayoutSizeChanged(entity: SurfaceEntity, size: IntVolumeSize) {
        entity.shape = SurfaceEntity.Shape.Quad(
            FloatSize2d(size.width / density.pixelsPerMeter, size.height / density.pixelsPerMeter)
        )
    }
}
