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
import androidx.compose.runtime.CompositionLocalContext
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.spatial.Orbiter
import androidx.xr.compose.spatial.OrbiterDefaults
import androidx.xr.compose.spatial.OrbiterPosition
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SceneCoreEntity
import androidx.xr.compose.subspace.SpatialBox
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
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.scene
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

/** Android makes no resizable window smaller than this, in either direction, whatever size is asked for. */
private val SmallestWindow = 220.dp

/** How far a side panel is folded back when it starts to turn in. */
private const val FoldedDegrees = 60f

/**
 * Draws what the screens registered around the app window. Only for Full Space.
 *
 * @param leaving Whether the app is about to go to Home Space, so that the window has to be in the center.
 * @param onLowered Gets how far below the center the window is when it isn't [leaving].
 */
@Composable
internal fun XrSpatialRoot(slots: SpatialSlots, scene: RegisteringXrScene, leaving: Boolean, onLowered: (Dp) -> Unit) {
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
        Panels(slots, scene, visible, leaving, onLowered)
        Bars(slots, visible)
    }
}

@Composable
private fun Panels(
    slots: SpatialSlots,
    scene: RegisteringXrScene,
    visible: Boolean,
    leaving: Boolean,
    onLowered: (Dp) -> Unit,
) {
    val stage = rememberPanelStage(slots.panels?.arrangement(scene.latest), visible, rememberHasWindowSize())
    val panels = stage.shown ?: return
    SideEffect { onLowered(panels.lowered) }
    val sideCount = if (panels.start != null || panels.end != null) 2 else 0
    Subspace {
        (panels.scene as? SceneContent)?.let { key(it) { Scene(it, stage) } }
        if (panels.lowered != 0.dp) SpaceCenter()
        SpatialCurvedRow(
            SubspaceModifier
                .offset(y = -stage.lowered(leaving))
                // A Subspace is only as wide as the system recommends, and would squeeze the last panel.
                .requiredWidth(panels.main.width + panels.sideWidth * sideCount)
        ) {
            Side(panels, panels.start, stage, isStart = true)
            SpatialMainPanel(SubspaceModifier.width(panels.main.width).height(panels.main.height))
            Side(panels, panels.end, stage, isStart = false)
        }
    }
}

/** Tells whether the app window has a size that a screen asked for, which the system takes a moment to give. */
@Composable
fun rememberHasWindowSize(): (DpSize) -> Boolean {
    val windowSize = rememberWindowSize()
    val density = LocalDensity.current
    return remember(windowSize, density) {
        { size ->
            with(density) {
                // The system rounds to whole pixels its own way.
                abs(windowSize.value.width - size.width.coerceAtLeast(SmallestWindow).roundToPx()) <= 1 &&
                    abs(windowSize.value.height - size.height.coerceAtLeast(SmallestWindow).roundToPx()) <= 1
            }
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

/**
 * Home Space opens where the system's key entity was, and the next Full Space starts from there. That is the app window
 * by default, so a lowered one would sink further with every trip. This marks the center instead, which also works when
 * the app leaves without our own switch.
 */
@Composable
@SubspaceComposable
private fun SpaceCenter() {
    val session = LocalSession.current ?: return
    val center = remember(session) { Entity.create(session, "SpaceCenter", parent = session.scene.activitySpace) }
    SceneCoreEntity(factory = { center })
    DisposableEffect(center) {
        val scene = session.scene
        val window = scene.keyEntity
        scene.keyEntity = center
        onDispose {
            scene.keyEntity = window
            center.dispose()
        }
    }
}

/** Composed even while it is hidden, so a video has its surface before it fades in. */
@Composable
@SubspaceComposable
private fun Scene(scene: SceneContent, stage: PanelStage) {
    SpatialBox(SubspaceModifier.alpha(stage.progress(scene))) {
        CompositionLocalProvider(scene.locals) {
            CompositionLocalProvider(
                LocalSceneLeaving provides stage.isLeaving(scene),
                LocalSceneAlpha provides stage.progress(scene),
            ) { scene.content() }
        }
    }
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
    val host = rememberPanelHost()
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
        PanelContent(host, slot.locals) {
            Surface(
                modifier = Modifier.fillMaxSize().ignoreInput(leaving).then(LocalColorVisionModifier.current),
                content = slot.content,
            )
        }
    }
}

/**
 * XR Compose 1.1.0-alpha01 only detaches a removed panel and keeps its content running. The content is disposed here,
 * and [present] keeps the panel's view from composing it again when the system measures it once more.
 */
internal class PanelHost {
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
internal fun rememberPanelHost(): PanelHost {
    val host = remember { PanelHost() }
    DisposableEffect(host) { onDispose { host.release() } }
    return host
}

/** Draws [content] in a panel until [host] is released, with the [locals] of the screen it came from. */
@Composable
internal fun PanelContent(host: PanelHost, locals: CompositionLocalContext, content: @Composable () -> Unit) {
    if (!host.present) return
    val composeView = LocalView.current.parent as? AbstractComposeView
    SideEffect { host.composeView = composeView }
    ProvideScreenLocals(locals, content)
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
        key(slot) { ProvideScreenLocals(slot.locals) { BarSurface(edge, slot.content) } }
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

/** Provides the [locals] of the screen that registered [content], except for those of the window it is drawn in. */
@Composable
private fun ProvideScreenLocals(locals: CompositionLocalContext, content: @Composable () -> Unit) {
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val windowInfo = LocalWindowInfo.current
    CompositionLocalProvider(locals) {
        CompositionLocalProvider(
            LocalView provides view,
            LocalFocusManager provides focusManager,
            LocalWindowInfo provides windowInfo,
            content = content,
        )
    }
}
