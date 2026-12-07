package com.programmersbox.kmpuiviews.presentation.components.storagegate

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

interface StorageGateScope {
    val selectedOnly: Boolean
    val selectedOnlyText: String
    fun requestFullAccess()

    /** Marks the thumbnail that frame [index] lands on during the unlock animation. */
    fun Modifier.gateFrame(index: Int): Modifier
}

object NoStorageGate : StorageGateScope {
    override val selectedOnly: Boolean = false
    override val selectedOnlyText: String = ""
    override fun requestFullAccess() = Unit
    override fun Modifier.gateFrame(index: Int): Modifier = this
}

@Composable
fun StorageGateScope.SelectedOnlyBanner(modifier: Modifier = Modifier) {
    if (!selectedOnly) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(14.dp))
            .padding(start = 12.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
    ) {
        Text(
            selectedOnlyText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = ::requestFullAccess) { Text("Allow all") }
    }
}

/** Calls [onAccessOpen] each time [access] becomes [StorageAccess.Partial] or [StorageAccess.Granted]. */
@Composable
internal fun AccessOpenEffect(access: StorageAccess, onAccessOpen: () -> Unit) {
    val currentOnAccessOpen by rememberUpdatedState(onAccessOpen)
    // Keyed on access itself, so Partial to Granted fires again.
    LaunchedEffect(access) { if (access.isOpen) currentOnAccessOpen() }
}

internal enum class GatePhase { Hidden, Locked, Unlocking, Open }

internal fun nextGatePhase(current: GatePhase, access: StorageAccess): GatePhase = when {
    access.isLocked -> GatePhase.Locked
    access.isOpen -> when (current) {
        GatePhase.Locked, GatePhase.Unlocking -> GatePhase.Unlocking
        GatePhase.Hidden, GatePhase.Open -> GatePhase.Open
    }
    // Checking: keep a list that is already showing.
    current == GatePhase.Unlocking || current == GatePhase.Open -> current
    else -> GatePhase.Hidden
}

private const val FRAME_COUNT = 3
private val FlightEasing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
private val OvershootEasing = CubicBezierEasing(0.3f, 1.6f, 0.5f, 1f)

private class UnlockAnimation(style: FrameStyle) {
    val badgeOpen = Animatable(0f)
    val badgeGone = Animatable(0f)
    val heroAlpha = Animatable(1f)
    val contentAlpha = Animatable(0f)
    var flying by mutableStateOf(false)
    val rects = List(FRAME_COUNT) { Animatable(Rect.Zero, Rect.VectorConverter) }
    val rotations = style.offsets.map { Animatable(it.rotation) }
    val alphas = List(FRAME_COUNT) { Animatable(1f) }
    val scales = List(FRAME_COUNT) { Animatable(1f) }
}

private class GateScopeImpl(
    override val selectedOnly: Boolean,
    override val selectedOnlyText: String,
    private val onRequestFullAccess: () -> Unit,
    private val targets: SnapshotStateMap<Int, Rect>,
    private val hidden: SnapshotStateList<Boolean>,
    private val recordTargets: () -> Boolean,
) : StorageGateScope {
    override fun requestFullAccess() = onRequestFullAccess()

    override fun Modifier.gateFrame(index: Int): Modifier {
        if (index !in 0 until FRAME_COUNT) return this
        // Unclipped bounds, so a partly clipped thumbnail still reports its full size.
        return this
            .onGloballyPositioned {
                // Only the unlock needs bounds; skip the write on every scroll frame after it.
                if (recordTargets()) targets[index] = Rect(it.positionInRoot(), it.size.toSize())
            }
            .graphicsLayer { alpha = if (hidden[index]) 0f else 1f }
    }
}

/** Rest bounds of frame [index] in the gate's local space. */
private fun Density.restRect(stack: Rect, origin: Offset, style: FrameStyle, index: Int): Rect {
    val offset = style.offsets[index]
    val center = stack.center - origin + Offset(offset.x.toPx(), offset.y.toPx())
    val size = Size(style.width.toPx(), style.height.toPx())
    return Rect(Offset(center.x - size.width / 2f, center.y - size.height / 2f), size)
}

private suspend fun scaledDelay(millis: Long) {
    val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    delay((millis * scale).toLong())
}

@Composable
fun StorageGate(
    access: StorageAccess,
    copy: StorageGateCopy,
    frameStyle: FrameStyle,
    onPrimary: () -> Unit,
    onRequestFullAccess: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    topBar: (@Composable () -> Unit)? = null,
    onLockedChange: (Boolean) -> Unit = {},
    content: @Composable StorageGateScope.() -> Unit,
) {
    val currentLockedChange by rememberUpdatedState(onLockedChange)
    var lastReportedLocked by remember { mutableStateOf<Boolean?>(null) }
    fun reportLocked(locked: Boolean) {
        if (lastReportedLocked == locked) return
        lastReportedLocked = locked
        currentLockedChange(locked)
    }

    var settledPhase by remember { mutableStateOf(nextGatePhase(GatePhase.Hidden, access)) }
    val phase = nextGatePhase(settledPhase, access)
    var lastLocked by remember { mutableStateOf(if (access.isLocked) access else StorageAccess.Ask) }
    SideEffect {
        settledPhase = phase
        if (access.isLocked) lastLocked = access
    }

    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    var stack by remember { mutableStateOf<Rect?>(null) }
    val targets = remember { mutableStateMapOf<Int, Rect>() }
    val hidden = remember { mutableStateListOf(*Array(FRAME_COUNT) { false }) }
    // A fresh animation for each phase: Locked shows rest values, Unlocking runs from them.
    val anim = remember(phase, frameStyle) { UnlockAnimation(frameStyle) }

    val showContent = phase == GatePhase.Unlocking || phase == GatePhase.Open
    val currentRequest by rememberUpdatedState(onRequestFullAccess)
    val currentPhase by rememberUpdatedState(phase)
    val scope = remember(access == StorageAccess.Partial, copy.selectedOnly) {
        GateScopeImpl(
            selectedOnly = access == StorageAccess.Partial,
            selectedOnlyText = copy.selectedOnly,
            onRequestFullAccess = { currentRequest() },
            targets = targets,
            hidden = hidden,
            recordTargets = { currentPhase == GatePhase.Locked || currentPhase == GatePhase.Unlocking },
        )
    }

    LaunchedEffect(showContent) {
        if (!showContent) targets.clear()
    }

    // Unlocking reports false itself, when the list starts to show.
    LaunchedEffect(phase) {
        when (phase) {
            GatePhase.Locked -> reportLocked(true)
            GatePhase.Open -> reportLocked(false)
            GatePhase.Hidden, GatePhase.Unlocking -> Unit
        }
    }

    if (phase == GatePhase.Unlocking) {
        LaunchedEffect(anim) {
            val reducedMotion = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
            if (reducedMotion) reportLocked(false)
            else try {
                hidden.indices.forEach { hidden[it] = true }
                coroutineScope {
                    launch { anim.badgeOpen.animateTo(1f, tween(350, easing = OvershootEasing)) }
                    scaledDelay(420)
                    launch { anim.badgeGone.animateTo(1f, tween(220)) }
                    scaledDelay(220)
                    // Wait for the thumbnails to report bounds, until the 1200 ms mark at most.
                    val waiting = launch { snapshotFlow { targets.size }.first { it >= FRAME_COUNT } }
                    val timeout = launch { scaledDelay(560); waiting.cancel() }
                    waiting.join()
                    timeout.cancel()
                    val found = targets.toMap()
                    val stackRect = stack
                    repeat(FRAME_COUNT) { i ->
                        if (stackRect != null) anim.rects[i].snapTo(density.restRect(stackRect, origin, frameStyle, i))
                    }
                    anim.flying = true
                    reportLocked(false)
                    launch { anim.contentAlpha.animateTo(1f, tween(300)) }
                    launch { anim.heroAlpha.animateTo(0f, tween(300)) }
                    repeat(FRAME_COUNT) { i ->
                        val target = found[i]
                        launch {
                            if (target == null || stackRect == null) {
                                // A thumbnail that reports later shows normally.
                                hidden[i] = false
                                launch { anim.scales[i].animateTo(0.8f, tween(300)) }
                                anim.alphas[i].animateTo(0f, tween(300))
                            } else {
                                scaledDelay(i * 70L)
                                launch { anim.rotations[i].animateTo(0f, tween(620, easing = FlightEasing)) }
                                anim.rects[i].animateTo(target.translate(-origin), tween(620, easing = FlightEasing))
                                hidden[i] = false
                                anim.alphas[i].animateTo(0f, tween(150))
                            }
                        }
                    }
                }
            } finally {
                hidden.indices.forEach { hidden[it] = false }
            }
            settledPhase = GatePhase.Open
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
    ) {
        if (showContent) {
            Box(
                Modifier.graphicsLayer {
                    alpha = if (phase == GatePhase.Unlocking) anim.contentAlpha.value else 1f
                }
            ) { scope.content() }
        }
        if (phase != GatePhase.Locked && phase != GatePhase.Unlocking) return@Box

        val unlocking = phase == GatePhase.Unlocking
        val heroModifier = Modifier
            .graphicsLayer { alpha = anim.heroAlpha.value }
            // A pointer node makes the hero the hit target, so the fading-in list underneath gets no touches.
            // It must not consume: the copy's scroll would see consumed moves and cancel its drag.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent()
                }
            }
        val hero = @Composable { heroPadding: PaddingValues, mod: Modifier ->
            StorageGateHero(
                access = lastLocked,
                copy = copy,
                unlocking = unlocking,
                onPrimary = onPrimary,
                onStackPositioned = { stack = it },
                modifier = mod.padding(heroPadding).consumeWindowInsets(heroPadding),
            )
        }
        if (topBar != null) {
            Scaffold(topBar = topBar, modifier = heroModifier) { hero(it, Modifier) }
        } else {
            hero(contentPadding, heroModifier)
        }

        val colors = MaterialTheme.colorScheme
        val brushes = listOf(
            colors.primaryContainer to colors.tertiaryContainer,
            colors.secondaryContainer to colors.primaryContainer,
            colors.tertiaryContainer to colors.secondaryContainer,
        ).map { (a, b) -> Brush.linearGradient(listOf(a, b)) }
        val shape = RoundedCornerShape(frameStyle.corner)
        repeat(FRAME_COUNT) { i ->
            Box(
                Modifier
                    .testTag("storage-gate-frame-$i")
                    .layout { measurable, _ ->
                        val rect = if (anim.flying) anim.rects[i].value
                        else stack?.let { restRect(it, origin, frameStyle, i) } ?: Rect.Zero
                        val placeable = measurable.measure(
                            Constraints.fixed(rect.width.roundToInt().coerceAtLeast(0), rect.height.roundToInt().coerceAtLeast(0))
                        )
                        layout(placeable.width, placeable.height) {
                            placeable.place(rect.left.roundToInt(), rect.top.roundToInt())
                        }
                    }
                    .graphicsLayer {
                        rotationZ = anim.rotations[i].value
                        alpha = anim.alphas[i].value
                        scaleX = anim.scales[i].value
                        scaleY = anim.scales[i].value
                    }
                    .shadow(6.dp, shape)
                    .background(brushes[i], shape)
            )
        }

        Box(
            Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    val center = stack?.center?.minus(origin) ?: Offset.Zero
                    layout(placeable.width, placeable.height) {
                        placeable.place(
                            (center.x - placeable.width / 2f).roundToInt(),
                            (center.y - placeable.height / 2f).roundToInt(),
                        )
                    }
                }
                .graphicsLayer {
                    val shown = 1f - anim.badgeGone.value
                    alpha = if (stack == null) 0f else shown
                    scaleX = shown
                    scaleY = shown
                }
        ) {
            UnlockBadge(open = anim.badgeOpen.value)
        }
    }
}
