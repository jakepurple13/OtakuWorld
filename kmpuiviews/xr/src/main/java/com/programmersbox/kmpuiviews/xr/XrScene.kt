package com.programmersbox.kmpuiviews.xr

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiComposable
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.SubspaceComposable
import androidx.xr.compose.subspace.layout.SubspaceModifier
import com.programmersbox.kmpuiviews.spatial.ignoreInput
import com.programmersbox.kmpuiviews.theme.colorvision.LocalColorVisionModifier

/** What a screen draws in space itself, next to the bars and panels of `SpatialLayout`. */
@Stable
interface XrScene {
    /**
     * Draws [content] around the center of the app window while it is composed. The latest registration wins. The center
     * stays where it is when the window is lowered.
     */
    @Composable
    fun Content(content: @Composable @SubspaceComposable () -> Unit)
}

/** Null outside Full Space. */
val LocalXrScene: ProvidableCompositionLocal<XrScene?> = staticCompositionLocalOf { null }

/** One registration. The instance lasts as long as the registration, so it can key what is drawn. */
@Stable
internal class SceneContent(locals: CompositionLocalContext, content: @Composable @SubspaceComposable () -> Unit) {
    var locals by mutableStateOf(locals)
    var content by mutableStateOf(content)
}

/** Registers scenes in the order in which their screens enter the composition. */
@Stable
internal class RegisteringXrScene : XrScene {
    private val scenes = mutableStateListOf<SceneContent>()

    val latest: SceneContent? get() = scenes.lastOrNull()

    @Composable
    override fun Content(content: @Composable @SubspaceComposable () -> Unit) {
        val locals = currentCompositionLocalContext
        val scene = remember { SceneContent(locals, content) }
        scene.locals = locals
        scene.content = content
        DisposableEffect(scene) {
            scenes.add(scene)
            onDispose { scenes.remove(scene) }
        }
    }
}

/** Whether the scene's screen is gone and the scene is only here to fade. */
internal val LocalSceneLeaving = compositionLocalOf { false }

/** How far the scene has faded in. Its panels follow on their own, but a video surface has to do it itself. */
internal val LocalSceneAlpha = compositionLocalOf { 1f }

/**
 * A flat panel for scene content. Its content is disposed when it leaves, like a side panel's. It has no background, and
 * its content fills it. Size it with `requiredWidth` and `requiredHeight`: a Subspace limits `width` and `height` to what
 * the system recommends.
 */
@Composable
@SubspaceComposable
fun XrScenePanel(modifier: SubspaceModifier, content: @Composable @UiComposable () -> Unit) {
    val host = rememberPanelHost()
    val locals = currentCompositionLocalContext
    val leaving = LocalSceneLeaving.current
    SpatialPanel(modifier) {
        PanelContent(host, locals) {
            Box(
                modifier = Modifier.fillMaxSize().ignoreInput(leaving).then(LocalColorVisionModifier.current),
                propagateMinConstraints = true,
            ) { content() }
        }
    }
}
