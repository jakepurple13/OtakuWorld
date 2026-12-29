package com.programmersbox.animeworldtv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private const val SLIDE_MILLIS = 360

/** The page behind a panel dims to this much of its brightness, over this time. */
internal const val BEHIND_PANEL_BRIGHTNESS = .4f
internal const val PANEL_FADE_MILLIS = 250
private val PanelEasing = CubicBezierEasing(.2f, 0f, 0f, 1f)

/** The start edge is inside the screen, the end edge is the screen's. */
private val PanelStart = 24.dp
private val PanelEnd = TvSizes.SafeX

/** The keys that count as OK, the same ones a clickable reacts to. */
internal val OkKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar)

/**
 * One row of a [TvPanel].
 *
 * @param header a heading above this row, for the first row of a group
 * @param checked for a row that is on or off, next to others that can be on too. Unlike [selected] it doesn't decide
 * where focus starts.
 * @param closes whether choosing this row closes the panel. It closes before [onClick] runs, so [onClick] may open
 * the next one.
 * @param onLeftRight gets -1 for Left and 1 for Right, for a row with a value to change
 * @param onStep the same for a value that changes at a rate one can follow while the key is held
 */
data class TvPanelItem(
    val key: String,
    val title: String,
    val detail: String? = null,
    val icon: ImageVector? = null,
    val header: String? = null,
    val selected: Boolean = false,
    val checked: Boolean? = null,
    val closes: Boolean = true,
    val trailing: ImageVector? = null,
    val onLeftRight: ((direction: Int) -> Unit)? = null,
    val onStep: ((up: Boolean) -> Unit)? = null,
    val onClick: () -> Unit,
)

/** The right-side panel with a list of choices. Focus starts on the selected one, or else on the first. See [TvPanelFrame]. */
@Composable
fun TvPanel(
    visible: Boolean,
    title: String,
    subtitle: String?,
    items: List<TvPanelItem>,
    onDismiss: () -> Unit,
    ignoreOkMillis: Long = 0,
    dim: Float = 1f - BEHIND_PANEL_BRIGHTNESS,
) {
    // The caller's rows often go as it closes. If the one with focus went while the page can't take focus back yet, Android
    // would focus the first item of the page.
    val shown = rememberWhile(visible, items)
    val selected = shown.indexOfFirst { it.selected }.coerceAtLeast(0)
    // New each time it opens, also while it still slides away and when the page was left in between
    val memory = rememberWhile(visible, remember(visible) { TvFocusMemory(null) })
    val listState = remember(memory) { LazyListState(firstVisibleItemIndex = selected) }
    TvPanelFrame(visible, title, subtitle, onDismiss, ignoreOkMillis, dim) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = PanelStart, end = PanelEnd, top = 4.dp, bottom = TvSizes.SafeY),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            // As wide as the panel, or the list would cut the edges off the grown row. It is centered between
            // the paddings, so move it by half their difference.
            modifier = Modifier
                .weight(1f)
                .offset(x = (PanelEnd - PanelStart) / 2)
                .requiredWidth(TvSizes.PanelWidth),
        ) {
            items(shown, key = { it.key }) { item ->
                Column(Modifier.animateItem()) {
                    if (item.header != null) {
                        Text(
                            item.header,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                        )
                    }
                    TvRow(
                        title = item.title,
                        detail = item.detail,
                        leading = item.icon,
                        trailing = item.trailing ?: Icons.Default.Check.takeIf { item.checked == true },
                        selected = item.selected,
                        onClick = {
                            if (item.closes) onDismiss()
                            item.onClick()
                        },
                        modifier = Modifier.leftRight(item.onLeftRight).steps(item.onStep).checked(item.checked).focusMemory(memory, item.key),
                    )
                }
            }
        }
        val keys = remember(shown) { shown.map { it.key } }
        val fallback = remember(memory) { FocusFallback(whileEmpty = "") }
        // When the row with focus goes, the one that took its place
        val neighbor = if (keys.isEmpty()) "" else {
            fallback.update(keys, last = Snapshot.withoutReadObservation { memory.lastKey }, start = "")
        }
        RestoreFocus(memory, keys, neighbor.ifEmpty { shown.getOrNull(selected)?.key })
    }
}

private fun Modifier.checked(checked: Boolean?) =
    if (checked == null) this else semantics { toggleableState = ToggleableState(checked) }

private fun Modifier.leftRight(onPress: ((direction: Int) -> Unit)?) = if (onPress == null) this else onKeyEvent {
    val direction = when (it.key) {
        Key.DirectionLeft -> -1
        Key.DirectionRight -> 1
        else -> return@onKeyEvent false
    }
    if (it.type == KeyEventType.KeyDown) onPress(direction)
    true
}

/**
 * The right-side panel every choice uses, with any [content]. Put it last in a box that fills the screen.
 *
 * While it is [visible] focus can't leave it, and Back calls [onDismiss]. When it closes, focus goes back to whatever
 * opened it. The press that opened it never reaches [content], even when OK is held down past that point.
 *
 * @param ignoreOkMillis how long OK does nothing after the panel opens, for one that opens by itself
 * @param dim how much the page behind it darkens, from 0 to 1
 */
@Composable
fun TvPanelFrame(
    visible: Boolean,
    title: String,
    subtitle: String?,
    onDismiss: () -> Unit,
    ignoreOkMillis: Long = 0,
    dim: Float = 1f - BEHIND_PANEL_BRIGHTNESS,
    content: @Composable ColumnScope.() -> Unit,
) {
    // The caller's data is often gone once the panel closes, but it still has to slide away
    val shown = rememberWhile(visible, PanelContent(title, subtitle, content))
    val holdFocus = holdFocus(visible)
    BackHandler(enabled = visible, onBack = onDismiss)

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(tween(PANEL_FADE_MILLIS)), exit = fadeOut(tween(PANEL_FADE_MILLIS))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dim))
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(tween(SLIDE_MILLIS, easing = PanelEasing)) { it },
            exit = slideOutHorizontally(tween(SLIDE_MILLIS, easing = PanelEasing)) { it },
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            val tracker = LocalTvFocusTracker.current
            DisposableEffect(tracker) {
                tracker.shownPanels++
                onDispose { tracker.shownPanels-- }
            }
            val panel = remember { FocusRequester() }
            val heading = remember { FocusRequester() }
            var hasFocus by remember { mutableStateOf(false) }
            // Only when there is nothing else to focus, such as in a panel of plain text
            var headingTakesFocus by remember { mutableStateOf(false) }

            LaunchedEffect(visible, hasFocus) {
                if (!visible || hasFocus) return@LaunchedEffect
                snapshotFlow { tracker.isCovered }.first { !it }
                // Lazy content is laid out by the next frame
                withFrameNanos { }
                // It came back by itself
                if (hasFocus) return@LaunchedEffect
                if (!panel.requestFocus()) {
                    headingTakesFocus = true
                    heading.requestFocus()
                }
            }

            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Column(
                    Modifier
                        .width(TvSizes.PanelWidth)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surface)
                        .semantics { paneTitle = shown.title }
                        .ignoreHeldOk(visible, ignoreOkMillis)
                        .focusRequester(panel)
                        .onFocusChanged { hasFocus = it.hasFocus }
                        .then(holdFocus)
                        .focusGroup()
                        .padding(start = PanelStart, end = PanelEnd, top = 30.dp)
                ) {
                    Text(
                        shown.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .focusRequester(heading)
                            .onFocusChanged { if (!it.isFocused) headingTakesFocus = false }
                            .focusProperties { canFocus = headingTakesFocus }
                            .focusable(),
                    )
                    shown.subtitle?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    shown.content(this)
                }
            }
        }
    }
}

/**
 * A page of its own over a page that has to stay as it is. Put it after that page's content. Focus and Back do the same as
 * in a [TvPanelFrame]. The [content] decides where focus begins, with `RestoreFocus`.
 */
@Composable
fun TvPageOver(visible: Boolean, title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val holdFocus = holdFocus(visible)
    BackHandler(enabled = visible, onBack = onDismiss)
    AnimatedVisibility(visible, enter = fadeIn(tween(PANEL_FADE_MILLIS)), exit = fadeOut(tween(PANEL_FADE_MILLIS))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .semantics { paneTitle = title }
                .ignoreHeldOk(visible, quietMillis = 0)
                .then(holdFocus)
                .focusGroup()
        ) { content() }
    }
}

/** Keeps focus inside while this is the top one of what is open, and gives it back to what opened this. */
@Composable
private fun holdFocus(visible: Boolean): Modifier {
    val tracker = LocalTvFocusTracker.current
    // Read here because the panel is about to take focus
    val opener = remember(visible) { if (visible) tracker.opener() else null }
    val isTopPage = LocalIsTopPage.current
    val currentOpener by rememberUpdatedState(opener)
    fun isOnTop() = currentOpener?.let(tracker::isTop) == true

    DisposableEffect(opener) {
        if (opener != null) tracker.onOpen(opener)
        onDispose { if (opener != null) tracker.onClose(opener) }
    }
    return Modifier.focusProperties {
        // Another page or what covers everything can open by itself, and needs focus then
        onExit = { if (isOnTop() && isTopPage() && !tracker.isCovered) cancelFocusChange() }
        onEnter = { if (!isOnTop()) cancelFocusChange() }
    }
}

private class PanelContent(
    val title: String,
    val subtitle: String?,
    val content: @Composable ColumnScope.() -> Unit,
)

/** [value], or the last one from while [current] was true. */
@Composable
internal fun <T> rememberWhile(current: Boolean, value: T): T {
    val held = remember { arrayOf<Any?>(value) }
    if (current) held[0] = value
    @Suppress("UNCHECKED_CAST")
    return held[0] as T
}

/**
 * Holding OK can open the panel while the key is still down. The repeats and the key-up that follow would press
 * whatever is focused in it, so OK only counts from the first new key-down, at least [quietMillis] after [step] began.
 */
@Composable
internal fun Modifier.ignoreHeldOk(step: Any?, quietMillis: Long): Modifier {
    val guard = remember(step) { OkGuard(quiet = quietMillis > 0) }
    LaunchedEffect(guard) {
        delay(quietMillis)
        guard.quiet = false
    }
    return onPreviewKeyEvent {
        if (it.key !in OkKeys) return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0 && !guard.quiet) guard.pressed = true
        !guard.pressed
    }
}

private class OkGuard(var quiet: Boolean) {
    var pressed = false
}
