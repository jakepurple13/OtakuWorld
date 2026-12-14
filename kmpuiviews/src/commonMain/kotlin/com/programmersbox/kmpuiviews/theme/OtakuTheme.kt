package com.programmersbox.kmpuiviews.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.NewSettingsHandling.Companion.COLOR_VISION_STRENGTH_DEFAULT
import com.programmersbox.kmpuiviews.theme.colorvision.ColorVisionMatrix
import com.programmersbox.kmpuiviews.theme.colorvision.LocalColorVisionMatrix
import com.programmersbox.kmpuiviews.theme.colorvision.LocalColorVisionModifier
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionRenderEffect
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionSupported
import com.programmersbox.kmpuiviews.theme.peel.PeelController
import com.programmersbox.kmpuiviews.theme.peel.colorKey
import com.programmersbox.kmpuiviews.theme.peel.peelOverlay
import io.kamel.core.ExperimentalKamelApi
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

internal const val LaunchSettleMillis = 600

/** Peel modifier for hosts that opt out of the wrapper Box (see `wrapContent`). Default is a no-op. */
val LocalThemePeelModifier = staticCompositionLocalOf<Modifier> { Modifier }

@OptIn(KoinExperimentalAPI::class, ExperimentalKamelApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OtakuMaterialTheme(
    settingsHandling: NewSettingsHandling,
    wrapContent: Boolean = true,
    content: @Composable () -> Unit,
) {
    val target = generateColorScheme(settingsHandling, animate = false)
    val latestTarget by rememberUpdatedState(target)
    val key = target.colorKey()
    val layer = rememberGraphicsLayer()
    val controller = remember { PeelController(target) { layer.toImageBitmap() } }
    var oldColors by remember { mutableStateOf<ColorScheme?>(null) }
    val start = remember { TimeSource.Monotonic.markNow() }

    LaunchedEffect(key) {
        if (key == controller.displayed.colorKey()) return@LaunchedEffect
        val newColors = latestTarget
        // Stored settings arrive just after launch; apply them without a peel.
        if (start.elapsedNow() < LaunchSettleMillis.milliseconds) {
            controller.snapTo(newColors)
            return@LaunchedEffect
        }
        oldColors = controller.displayed
        controller.change(newColors) { onFrame ->
            Animatable(0f).animateTo(1f, tween(1000, easing = EaseInOutCubic)) { onFrame(value) }
        }
    }

    val colorVisionType = settingsHandling.rememberColorBlindType()
    val colorVisionMode = settingsHandling.rememberColorVisionMode()
    val animatedStrength = remember { Animatable(COLOR_VISION_STRENGTH_DEFAULT) }
    // Collected from the store, not read in composition: live slider saves must not recompose the theme.
    LaunchedEffect(settingsHandling) {
        settingsHandling.preferences.data
            .map { it.colorVisionStrength ?: COLOR_VISION_STRENGTH_DEFAULT }
            .distinctUntilChanged()
            .collectLatest { strength ->
                // Stored settings arrive just after launch (after the default); snap so the tint doesn't ramp on start.
                if (start.elapsedNow() < LaunchSettleMillis.milliseconds) {
                    animatedStrength.snapTo(strength)
                } else {
                    animatedStrength.animateTo(strength)
                }
            }
    }
    // Read as States so strength frames only redraw the layer below, never recompose the theme.
    val colorVisionMatrix = remember(colorVisionType, colorVisionMode) {
        derivedStateOf {
            if (colorVisionSupported()) {
                ColorVisionMatrix.of(colorVisionType.value, colorVisionMode.value, animatedStrength.value)
            } else {
                null
            }
        }
    }
    val colorVisionEffect = remember(colorVisionMatrix) {
        derivedStateOf { colorVisionMatrix.value?.let(::colorVisionRenderEffect) }
    }
    // One stable instance: null effect means no RenderEffect is set.
    val colorVisionModifier = remember(colorVisionEffect) {
        Modifier.graphicsLayer { renderEffect = colorVisionEffect.value }
    }

    // Color vision is outermost so both the peel snapshot and its overlay are filtered.
    // Remembered so the static LocalThemePeelModifier keeps its identity until a dependency changes.
    val peelModifier = remember(colorVisionModifier, controller, oldColors, layer) {
        colorVisionModifier
            .peelOverlay(controller, oldColors)
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
    }

    MaterialExpressiveTheme(
        colorScheme = controller.displayed,
        motionScheme = if (settingsHandling.rememberShowExpressiveness().value)
            MotionScheme.expressive()
        else
            MotionScheme.standard(),
    ) {
        ColorVisionLocals(colorVisionMatrix, colorVisionModifier) {
            if (wrapContent) {
                Box(Modifier.fillMaxSize().then(peelModifier)) { content() }
            } else {
                CompositionLocalProvider(LocalThemePeelModifier provides peelModifier) { content() }
            }
        }
    }
}

// Reads the animated matrix in its own scope, so strength frames recompose only this provider and the
// readers of LocalColorVisionMatrix, not the theme or its content.
@Composable
private fun ColorVisionLocals(
    matrix: State<FloatArray?>,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalColorVisionMatrix provides matrix.value,
        LocalColorVisionModifier provides modifier,
        content = content,
    )
}
