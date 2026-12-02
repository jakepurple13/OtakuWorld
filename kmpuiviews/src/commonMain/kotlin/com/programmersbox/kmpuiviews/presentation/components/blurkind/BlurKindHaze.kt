package com.programmersbox.kmpuiviews.presentation.components.blurkind

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.datastore.NewSettingsHandling
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.rememberHazeState
import org.koin.compose.koinInject
import kotlin.math.abs

/** Slider round-trips drift, so "matches the material" is compared with this tolerance. */
internal const val TOLERANCE = 0.005f

@Composable
fun rememberBlurKindHazeState(
    dataStore: NewSettingsHandling = koinInject(),
): BlurKindHazeState {
    val useProgressive by dataStore.rememberUseProgressive()
    val options by remember { hazeBlurOptions }
        .asFlow()
        .collectAsStateWithLifecycle(HazeBlurOptionsInfo())
    val material = HazeMaterialCatalog.byId(options.materialId)
    val base = rememberHazeMaterialStyle(material.id)
    val tint = tintColor(material.tintSource)
    val hazeState = rememberHazeState()

    val hazeStyle = remember(base, options, material, tint) {
        base.then {
            blurRadius(options.blurRadius.dp)
            noiseFactor(options.noise)
            alpha(options.opacity)
            if (abs(options.tint - material.tint) > TOLERANCE) {
                colorEffects(listOf(HazeColorEffect.tint(tint.copy(alpha = options.tint))))
            }
        }
    }

    return remember(
        hazeState,
        hazeStyle,
        useProgressive,
        options,
    ) {
        BlurKindHazeState(
            hazeState = hazeState,
            hazeStyle = hazeStyle,
            useProgressive = useProgressive,
            options = options,
        )
    }
}

/**
 * Represents the state configuration for applying a blur effect with haze.
 *
 * @property hazeState Describes the haze parameters such as intensity or behavior within the blur effect.
 * @property hazeStyle Defines the visual style of the haze effect, controlling its appearance.
 * @property useProgressive Indicates whether the blur effect should be applied progressively.
 * @property options The material, radius, tint, noise, opacity, fade and quality the style was built from.
 */
@Stable
class BlurKindHazeState(
    val hazeState: HazeState,
    val hazeStyle: HazeBlurStyle,
    val useProgressive: Boolean,
    val options: HazeBlurOptionsInfo = HazeBlurOptionsInfo(),
) {
    /** Fade for a bar's edge, strong at the top when [strongAtTop]. Null when progressive blur is off. */
    fun progressive(strongAtTop: Boolean): HazeProgressive? =
        if (useProgressive) progressiveFor(options, strongAtTop) else null
}
