package com.programmersbox.novel.shared.reader.translate

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.translate.onHold
import com.programmersbox.kmpuiviews.presentation.components.translateArcColor
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.onboardingReducedMotion
import com.programmersbox.novel.shared.reader.html.Block
import com.programmersbox.novel.shared.reader.html.ChapterBlock
import com.programmersbox.novel.shared.reader.html.MaxColumnWidth
import com.programmersbox.novel.shared.translate.BlockState
import com.programmersbox.novel.shared.translate.NovelShow
import com.programmersbox.novel.shared.translate.NovelTranslation
import com.programmersbox.novel.shared.translate.translatableText
import com.programmersbox.novel.shared.translate.withTranslation
import kotlinx.coroutines.flow.StateFlow

/** The column when the original and the translation stand next to each other. */
internal val SideBySideColumnWidth = 1080.dp

private const val ORIGINAL_SCALE = 0.875f

private const val ARRIVE_MILLIS = 320
private const val CASCADE_MILLIS = 30L

/** More blocks than this don't wait for each other: a window full of short lines would take seconds. */
private const val MAX_CASCADE = 12
private const val SWEEP_MILLIS = 1_100
private val ArriveEasing = CubicBezierEasing(.2f, 0f, 0f, 1f)

/** What all blocks of a chapter share. A new one makes all of them compose again. */
internal class TranslatedBlocks(
    val translation: NovelTranslation,
    val isOn: Boolean,
    val show: NovelShow,
    val anchor: ScrollAnchor?,
    val reducedMotion: Boolean,
    val isLive: () -> Boolean,
    /** Changes when the page is live again, as it missed what happened meanwhile. */
    val visit: Int,
    val cascade: Cascade,
    /** Holding a translated block; null when nothing listens. */
    val onHold: ((index: Int) -> Unit)?,
    /** The block whose sheet is open. Read only while drawing. */
    val held: () -> Int?,
)

/** Starts blocks that change together one after the other. */
internal class Cascade {
    private var last = Long.MIN_VALUE / 2

    /** How long a block that changes at [now] waits. */
    fun delay(now: Long): Int {
        last = (last + CASCADE_MILLIS).coerceIn(now, now + MAX_CASCADE * CASCADE_MILLIS)
        return (last - now).toInt()
    }
}

private class Visits(var isLive: Boolean) {
    var count = 0
}

@Composable
internal fun rememberTranslatedBlocks(
    translation: NovelTranslation,
    show: NovelShow,
    anchor: ScrollAnchor?,
    isLive: () -> Boolean,
    onHold: ((index: Int) -> Unit)? = null,
    held: () -> Int? = { null },
): TranslatedBlocks {
    val currentOnHold by rememberUpdatedState(onHold)
    val currentHeld by rememberUpdatedState(held)
    val canHold = onHold != null
    val currentIsLive by rememberUpdatedState(isLive)
    val live = remember { { currentIsLive() } }
    val now = isLive()
    val visits = remember { Visits(now) }
    if (now && !visits.isLive) visits.count++
    visits.isLive = now
    val visit = visits.count

    val isOn by translation.enabled.collectWhile(live, visit)
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val shown = when {
        !isOn -> NovelShow.Translation
        show == NovelShow.SideBySide && windowWidth < SIDE_BY_SIDE_WIDTH -> NovelShow.Both
        else -> show
    }
    val reducedMotion = onboardingReducedMotion()
    val cascade = remember { Cascade() }
    return remember(translation, isOn, shown, anchor, reducedMotion, visit, canHold) {
        TranslatedBlocks(
            translation, isOn, shown, anchor, reducedMotion, live, visit, cascade,
            onHold = if (canHold) { index -> currentOnHold?.invoke(index) } else null,
            held = { currentHeld() },
        )
    }
}

/** The flow's value for as long as [isLive]. After that it stays, without composing anything again. */
@Composable
private fun <T> StateFlow<T>.collectWhile(isLive: () -> Boolean, visit: Int): State<T> =
    produceState(value, this, visit) { collect { if (isLive()) value = it } }

/**
 * Block [index] with what translation has for it. The original is composed in the same place with and without a translation, so an
 * image keeps its state.
 */
@Composable
internal fun ColumnScope.TranslatedBlock(
    shared: TranslatedBlocks,
    index: Int,
    block: ChapterBlock,
    textSize: Float,
    headers: Map<String, String>,
    clickAction: Modifier,
    animateImages: () -> Boolean,
    loadImage: Boolean,
) {
    val hasText = remember(block) { block.translatableText() != null }
    val state = if (shared.isOn && hasText) {
        remember(shared.translation, index) { shared.translation.block(index) }.collectWhile(shared.isLive, shared.visit).value
    } else {
        null
    }
    // A block that is translated again keeps its text until the new one is there
    val before = remember { LastText() }
    val text = when (state) {
        is BlockState.Done -> state.text
        BlockState.Working -> before.text
        else -> null
    }
    SideEffect { before.text = text }
    val sideBySide = shared.show == NovelShow.SideBySide && hasText
    val translated = remember(block, text) { if (text == null) block else block.withTranslation(text) }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val haptics = LocalHapticFeedback.current
    val onHold = shared.onHold.takeIf { state is BlockState.Done }
    // On each text, as a screen reader stops there and not on the block around it
    val textAction = remember(clickAction, onHold, index) {
        if (onHold == null) clickAction else clickAction.then(holdAction { onHold(index) })
    }
    val heldColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Column(
        Modifier
            .align(Alignment.CenterHorizontally)
            .widthIn(max = if (sideBySide) SideBySideColumnWidth else MaxColumnWidth)
            .fillMaxWidth()
            .anchoredItem(shared.anchor, index, isTranslated = hasText)
            .then(arrival(shared, index, if (text == null) null else text to shared.show))
            .then(if (state == BlockState.Working) sweep(shared.reducedMotion) else Modifier)
            .then(
                if (onHold == null) {
                    Modifier
                } else {
                    Modifier
                        .drawBehind {
                            if (shared.held() == index) drawRoundRect(heldColor, cornerRadius = CornerRadius(8.dp.toPx()))
                        }
                        // The press that stops a fling isn't a hold
                        .onHold(
                            {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onHold(index)
                            },
                            skipConsumedDown = true,
                        )
                        .onRightClick { onHold(index) }
                }
            )
    ) {
        if (sideBySide) {
            SideBySide(
                original = {
                    Block(
                        block, textSize, headers, textAction, animateImages, loadImage,
                        color = if (text == null) Color.Unspecified else dim,
                    )
                    if (state == BlockState.Failed) NotTranslated(shared.translation::retry)
                },
                translation = { if (text != null) Block(translated, textSize, headers, textAction, animateImages, loadImage) },
            )
        } else {
            val both = text != null && shared.show == NovelShow.Both
            val endGap = when {
                both -> 4.dp
                state == BlockState.Failed -> 0.dp
                else -> null
            }
            Block(translated, textSize, headers, textAction, animateImages, loadImage, endGap = endGap)
            if (both) {
                Block(
                    // One heading is enough, and a second marker would look like another item
                    block = when (block) {
                        is ChapterBlock.Heading -> ChapterBlock.Paragraph(block.text)
                        is ChapterBlock.ListItem -> block.copy(marker = "")
                        else -> block
                    },
                    textSize, headers, textAction, animateImages, loadImage,
                    textScale = ORIGINAL_SCALE,
                    color = dim,
                )
            }
            if (state == BlockState.Failed) NotTranslated(shared.translation::retry)
        }
    }
}

private fun holdAction(open: () -> Unit) = Modifier.semantics {
    customActions = listOf(
        CustomAccessibilityAction("Translation options") {
            open()
            true
        }
    )
}

/** A mouse's secondary button, taken before the text, a link or the tap on the page sees it. */
@Composable
private fun Modifier.onRightClick(onClick: () -> Unit): Modifier {
    val currentOnClick by rememberUpdatedState(onClick)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    event.changes.forEach { it.consume() }
                    currentOnClick()
                }
            }
        }
    }
}

private class LastText {
    var text: String? = null
}

@Composable
private fun SideBySide(original: @Composable ColumnScope.() -> Unit, translation: @Composable ColumnScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    val isHovered by source.collectIsHoveredAsState()
    Row(
        // With the space at the sides of the texts, 40 dp
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(source)
            .then(
                if (isHovered) Modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp)) else Modifier
            ),
    ) {
        Column(Modifier.weight(1f), content = original)
        Column(Modifier.weight(1f), content = translation)
    }
}

@Composable
private fun NotTranslated(onRetry: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 8.dp),
    ) {
        Text("Couldn't translate ·", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onRetry)
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp),
        ) {
            Text(
                "Retry",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private class Arrival(starts: Boolean) {
    val progress = Animatable(if (starts) 0f else 1f)
    var isRunning by mutableStateOf(starts)
}

/** Fades a block in and lets it rise when its [content] changes on screen. Its height is there at once, so nothing else moves. */
@Composable
private fun arrival(shared: TranslatedBlocks, index: Int, content: Any?): Modifier {
    val previous = remember { Previous() }
    val arrival = remember(content) {
        val anchor = shared.anchor
        val isSeen = when {
            shared.reducedMotion -> false
            previous.isComposed -> anchor == null || anchor.isOnScreen(index)
            // A plain chapter gets its blocks as translation turns on
            else -> content != null && anchor?.paragraphFromText()?.let { index in it until it + MAX_CASCADE } == true
        }
        Arrival(isSeen)
    }
    SideEffect { previous.isComposed = true }
    if (!arrival.isRunning) return Modifier
    LaunchedEffect(arrival) {
        val delay = shared.cascade.delay(withFrameMillis { it })
        arrival.progress.animateTo(1f, tween(ARRIVE_MILLIS, delay, ArriveEasing))
        arrival.isRunning = false
    }
    return Modifier.graphicsLayer {
        alpha = arrival.progress.value
        translationY = (1f - arrival.progress.value) * 8.dp.toPx()
    }
}

private class Previous {
    var isComposed = false
}

/** A band of light behind a block that is being translated. */
@Composable
private fun sweep(reducedMotion: Boolean): Modifier {
    // Lemon can't be seen on a light page
    val color = translateArcColor(MaterialTheme.colorScheme.background).copy(alpha = .25f)
    if (reducedMotion) return Modifier.background(color.copy(alpha = .12f), RoundedCornerShape(8.dp))
    val phase = rememberInfiniteTransition(label = "novelSweep").animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SWEEP_MILLIS, easing = LinearEasing)),
        label = "novelSweepPhase",
    )
    return Modifier.drawBehind {
        val left = phase.value * size.width
        drawRoundRect(
            brush = Brush.linearGradient(
                0f to color.copy(alpha = 0f),
                .5f to color,
                1f to color.copy(alpha = 0f),
                start = Offset(left, 0f),
                end = Offset(left + size.width, size.width * .17f),
            ),
            cornerRadius = CornerRadius(8.dp.toPx()),
        )
    }
}
