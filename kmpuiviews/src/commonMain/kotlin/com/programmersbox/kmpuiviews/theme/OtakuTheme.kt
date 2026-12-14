package com.programmersbox.kmpuiviews.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.animateFloatAsState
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
import com.programmersbox.kmpuiviews.theme.colorvision.ColorVisionMatrix
import com.programmersbox.kmpuiviews.theme.colorvision.LocalColorVisionMatrix
import com.programmersbox.kmpuiviews.theme.colorvision.LocalColorVisionModifier
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionRenderEffect
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionSupported
import com.programmersbox.kmpuiviews.theme.peel.PeelController
import com.programmersbox.kmpuiviews.theme.peel.colorKey
import com.programmersbox.kmpuiviews.theme.peel.peelOverlay
import io.kamel.core.ExperimentalKamelApi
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

    val colorVisionType by settingsHandling.rememberColorBlindType()
    val colorVisionMode by settingsHandling.rememberColorVisionMode()
    val colorVisionStrength by settingsHandling.rememberColorVisionStrength()
    val animatedStrength by animateFloatAsState(colorVisionStrength)
    val colorVisionMatrix = remember(colorVisionType, colorVisionMode, animatedStrength) {
        if (colorVisionSupported()) ColorVisionMatrix.of(colorVisionType, colorVisionMode, animatedStrength) else null
    }
    val colorVisionModifier = remember(colorVisionMatrix) {
        colorVisionMatrix
            ?.let(::colorVisionRenderEffect)
            ?.let { effect -> Modifier.graphicsLayer { renderEffect = effect } }
            ?: Modifier
    }

    // Color vision is outermost so both the peel snapshot and its overlay are filtered.
    val peelModifier = colorVisionModifier
        .peelOverlay(controller, oldColors)
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }

    MaterialExpressiveTheme(
        colorScheme = controller.displayed,
        motionScheme = if (settingsHandling.rememberShowExpressiveness().value)
            MotionScheme.expressive()
        else
            MotionScheme.standard(),
    ) {
        CompositionLocalProvider(
            LocalColorVisionMatrix provides colorVisionMatrix,
            LocalColorVisionModifier provides colorVisionModifier,
        ) {
            if (wrapContent) {
                Box(Modifier.fillMaxSize().then(peelModifier)) { content() }
            } else {
                CompositionLocalProvider(LocalThemePeelModifier provides peelModifier) { content() }
            }
        }
    }
}
