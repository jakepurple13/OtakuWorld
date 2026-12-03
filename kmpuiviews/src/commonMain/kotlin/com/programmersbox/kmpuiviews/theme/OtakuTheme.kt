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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.theme.peel.PeelController
import com.programmersbox.kmpuiviews.theme.peel.peelOverlay
import io.kamel.core.ExperimentalKamelApi
import org.koin.core.annotation.KoinExperimentalAPI

@OptIn(KoinExperimentalAPI::class, ExperimentalKamelApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OtakuMaterialTheme(
    settingsHandling: NewSettingsHandling,
    content: @Composable () -> Unit,
) {
    val target = generateColorScheme(settingsHandling, animate = false)
    val layer = rememberGraphicsLayer()
    val controller = remember { PeelController(target) { layer.toImageBitmap() } }
    var oldColors by remember { mutableStateOf<ColorScheme?>(null) }

    LaunchedEffect(target) {
        if (target == controller.displayed) return@LaunchedEffect
        oldColors = controller.displayed
        controller.change(target) { onFrame ->
            Animatable(0f).animateTo(1f, tween(1000, easing = EaseInOutCubic)) { onFrame(value) }
        }
    }

    MaterialExpressiveTheme(
        colorScheme = controller.displayed,
        motionScheme = if (settingsHandling.rememberShowExpressiveness().value)
            MotionScheme.expressive()
        else
            MotionScheme.standard(),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .peelOverlay(controller, oldColors)
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                }
        ) {
            content()
        }
    }
}
