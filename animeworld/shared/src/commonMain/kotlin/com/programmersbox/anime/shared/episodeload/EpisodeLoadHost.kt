package com.programmersbox.anime.shared.episodeload

import androidx.compose.animation.AnimatedContent
import kotlin.math.max
import androidx.compose.ui.util.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.programmersbox.anime.shared.videochoice.VideoChoiceScreen
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Renders [loader]'s state: a full-screen overlay for Play, and the source sheet for both actions.
 *
 * @param hidesStopping Whether a cancelled load is gone at once, although its source may still keep the loader busy.
 * @param isTooSmall Whether the window still has to grow for what is shown. A load that is over before that never shows.
 */
@Composable
fun EpisodeLoadHost(loader: EpisodeLoader, hidesStopping: Boolean = false, isTooSmall: Boolean = false) =
    EpisodeLoadHost(loader, COVER_DIVE_MS, hidesStopping, isTooSmall)

/** [diveMs] is the cover dive's length; tests stretch it past the failsafe to stand in for a dive that never ends. */
@Composable
internal fun EpisodeLoadHost(loader: EpisodeLoader, diveMs: Int, hidesStopping: Boolean = false, isTooSmall: Boolean = false) {
    // Once shown it stays, because the window gets small again as soon as the player opens
    val room = remember(loader.loadNumber) { WindowRoom(isTooSmall) }
    if (!isTooSmall && loader.showsInWindow) room.isAwaited = false
    val state = loader.state?.takeUnless { room.isAwaited || hidesStopping && loader.isStopping }

    // After a finished hand-off the overlay stays for the cover dive into the player. Decided in the same
    // composition the state clears in, so the Dialog window is never torn down and rebuilt.
    val tracker = remember { DiveTracker() }
    var diving by remember { mutableStateOf<EpisodeLoadState?>(null) }
    val newDive = coverDiveFrom(tracker.last, state)
    tracker.last = state
    if (newDive != null) SideEffect { diving = newDive }
    if (state != null && diving != null) SideEffect { diving = null }
    val shown = state ?: newDive ?: diving
    val closing = state == null
    // The dive's own animation normally ends it. If that never happens, the invisible overlay would keep the whole
    // app from taking input, so drop it anyway. Runs here, outside the Dialog, so it can't stall with the dive.
    LaunchedEffect(diving) {
        if (diving != null) {
            delay((COVER_DIVE_MS + DIVE_FAILSAFE_MARGIN_MS).toLong())
            diving = null
        }
    }

    // A Dialog (own window) so the overlay draws above the whole app, not under HomeNav's content.
    if (shown != null && shown.action == EpisodeAction.Play) {
        Dialog(
            onDismissRequest = { if (!closing) loader.decide(EpisodeLoadDecision.Cancel) },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnClickOutside = false,
            ),
        ) {
            // The overlay is opaque, so the window's own dim and enter animation would only show as a separate state.
            PlainOverlayWindow(passThrough = closing)
            // An overlay first shown mid hand-off (its activity was recreated) must cover the player at once, not animate again.
            val contentEnter = remember {
                MutableTransitionState(shown.step == EpisodeLoadStep.OpeningPlayer).apply { targetState = true }
            }
            // Building LoadingIndicator's morphs blocks the main thread for ~0.5 s on a slow phone, so it waits until
            // the content has slid in instead of holding back the overlay's first frame.
            var showIndicator by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                snapshotFlow { contentEnter.isIdle }.first { it }
                withFrameNanos { }
                showIndicator = true
            }
            EpisodeLoadingOverlay(
                state = shown,
                showIndicator = showIndicator,
                contentEnter = contentEnter,
                closing = closing,
                onClosed = { diving = null },
                diveMs = diveMs,
                onDecision = loader::decide,
            )
        }
    }

    // Composed after the dialog so the sheet's window sits above the overlay when choosing a source.
    val step = state?.step
    if (state != null && step is EpisodeLoadStep.ChooseSource) {
        VideoChoiceScreen(
            sources = step.sources,
            episodeName = state.episodeName,
            action = state.action,
            onPick = { loader.decide(EpisodeLoadDecision.Pick(it)) },
            onDismiss = { loader.decide(EpisodeLoadDecision.Cancel) },
        )
    }
}

private val Muted = Color.White.copy(alpha = 0.6f)

internal const val COVER_DIVE_MS = 620

/** Extra time past [COVER_DIVE_MS] before the host drops a dive that never reported its end. */
internal const val DIVE_FAILSAFE_MARGIN_MS = 500

private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** Whether a load still waits for the window to be large enough. */
private class WindowRoom(var isAwaited: Boolean)

private class DiveTracker {
    var last: EpisodeLoadState? = null
}

/** The state to play the cover dive for: only a Play that was handed to the player and has just cleared. */
internal fun coverDiveFrom(previous: EpisodeLoadState?, current: EpisodeLoadState?): EpisodeLoadState? =
    previous.takeIf {
        current == null && it != null && it.action == EpisodeAction.Play && it.step == EpisodeLoadStep.OpeningPlayer
    }

/** Remembers, per episode, whether the user was ever asked to choose and what they picked. */
private class ChecklistMemory {
    var sawChoose = false
    var label: String? = null
}

private enum class ItemState { Done, Current, Pending }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EpisodeLoadingOverlay(
    state: EpisodeLoadState,
    showIndicator: Boolean = true,
    contentEnter: MutableTransitionState<Boolean> = remember { MutableTransitionState(true) },
    closing: Boolean = false,
    onClosed: () -> Unit = {},
    diveMs: Int = COVER_DIVE_MS,
    onDecision: (EpisodeLoadDecision) -> Unit,
) {
    if (state.action != EpisodeAction.Play) return

    // Cover dive: the poster grows to cover the screen by 60%, blurring and dimming; the text fades in the
    // first 40%; the whole overlay then fades onto the player.
    val dive = remember { Animatable(0f) }
    LaunchedEffect(closing) {
        if (closing) {
            dive.animateTo(1f, tween(diveMs, easing = LinearEasing))
            onClosed()
        }
    }
    val grow = { Emphasized.transform((dive.value / 0.6f).coerceIn(0f, 1f)) }
    val textAlpha = { 1f - (dive.value / 0.4f).coerceIn(0f, 1f) }
    var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var posterBounds by remember { mutableStateOf(Rect.Zero) }

    val memory = remember(state.episodeUrl) { ChecklistMemory() }
    when (val step = state.step) {
        is EpisodeLoadStep.ChooseSource -> memory.sawChoose = true
        is EpisodeLoadStep.Resolving -> step.label?.let { memory.label = it }
        else -> Unit
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    Box(
        Modifier
            .graphicsLayer { alpha = 1f - ((dive.value - 0.6f) / 0.4f).coerceIn(0f, 1f) }
            .onGloballyPositioned { rootCoords = it }
            .fillMaxSize()
            .background(Color.Black)
            // Swallow touches so the screen underneath is not clickable.
            .pointerInput(Unit) { detectTapGestures { } }
            .focusRequester(focusRequester)
            .focusTarget()
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                    onDecision(EpisodeLoadDecision.Cancel)
                    true
                } else false
            }
    ) {
        state.posterUrl?.let {
            ImageLoaderChoice(
                imageUrl = it,
                name = state.episodeName,
                headers = state.posterHeaders,
                placeHolder = { ColorPainter(Color.Black) },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(16.dp)
                    .alpha(0.35f)
            )
        }

        // Everything is on screen from the first frame and the content only slides up a little: on a slow phone the
        // first frames come ~250 ms apart, so a full-height slide or a fade-in kept the overlay invisible for ~0.5 s.
        AnimatedVisibility(
            visibleState = contentEnter,
            enter = slideInVertically { it / 8 },
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp)
            ) {
                Box(
                    Modifier
                        .widthIn(max = 120.dp)
                        .fillMaxWidth(0.4f)
                        .aspectRatio(2f / 3f)
                        .onGloballyPositioned { c -> rootCoords?.takeIf { it.isAttached }?.let { posterBounds = it.localBoundingBoxOf(c) } }
                        .graphicsLayer {
                            val g = grow()
                            val root = rootCoords?.size
                            val scale = if (root != null && posterBounds.width > 0f && posterBounds.height > 0f) {
                                lerp(1f, max(root.width / posterBounds.width, root.height / posterBounds.height), g)
                            } else 1f
                            if (root != null) {
                                translationX = (root.width / 2f - posterBounds.center.x) * g
                                translationY = (root.height / 2f - posterBounds.center.y) * g
                            }
                            scaleX = scale
                            scaleY = scale
                            // Divide by the scale so the on-screen corners shrink to 0 and the blur stays 16.dp
                            shape = RoundedCornerShape(12.dp.toPx() * (1f - g) / scale)
                            clip = true
                            val blur = 16.dp.toPx() * g / scale
                            renderEffect = if (blur > 0.5f) BlurEffect(blur, blur, TileMode.Clamp) else null
                        }
                        .background(Color.White.copy(alpha = 0.08f))
                        .drawWithContent {
                            drawContent()
                            drawRect(Color.Black, alpha = 0.45f * grow())
                        }
                ) {
                    state.posterUrl?.let {
                        ImageLoaderChoice(
                            imageUrl = it,
                            name = state.episodeName,
                            headers = state.posterHeaders,
                            placeHolder = { ColorPainter(Color.Transparent) },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Text(
                    state.episodeName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 20.dp)
                        .graphicsLayer { alpha = textAlpha() }
                )
                Text(
                    state.showTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Muted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .graphicsLayer { alpha = textAlpha() }
                )

                AnimatedContent(
                    targetState = state.step as? EpisodeLoadStep.Failed,
                    transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
                    contentAlignment = Alignment.TopCenter,
                    label = "loadingOrFailed",
                    modifier = Modifier
                        .padding(top = 28.dp)
                        .graphicsLayer { alpha = textAlpha() }
                ) { failed ->
                    if (failed == null) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (showIndicator) {
                                LoadingIndicator(modifier = Modifier.size(48.dp))
                            } else {
                                Spacer(Modifier.size(48.dp))
                            }
                            Checklist(state.step, memory, Modifier.padding(top = 24.dp))
                        }
                    } else {
                        FailedContent(failed, onDecision)
                    }
                }
            }
        }

        if (!closing && state.step !is EpisodeLoadStep.Failed && state.step !is EpisodeLoadStep.OpeningPlayer) {
            TextButton(
                onClick = { onDecision(EpisodeLoadDecision.Cancel) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 16.dp)
            ) { Text("Cancel", color = Muted) }
        }
    }
}

@Composable
private fun Checklist(step: EpisodeLoadStep, memory: ChecklistMemory, modifier: Modifier = Modifier) {
    val items = buildList {
        add("Fetching sources")
        if (memory.sawChoose) add(memory.label ?: "Choose a source")
        add("Resolving stream")
    }
    val current = when (step) {
        is EpisodeLoadStep.FetchingSources -> 0
        is EpisodeLoadStep.ChooseSource -> 1
        is EpisodeLoadStep.OpeningPlayer -> items.size
        else -> items.lastIndex
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = modifier) {
        items.forEachIndexed { index, text ->
            ChecklistRow(
                text = text,
                state = when {
                    index < current -> ItemState.Done
                    index == current -> ItemState.Current
                    else -> ItemState.Pending
                }
            )
        }
    }
}

@Composable
private fun ChecklistRow(text: String, state: ItemState) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            when (state) {
                ItemState.Done -> Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                ItemState.Current -> Box(
                    Modifier
                        .size(10.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                )

                ItemState.Pending -> Box(
                    Modifier
                        .size(10.dp)
                        .border(1.5.dp, Muted, CircleShape)
                )
            }
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = when (state) {
                ItemState.Done -> Color.White
                ItemState.Current -> MaterialTheme.colorScheme.primary
                ItemState.Pending -> Muted
            }
        )
    }
}

@Composable
private fun FailedContent(failed: EpisodeLoadStep.Failed, onDecision: (EpisodeLoadDecision) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(56.dp)
                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.2f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(32.dp))
        }
        Text(
            failed.message,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp)
        )
        failed.detail?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = Muted,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(top = 24.dp)
                .widthIn(max = 280.dp)
        ) {
            Button(
                onClick = { onDecision(EpisodeLoadDecision.Retry) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Retry") }
            if (failed.canPickOther) {
                OutlinedButton(
                    onClick = { onDecision(EpisodeLoadDecision.PickOther) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Try another source") }
            }
            TextButton(
                onClick = { onDecision(EpisodeLoadDecision.Cancel) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Back", color = Muted) }
        }
    }
}
