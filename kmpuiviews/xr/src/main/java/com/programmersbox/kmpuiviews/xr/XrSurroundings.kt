package com.programmersbox.kmpuiviews.xr

import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.xr.compose.platform.LocalSession
import androidx.xr.runtime.Session
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.SpatialEnvironment
import androidx.xr.scenecore.SpatialEnvironment.SpatialEnvironmentPreference
import androidx.xr.scenecore.scene
import com.programmersbox.kmpuiviews.spatial.PausedOpacity
import com.programmersbox.kmpuiviews.spatial.SpatialSlots
import com.programmersbox.kmpuiviews.spatial.SurroundingsEnvironment
import com.programmersbox.kmpuiviews.spatial.applySurroundings
import com.programmersbox.kmpuiviews.spatial.roomLight
import com.programmersbox.kmpuiviews.spatial.xrDimWhileWatching
import com.programmersbox.kmpuiviews.spatial.xrSurroundings
import com.programmersbox.kmpuiviews.utils.OtakuLogger
import kotlin.io.path.Path

/** Each app has its own scene here, in its assets. `scripts/xr/make_scenes.py` writes them. */
private const val ScenePath = "xr/surroundings.glb"

/**
 * Shows the saved surroundings, darker while an episode of [slots] plays. Only for Full Space: leaving it gives the
 * system its environment back.
 */
@Composable
internal fun XrSurroundings(slots: SpatialSlots) {
    val session = LocalSession.current ?: return
    val activity = LocalActivity.current as ComponentActivity
    LaunchedEffect(session, activity, slots) {
        // The saved choice itself, because the controller's says "My room" until it has been read.
        applySurroundings(
            choices = xrSurroundings.asFlow(),
            environment = SceneCoreEnvironment(session, activity),
            light = roomLight(xrDimWhileWatching.asFlow(), snapshotFlow { slots.isPlaying }),
        )
    }
}

private class SceneCoreEnvironment(
    private val session: Session,
    private val activity: ComponentActivity,
) : SurroundingsEnvironment<GltfModel> {
    // Read for each call, because it can throw too and only the calls are guarded.
    private val environment get() = session.scene.spatialEnvironment

    // SceneCore has to be called on the main thread, and reads the file on its own.
    override suspend fun load(): GltfModel = GltfModel.create(session, Path(ScenePath))

    /**
     * A scene that was up stays, fully hidden behind the room. Taking it down here would show the system's own
     * environment for a second in between.
     */
    override fun showRoom() {
        environment.preferredPassthroughOpacity = 1f
    }

    override fun showScene(scene: GltfModel?) {
        environment.preferredSpatialEnvironment = scene?.let { SpatialEnvironmentPreference(null, it) }
        environment.preferredPassthroughOpacity = 0f
    }

    /** Set even if nothing else was up: without an environment of the app the system shows its own instead of black. */
    override fun showDimmableRoom() {
        environment.preferredSpatialEnvironment = SpatialEnvironmentPreference(null, null)
        environment.preferredPassthroughOpacity = PausedOpacity
    }

    override fun dimRoom(opacity: Float) {
        environment.preferredPassthroughOpacity = opacity
    }

    /** The room first and each on its own, so that it doesn't stay dark if the other one fails. */
    override fun clear() {
        try {
            environment.preferredPassthroughOpacity = SpatialEnvironment.NO_PASSTHROUGH_OPACITY_PREFERENCE
        } finally {
            environment.preferredSpatialEnvironment = null
        }
    }

    override fun release(scene: GltfModel) {
        // SceneCore puts a new scene up in a later message, and crashes if the model is closed before that.
        Handler(Looper.getMainLooper()).post {
            // A destroyed activity has already freed everything.
            if (activity.isDestroyed) return@post
            try {
                scene.close()
            } catch (e: Exception) {
                OtakuLogger.w("Surroundings", "Can't close the scene", e)
            }
        }
    }
}
