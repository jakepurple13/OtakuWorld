package com.programmersbox.kmpuiviews.theme.peel

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.max

private fun List<Offset>.toPath(): Path = Path().apply {
    if (isEmpty()) return@apply
    moveTo(first().x, first().y)
    for (i in 1 until size) lineTo(this@toPath[i].x, this@toPath[i].y)
    close()
}

/** Draws the old-screen snapshot peeling away from the top-end corner over the content. */
fun Modifier.peelOverlay(controller: PeelController<*>, oldColors: ColorScheme?): Modifier =
    drawWithContent {
        drawContent()
        val overlay = controller.overlay ?: return@drawWithContent
        val progress = controller.progress
        val rtl = layoutDirection == LayoutDirection.Rtl
        val shapes = peelShapes(size, progress, rtl)

        clipPath(shapes.remaining.toPath()) { drawImage(overlay) }

        if (shapes.flap.size < 3) return@drawWithContent
        val flapPath = shapes.flap.toPath()
        val flapAlpha = 1f - max(0f, (progress - 0.9f) / 0.1f)

        val shadowDx = (if (rtl) 6.dp else (-6).dp).toPx()
        translate(left = shadowDx, top = 8.dp.toPx()) {
            drawPath(flapPath, Color.Black, alpha = 0.2f * flapAlpha)
        }
        if (oldColors != null) {
            drawPath(
                flapPath,
                Brush.linearGradient(
                    listOf(oldColors.surfaceContainerHighest, oldColors.surfaceContainerLow),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
                alpha = flapAlpha,
            )
        }
    }
