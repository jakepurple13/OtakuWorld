package com.programmersbox.animeworldtv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.ColorVisionMode
import com.programmersbox.kmpuiviews.theme.colorvision.ColorVisionMatrix
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionRenderEffect

/** The phone's color vision setting, for [ColorVisionBox]. */
@Stable
class TvColorVision {
    /** Null while it is off, or needs a newer Android. */
    var effect by mutableStateOf<RenderEffect?>(null)
        private set

    /** What [effect] does. */
    internal var matrix: FloatArray? = null
        private set

    /** How many videos are on the screen. More than one only while one page takes the place of another. */
    private var videos by mutableIntStateOf(0)

    internal val hasVideo get() = videos > 0

    fun update(type: ColorBlindnessType, mode: ColorVisionMode, strength: Float) {
        val matrix = ColorVisionMatrix.of(type, mode, strength)
        this.matrix = matrix
        effect = matrix?.let(::colorVisionRenderEffect)
    }

    internal fun effectFor(overVideo: Boolean) = effect.takeIf { hasVideo == overVideo }

    /** Takes the effect off everything that isn't in a [ColorVisionBox] over the video. For as long as this is composed. */
    @Composable
    fun LeaveOutVideo() = DisposableEffect(this) {
        videos++
        onDispose { videos-- }
    }
}

val LocalColorVision = staticCompositionLocalOf<TvColorVision> { error("Put TvTheme around this screen") }

/**
 * Changes the colors of [content] for the user's color vision. Without an effect it is only a box.
 *
 * A video is drawn on a surface of its own, behind the window. In a layer with an effect it would turn black. So while one
 * is on the screen the box around the whole app does nothing, and those with [overVideo] do it instead, for what is drawn
 * over the video.
 */
@Composable
fun ColorVisionBox(overVideo: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val effect = LocalColorVision.current.effectFor(overVideo)
    Box(if (effect == null) modifier else modifier.graphicsLayer { renderEffect = effect }, content = content)
}
