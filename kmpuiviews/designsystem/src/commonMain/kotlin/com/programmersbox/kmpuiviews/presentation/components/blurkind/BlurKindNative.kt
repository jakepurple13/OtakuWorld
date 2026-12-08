package com.programmersbox.kmpuiviews.presentation.components.blurkind

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier.Node
import com.programmersbox.datastore.NewSettingsHandling
import org.koin.compose.koinInject
import kotlin.math.ceil

@Composable
fun rememberBlurKindNativeState(
    dataStore: NewSettingsHandling = koinInject(),
    tintColor: Color,
): BlurKindNativeState {
    val progressive by dataStore.rememberNativeBlurProgressive()
    val radius by dataStore.rememberNativeBlurRadius()
    val fade by dataStore.rememberNativeBlurFade()
    val tint by dataStore.rememberNativeBlurTint()
    val sourceLayer = rememberGraphicsLayer()

    return remember(sourceLayer, progressive, radius, fade, tint, tintColor) {
        BlurKindNativeState(
            sourceLayer = sourceLayer,
            progressive = progressive,
            radius = radius,
            fade = fade,
            tint = tint,
            tintColor = tintColor,
        )
    }
}

/**
 * State for [com.programmersbox.datastore.BlurKind.Native]: a backdrop blur built on Compose's
 * [BlurRadiusSpec].
 *
 * The source records its content into [sourceLayer]; each sink redraws that layer, offset to its
 * own position, through the spec's [RenderEffect]. Where the platform doesn't support the spec
 * (desktop, Android below 13 for gradients, below 12 for uniform) the effect does whatever Compose
 * does natively; nothing else is substituted.
 *
 * @property radius strongest blur radius, in dp
 * @property fade how far a progressive blur reaches past the bar, as a fraction of the bar's height
 * @property tint alpha of [tintColor] drawn over the blur
 */
@Stable
class BlurKindNativeState(
    val sourceLayer: GraphicsLayer,
    val progressive: Boolean,
    val radius: Float,
    val fade: Float,
    val tint: Float,
    val tintColor: Color,
) {
    internal var sourcePosition by mutableStateOf(Offset.Zero)
    internal var sourceSize by mutableStateOf(IntSize.Zero)
}

/** Records the content into [BlurKindNativeState.sourceLayer] while drawing it as usual. */
internal fun Modifier.nativeBlurSource(state: BlurKindNativeState): Modifier = this
    .onGloballyPositioned {
        state.sourcePosition = it.positionInRoot()
        state.sourceSize = it.size
    }
    .drawWithContent {
        state.sourceLayer.record { this@drawWithContent.drawContent() }
        drawLayer(state.sourceLayer)
    }

/** Draws the blurred source behind this node's content. */
internal fun Modifier.nativeBlur(state: BlurKindNativeState): Modifier = this then NativeBlurElement(state)

private data class NativeBlurElement(val state: BlurKindNativeState) : ModifierNodeElement<NativeBlurNode>() {
    override fun create() = NativeBlurNode(state)
    override fun update(node: NativeBlurNode) {
        node.state = state
        node.invalidateDraw()
    }
}

private class NativeBlurNode(var state: BlurKindNativeState) : Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var blurLayer: GraphicsLayer? = null
    private var position = Offset.Zero
    private var cachedKey: Any? = null
    private var cachedEffect: RenderEffect? = null

    override fun onAttach() {
        // The blur spreads past the layer by its radius; keep it inside the area it was drawn for.
        blurLayer = requireGraphicsContext().createGraphicsLayer().apply { clip = true }
    }

    override fun onDetach() {
        blurLayer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        blurLayer = null
        cachedKey = null
        cachedEffect = null
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val newPosition = coordinates.positionInRoot()
        if (newPosition != position) {
            position = newPosition
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val layer = blurLayer
        val s = state
        val sourceSize = s.sourceSize
        if (layer == null || sourceSize == IntSize.Zero || size.height <= 0f) {
            drawContent()
            return
        }

        val sourcePosition = s.sourcePosition
        // A bar above the source's middle blurs strongest at its top edge; below, at its bottom edge.
        val atTop = position.y + size.height / 2 < sourcePosition.y + sourceSize.height / 2f
        val extra = if (s.progressive) size.height * s.fade else 0f
        val blurHeight = size.height + extra
        val top = if (atTop) 0f else -extra
        val blurSize = Size(size.width, blurHeight)

        val radius = s.radius.dp
        val barFraction = size.height / blurHeight
        val spec = when {
            !s.progressive -> BlurRadiusSpec.uniform(radius)
            extra <= 0f -> if (atTop) BlurRadiusSpec.verticalGradient(radius, 0.dp)
            else BlurRadiusSpec.verticalGradient(0.dp, radius)

            atTop -> BlurRadiusSpec.verticalGradient(
                listOf(BlurStop(0f, radius), BlurStop(barFraction, radius * BarEdgeStrength), BlurStop(1f, 0.dp))
            )

            else -> BlurRadiusSpec.verticalGradient(
                listOf(BlurStop(0f, 0.dp), BlurStop(1f - barFraction, radius * BarEdgeStrength), BlurStop(1f, radius))
            )
        }

        val key = Triple(spec, blurSize, density)
        if (key != cachedKey) {
            cachedEffect = spec.createRenderEffect(blurSize, this, TileMode.Clamp)
            cachedKey = key
        }
        layer.renderEffect = cachedEffect

        val sourceLayer = s.sourceLayer
        layer.record(IntSize(size.width.toInt(), ceil(blurHeight).toInt())) {
            translate(
                left = sourcePosition.x - position.x,
                top = sourcePosition.y - position.y - top,
            ) { drawLayer(sourceLayer) }
        }

        translate(top = top) {
            drawLayer(layer)
            if (s.tint > 0f) {
                val color = s.tintColor.copy(alpha = s.tint)
                if (s.progressive) {
                    val edge = 0f to color
                    val bar = barFraction to s.tintColor.copy(alpha = s.tint * BarEdgeTint)
                    val end = 1f to Color.Transparent
                    drawRect(
                        brush = if (atTop) Brush.verticalGradient(edge, bar, end, endY = blurHeight)
                        else Brush.verticalGradient(
                            0f to Color.Transparent,
                            (1f - barFraction) to bar.second,
                            1f to color,
                            endY = blurHeight
                        ),
                        size = blurSize
                    )
                } else {
                    drawRect(color = color, size = blurSize)
                }
            }
        }

        drawContent()
    }

    private companion object {
        /** Share of the full radius left at the bar's inner edge when the blur fades past it. */
        const val BarEdgeStrength = 0.35f

        /** Share of the full tint left at the bar's inner edge. */
        const val BarEdgeTint = 0.6f
    }
}
