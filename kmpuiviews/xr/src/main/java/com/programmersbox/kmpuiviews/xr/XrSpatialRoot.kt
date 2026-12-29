package com.programmersbox.kmpuiviews.xr

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.xr.compose.spatial.Orbiter
import androidx.xr.compose.spatial.OrbiterDefaults
import androidx.xr.compose.spatial.OrbiterPosition
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialCurvedRow
import androidx.xr.compose.subspace.SpatialMainPanel
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.SpatialSpacer
import androidx.xr.compose.subspace.SubspaceComposable
import androidx.xr.compose.subspace.draw.alpha
import androidx.xr.compose.subspace.layout.SpatialRoundedCornerShape
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.requiredWidth
import androidx.xr.compose.subspace.layout.rotate
import androidx.xr.compose.subspace.layout.width
import androidx.xr.compose.unit.DpVolumeOffset
import com.programmersbox.kmpuiviews.presentation.components.SpaceSwitch
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.spatial.LocalSpaceController
import com.programmersbox.kmpuiviews.spatial.PanelArrangement
import com.programmersbox.kmpuiviews.spatial.PanelStage
import com.programmersbox.kmpuiviews.spatial.SlotContent
import com.programmersbox.kmpuiviews.spatial.SpatialEdge
import com.programmersbox.kmpuiviews.spatial.SpatialSlots
import com.programmersbox.kmpuiviews.spatial.arrangement
import com.programmersbox.kmpuiviews.spatial.ignoreInput
import com.programmersbox.kmpuiviews.spatial.rememberPanelStage
import com.programmersbox.kmpuiviews.theme.OtakuMaterialTheme
import com.programmersbox.kmpuiviews.theme.colorvision.LocalColorVisionModifier
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

/** The system fades the whole app in when it enters Full Space. Bars and panels move out after that. */
private val SystemEntrance = 800.milliseconds

/** The gap between the window and a bar. */
private val BarGap = 20.dp

/** How far behind their place the bars start, under the window. */
private val BarTravel = 80.dp

/** How far a side panel is folded back when it starts to turn in. */
private const val FoldedDegrees = 60f

/** Draws what the screens registered around the app window. Only for Full Space. */
@Composable
internal fun XrSpatialRoot(slots: SpatialSlots) {
    // This is outside the app's own theme. Registered content brings the theme of its screen.
    OtakuMaterialTheme(koinInject(), wrapContent = false) {
        val controller = LocalSpaceController.current ?: return@OtakuMaterialTheme
        var entered by remember { mutableStateOf(false) }
        val reducedMotion = rememberReducedMotion()
        LaunchedEffect(Unit) {
            if (!reducedMotion) delay(SystemEntrance)
            entered = true
        }
        // Everything moves back in as soon as the switch to Home Space is pressed.
        val visible = entered && !controller.switching
        Panels(slots, visible)
        Bars(slots, visible)
    }
}

@Composable
private fun Panels(slots: SpatialSlots, visible: Boolean) {
    val windowSize = rememberWindowSize()
    val density = LocalDensity.current
    val stage = rememberPanelStage(slots.panels?.arrangement(), visible) { size ->
        with(density) {
            // The system rounds to whole pixels its own way.
            abs(windowSize.value.width - size.width.roundToPx()) <= 1 &&
                abs(windowSize.value.height - size.height.roundToPx()) <= 1
        }
    }
    val panels = stage.shown ?: return
    val sideCount = if (panels.start != null || panels.end != null) 2 else 0
    Subspace {
        // A Subspace is only as wide as the system recommends, and would squeeze the last panel.
        SpatialCurvedRow(SubspaceModifier.requiredWidth(panels.main.width + panels.sideWidth * sideCount)) {
            Side(panels, panels.start, stage, isStart = true)
            SpatialMainPanel(SubspaceModifier.width(panels.main.width).height(panels.main.height))
            Side(panels, panels.end, stage, isStart = false)
        }
    }
}

/**
 * The size the app window is drawn with. `LocalWindowInfo.containerSize` changes up to 0.7 seconds before that, while
 * the old window is still on screen.
 */
@Composable
private fun rememberWindowSize(): State<IntSize> {
    val window = LocalView.current.rootView
    val size = remember(window) { mutableStateOf(IntSize(window.width, window.height)) }
    DisposableEffect(window) {
        val listener = View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            size.value = IntSize(right - left, bottom - top)
        }
        window.addOnLayoutChangeListener(listener)
        onDispose { window.removeOnLayoutChangeListener(listener) }
    }
    return size
}

/** With only one side panel, the other side stays empty but keeps its room, so the window stays centered. */
@Composable
@SubspaceComposable
private fun Side(panels: PanelArrangement, side: SlotContent?, stage: PanelStage, isStart: Boolean) {
    val size = DpSize(panels.sideWidth, panels.main.height)
    when {
        side != null -> key(side) { SidePanel(side, size, stage.progress(side), stage.isLeaving(side), isStart) }
        panels.start != null || panels.end != null -> SpatialSpacer(SubspaceModifier.width(size.width).height(size.height))
    }
}

@Composable
@SubspaceComposable
private fun SidePanel(slot: SlotContent, size: DpSize, progress: Float, leaving: Boolean, isStart: Boolean) {
    val host = remember { SidePanelHost() }
    DisposableEffect(host) { onDispose { host.release() } }

    val isLeft = isStart == (LocalLayoutDirection.current == LayoutDirection.Ltr)
    val folded = FoldedDegrees * (1 - progress)
    // Moving to the hinge and back makes the panel turn around the window's edge instead of its own center.
    val hinge = if (isStart) size.width / 2 else -size.width / 2
    SpatialPanel(
        SubspaceModifier
            .offset(x = hinge)
            .rotate(yaw = if (isLeft) -folded else folded)
            .offset(x = -hinge)
            .alpha(progress)
            .width(size.width)
            .height(size.height)
    ) {
        SidePanelContent(slot, host, leaving)
    }
}

/**
 * XR Compose 1.1.0-alpha01 only detaches a removed panel and keeps its content running. The content is disposed here,
 * and [present] keeps the panel's view from composing it again when the system measures it once more.
 */
private class SidePanelHost {
    var present by mutableStateOf(true)
        private set
    var composeView: AbstractComposeView? = null

    fun release() {
        present = false
        composeView?.disposeComposition()
        composeView = null
    }
}

@Composable
private fun SidePanelContent(slot: SlotContent, host: SidePanelHost, leaving: Boolean) {
    if (!host.present) return
    val composeView = LocalView.current.parent as? AbstractComposeView
    SideEffect { host.composeView = composeView }
    ProvideSlotLocals(slot) {
        Surface(
            modifier = Modifier.fillMaxSize().ignoreInput(leaving).then(LocalColorVisionModifier.current),
            content = slot.content,
        )
    }
}

@Composable
private fun Bars(slots: SpatialSlots, visible: Boolean) {
    val progress = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(visible) { progress.animateTo(if (visible) 1f else 0f, spec) }

    SpatialEdge.entries.forEach { edge ->
        // The top edge always has the way back to Home Space.
        if (edge == SpatialEdge.Top || slots.bar(edge) != null) {
            key(edge) {
                Orbiter(
                    position = barPosition(edge, progress.value),
                    shape = SpatialRoundedCornerShape(CornerSize(50)),
                ) {
                    // Orbiter can keep an old lambda, so this one has to read the registry itself.
                    Box(Modifier.graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }) { Bar(slots, edge) }
                }
            }
        }
    }
}

/** At 0 the bar is under the window's edge, and at 1 it floats outside it. */
private fun barPosition(edge: SpatialEdge, progress: Float): OrbiterPosition {
    val outward = BarGap - BarTravel * (1 - progress)
    val z = OrbiterDefaults.Elevation - BarTravel * (1 - progress)
    return when (edge) {
        SpatialEdge.Start -> OrbiterPosition.CenterStart(offset = DpVolumeOffset(-outward, 0.dp, z))
        SpatialEdge.Top -> OrbiterPosition.TopCenter(offset = DpVolumeOffset(0.dp, outward, z))
        SpatialEdge.Bottom -> OrbiterPosition.BottomCenter(offset = DpVolumeOffset(0.dp, -outward, z))
    }
}

@Composable
private fun Bar(slots: SpatialSlots, edge: SpatialEdge) {
    val slot = slots.bar(edge)
    if (slot == null) {
        BarSurface(edge) {}
    } else {
        key(slot) { ProvideSlotLocals(slot) { BarSurface(edge, slot.content) } }
    }
}

@Composable
private fun BarSurface(edge: SpatialEdge, content: @Composable () -> Unit) {
    val controller = LocalSpaceController.current
    Surface(
        modifier = LocalColorVisionModifier.current,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f, fill = false)) { content() }
            if (edge == SpatialEdge.Top && controller != null) SpaceSwitch(controller)
        }
    }
}

/** Provides the locals of the screen that registered [slot], except for those that belong to the window it is drawn in. */
@Composable
private fun ProvideSlotLocals(slot: SlotContent, content: @Composable () -> Unit) {
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val windowInfo = LocalWindowInfo.current
    CompositionLocalProvider(slot.locals) {
        CompositionLocalProvider(
            LocalView provides view,
            LocalFocusManager provides focusManager,
            LocalWindowInfo provides windowInfo,
            content = content,
        )
    }
}
