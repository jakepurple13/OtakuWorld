package com.programmersbox.kmpuiviews.xr

import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.xr.compose.platform.LocalSession
import androidx.xr.runtime.Session
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.SpatialEnvironment
import androidx.xr.scenecore.SpatialEnvironment.SpatialEnvironmentPreference
import androidx.xr.scenecore.scene
import com.programmersbox.kmpuiviews.spatial.SurroundingsEnvironment
import com.programmersbox.kmpuiviews.spatial.applySurroundings
import com.programmersbox.kmpuiviews.spatial.xrSurroundings
import com.programmersbox.kmpuiviews.utils.OtakuLogger
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.io.path.Path

/** Each app has its own scene here, in its assets. `scripts/xr/make_scenes.py` writes them. */
private const val ScenePath = "xr/surroundings.glb"

/** Shows the saved surroundings. Only for Full Space: leaving it gives the system its environment back. */
@Composable
internal fun XrSurroundings() {
    val session = LocalSession.current ?: return
    val activity = LocalActivity.current as ComponentActivity
    LaunchedEffect(session, activity) {
        // The saved choice itself, because the controller's says "My room" until it has been read.
        applySurroundings(xrSurroundings.asFlow(), SceneCoreEnvironment(session, activity))
    }
}

private class SceneCoreEnvironment(
    private val session: Session,
    private val activity: ComponentActivity,
) : SurroundingsEnvironment<GltfModel> {
    private val environment = session.scene.spatialEnvironment

    // SceneCore has to be called on the main thread, and reads the file on its own.
    override suspend fun load(): GltfModel? = try {
        GltfModel.create(session, Path(ScenePath))
    } catch (e: Exception) {
        // SceneCore also throws a CancellationException when it gives up by itself.
        currentCoroutineContext().ensureActive()
        OtakuLogger.w("XrSurroundings", "Can't load $ScenePath, showing the system's environment", e)
        null
    }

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

    override fun clear() {
        environment.preferredSpatialEnvironment = null
        environment.preferredPassthroughOpacity = SpatialEnvironment.NO_PASSTHROUGH_OPACITY_PREFERENCE
    }

    override fun release(scene: GltfModel) {
        // SceneCore puts a new scene up in a later message, and crashes if the model is closed before that.
        Handler(Looper.getMainLooper()).post {
            // A destroyed activity has already freed everything.
            if (!activity.isDestroyed) scene.close()
        }
    }
}
