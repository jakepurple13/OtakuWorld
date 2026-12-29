package com.programmersbox.animeworldtv.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.settings.LocalRowsEntrance
import com.programmersbox.animeworldtv.settings.LocalRowsPane
import com.programmersbox.animeworldtv.settings.ROWS_ENTER_MILLIS
import com.programmersbox.animeworldtv.settings.RowInset
import com.programmersbox.animeworldtv.settings.RowsPane
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.ignoreHeldOk
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.onboardingReducedMotion
import kotlinx.coroutines.delay

// Focus keys of the left side
private const val NEXT = "next"
private const val SKIP = "skip"

/** How long the change to another step takes. A second press of Next or Back during it was meant for the step before. */
private const val CHANGE_MILLIS = 400

/** Opens a step from the last page, to change something there. */
internal val LocalChangeStep = staticCompositionLocalOf<(OnboardingStep) -> Unit> { error("Not on a step") }

private val TextWidth = 350.dp
private val RowsStart = 448.dp

/**
 * What all steps have in common: on the left the text and the buttons, on the right the rows of the step. Only the rows are
 * new on each step, so Next keeps its focus.
 *
 * @param isChanging whether the user came here from the last page, and goes back there
 * @param onNext gets the step that the press was for, and returns whether it still counts
 * @param onChange for [LocalChangeStep]. Returns whether the step opens.
 * @param isEnding whether presses do nothing anymore
 */
@Composable
internal fun OnboardingFrame(
    step: OnboardingStep,
    way: List<OnboardingStep>,
    content: StepContent,
    isChanging: Boolean,
    onNext: (from: OnboardingStep) -> Boolean,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onChange: (OnboardingStep) -> Boolean,
    isEnding: () -> Boolean,
) {
    val memory = rememberTvFocusMemory()
    // The step whose rows have focus, or get it once they are there and have something to focus. Null while the buttons have it.
    // What was saved is only for the step it was saved on.
    val rowsSaver = Saver<MutableState<OnboardingStep?>, String>(
        { it.value?.name.orEmpty() },
        { name -> mutableStateOf(step.takeIf { it.name == name }) },
    )
    var rowsOf by rememberSaveable(saver = rowsSaver) { mutableStateOf(null) }
    var asksToSkip by remember { mutableStateOf(false) }
    val presses = remember { StepPresses() }
    LaunchedEffect(presses.count) {
        delay(CHANGE_MILLIS.toLong())
        presses.isQuiet = false
    }

    val isTopPage = LocalIsTopPage.current
    // While the rows have focus, that of the buttons waits as if they were on another page
    val buttonsCanFocus = remember(isTopPage) { { isTopPage() && rowsOf == null } }
    val rowsPane = remember(step) { RowsPane(canFocus = { rowsOf == step }, enter = { rowsOf = step }) }

    fun leaveRows() {
        if (rowsOf == null) return
        rowsOf = null
        // At once, before the rows can go. Never on the button that skips.
        memory.moveTo(NEXT)
    }

    val next = key(step) {
        content.onNext {
            if (onNext(step)) {
                presses.begin()
                leaveRows()
            }
        }
    }

    fun goBack() {
        leaveRows()
        onBack()
        // To the line that led here
        if (isChanging) rowsOf = OnboardingStep.Done
    }

    // Before the panels, whose Back comes first
    BackHandler(enabled = isTopPage()) { presses.once(::goBack) }

    // The one that it opened with, so that a way that changes meanwhile isn't said again
    val position = remember(step, isChanging) { if (isChanging) null else positionOf(step, way) }
    val glow = MaterialTheme.colorScheme.primaryContainer
    Box(
        Modifier
            .fillMaxSize()
            // Focus stays on Next, so a screen reader would say nothing of the new step
            .semantics { paneTitle = listOfNotNull(position, content.title, content.text).joinToString(". ") }
            .onPreviewKeyEvent { isEnding() }
            .ignoreHeldOk(step, quietMillis = 0)
            .drawBehind {
                val radius = 420.dp.toPx()
                drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = .35f), Color.Transparent), Offset.Zero, radius), radius, Offset.Zero)
            }
    ) {
        val canSkip = !isChanging && step != OnboardingStep.Done
        CompositionLocalProvider(LocalIsTopPage provides buttonsCanFocus) {
            Column(
                Modifier
                    .padding(start = TvSizes.SafeX, top = TvSizes.SafeY, bottom = TvSizes.SafeY)
                    .width(TextWidth)
                    .fillMaxHeight()
                    .onPreviewKeyEvent {
                        // Somebody who goes on here no longer waits for the rows. The second of two quick presses was for the step before.
                        if (it.type == KeyEventType.KeyDown && !presses.isQuiet) rowsOf = null
                        false
                    }
                    .onKeyEvent {
                        val leadsToRows = it.key == Key.DirectionUp || (it.key == Key.DirectionRight && (memory.lastKey == SKIP || !canSkip))
                        if (leadsToRows && it.type == KeyEventType.KeyDown) rowsOf = step
                        leadsToRows
                    }
                    .focusProperties { onEnter = { if (rowsOf != null) cancelFocusChange() } }
                    .focusGroup()
            ) {
                Column(Modifier.weight(1f)) {
                    // It has no place on the way
                    StepBar(step, if (isChanging) emptyList() else way)
                    Spacer(Modifier.height(26.dp))
                    // Gives way to large text
                    StepPicture(content.shape, content.icon, Modifier.weight(1f, fill = false).heightIn(max = 92.dp))
                    Text(
                        content.title,
                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 34.sp, lineHeight = 40.sp),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 18.dp),
                    )
                    Text(
                        content.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp, bottom = 16.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(
                        text = when {
                            isChanging -> "Done"
                            step == OnboardingStep.Done -> "Start watching"
                            else -> "Next"
                        },
                        onClick = { presses.once(if (isChanging) ::goBack else next) },
                        modifier = Modifier.focusMemory(memory, NEXT),
                        icon = Icons.Default.PlayArrow.takeIf { step == OnboardingStep.Done },
                        primary = true,
                    )
                    if (canSkip) {
                        TvButton("Skip setup", onClick = { if (!presses.isQuiet) asksToSkip = true }, Modifier.focusMemory(memory, SKIP))
                    }
                }
            }
            RestoreFocus(memory, remember(canSkip) { if (canSkip) listOf(NEXT, SKIP) else listOf(NEXT) }, NEXT)
        }

        val focusManager = LocalFocusManager.current
        CompositionLocalProvider(
            LocalRowsPane provides rowsPane,
            LocalRowsEntrance provides rowsEntrance(step),
            LocalChangeStep provides { presses.once { if (onChange(it)) leaveRows() } },
        ) {
            // Each step keeps which row had focus
            rememberSaveableStateHolder().SaveableStateProvider(step.name) {
                content.Rows(
                    Modifier
                        .padding(start = RowsStart - RowInset, top = TvSizes.SafeY, end = TvSizes.SafeX - RowInset)
                        .onKeyEvent {
                            val isLeft = it.key == Key.DirectionLeft
                            // First within a row that has more than one thing
                            if (isLeft && it.type == KeyEventType.KeyDown && !focusManager.moveFocus(FocusDirection.Left)) leaveRows()
                            isLeft
                        }
                        .focusProperties { onEnter = { if (rowsOf != step) cancelFocusChange() } }
                        .focusGroup()
                )
            }
        }

        TvPanel(
            visible = asksToSkip,
            title = "Skip the setup?",
            subtitle = "Everything keeps its default. You find all of it in Settings, and extensions too.",
            items = listOf(TvPanelItem("go-on", "Go on") {}, TvPanelItem("skip", "Skip", onClick = onSkip)),
            onDismiss = { asksToSkip = false },
        )
    }
}

/** Lets only one press through for each step. */
private class StepPresses {
    /** From the start, because the press that opened the page can have been one of two. */
    var isQuiet = true

    /** Changes when a quiet time begins. */
    var count by mutableIntStateOf(0)
        private set

    fun begin() {
        isQuiet = true
        count++
    }

    fun once(action: () -> Unit) {
        if (isQuiet) return
        begin()
        action()
    }
}

/** Begins anew with each [step]. Null while nothing should move. */
@Composable
private fun rowsEntrance(step: OnboardingStep): (() -> Float)? {
    if (onboardingReducedMotion()) return null
    val millis = remember(step) { Animatable(0f) }
    LaunchedEffect(millis) { millis.animateTo(ROWS_ENTER_MILLIS.toFloat(), tween(ROWS_ENTER_MILLIS, easing = LinearEasing)) }
    return remember(millis) { { millis.value } }
}

@Composable
internal fun <T> changeSpec(): FiniteAnimationSpec<T> =
    if (onboardingReducedMotion()) snap() else tween(CHANGE_MILLIS, easing = FastOutSlowInEasing)

/** Null for the last page, which isn't on the [way]. */
private fun positionOf(step: OnboardingStep, way: List<OnboardingStep>) =
    if (step in way) "Step ${way.indexOf(step) + 1} of ${way.size}" else null

/** A mark for each step of the [way]. That of the current one is longer. */
@Composable
private fun StepBar(step: OnboardingStep, way: List<OnboardingStep>) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.height(6.dp).semantics {
            positionOf(step, way)?.let { contentDescription = it }
        },
    ) {
        way.forEach {
            key(it) {
                val width by animateDpAsState(if (it == step) 38.dp else 16.dp, changeSpec())
                val color by animateColorAsState(
                    when {
                        it == step -> MaterialTheme.colorScheme.primary
                        it < step -> MaterialTheme.colorScheme.secondary.copy(alpha = .6f)
                        else -> Color.White.copy(alpha = .16f)
                    },
                    changeSpec(),
                )
                Box(Modifier.width(width).fillMaxHeight().background(color, CircleShape))
            }
        }
    }
}

private class ShapeChange(val morph: Morph, val progress: Animatable<Float, *>)

/** The [icon] on a [shape], which the last one turns into. */
@Composable
private fun StepPicture(shape: RoundedPolygon, icon: ImageVector, modifier: Modifier) {
    val spec = changeSpec<Float>()
    val last = remember { arrayOf(shape) }
    val change = remember(shape) {
        ShapeChange(Morph(last[0].normalized(), shape.normalized()), Animatable(0f)).also { last[0] = shape }
    }
    LaunchedEffect(change) { change.progress.animateTo(1f, spec) }
    val color = MaterialTheme.colorScheme.primaryContainer
    val path = remember { Path() }
    Box(
        contentAlignment = Alignment.Center,
        // Drawn, because Android 12 and older show nothing of what is clipped to such a shape
        modifier = modifier.aspectRatio(1f, matchHeightConstraintsFirst = true).drawBehind {
            path.set(change.morph, change.progress.value, size)
            drawPath(path, color)
        },
    ) {
        Crossfade(icon, animationSpec = spec) {
            Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.fillMaxSize(.48f))
        }
    }
}

/** Makes this the shape of [morph] at [progress], which is 1 wide and high, as large as [size]. */
private fun Path.set(morph: Morph, progress: Float, size: Size) {
    rewind()
    morph.asCubics(progress).forEachIndexed { index, it ->
        if (index == 0) moveTo(it.anchor0X * size.width, it.anchor0Y * size.height)
        cubicTo(
            it.control0X * size.width, it.control0Y * size.height,
            it.control1X * size.width, it.control1Y * size.height,
            it.anchor1X * size.width, it.anchor1Y * size.height,
        )
    }
    close()
}
