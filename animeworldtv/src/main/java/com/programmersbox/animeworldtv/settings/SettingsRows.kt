package com.programmersbox.animeworldtv.settings

import android.os.SystemClock
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.player.ProgressRing
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.FocusSurface
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvSwitch
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory

/** How long a press on a switch waits for the stored value, for one that comes before it. */
private const val QUICK_PRESS_MILLIS = 1_000L

/** The shortest time between two steps while Left or Right is held. A remote repeats it every 50 ms. */
private const val STEP_MILLIS = 120L

/** How far the list goes beyond its rows on both sides, so that it doesn't cut off a focused one. */
internal val RowInset = 8.dp

/**
 * One line of [SettingsRows].
 *
 * [enabled] is false for a row that can't be used now. It can still have focus, so that [detail] can say why.
 */
sealed interface SettingsRow {
    /** Not used by another row of the list. */
    val key: String
    val title: String
    val detail: String?
    val icon: ImageVector?

    /** Instead of [icon], for one with colors of its own. */
    val image: (@Composable () -> Unit)? get() = null
    val enabled: Boolean get() = true
}

/**
 * Opens or starts something.
 *
 * @param value what is set now
 * @param busy while what it started is running. OK only calls [onBusy] then.
 * @param announces whether a screen reader says it when [detail] changes, for an answer that comes later
 */
class OpenRow(
    override val key: String,
    override val title: String,
    override val detail: String? = null,
    override val icon: ImageVector? = null,
    val value: String? = null,
    override val enabled: Boolean = true,
    val busy: Boolean = false,
    val announces: Boolean = false,
    val onBusy: () -> Unit = {},
    val onClick: () -> Unit,
) : SettingsRow

/**
 * For what [onChange] can store at once. What asks first, or can take long, is an [OpenRow].
 *
 * @param on the stored value. The row never shows another one.
 */
class SwitchRow(
    override val key: String,
    override val title: String,
    override val detail: String? = null,
    override val icon: ImageVector? = null,
    val on: Boolean,
    override val enabled: Boolean = true,
    override val image: (@Composable () -> Unit)? = null,
    val onChange: (Boolean) -> Unit,
) : SettingsRow

/**
 * Opens a panel with one row for each of [options].
 *
 * @param optionDetail what the panel says about an option
 */
class ChoiceRow<T>(
    override val key: String,
    override val title: String,
    override val detail: String? = null,
    override val icon: ImageVector? = null,
    val options: List<T>,
    val selected: T,
    val label: (T) -> String,
    val optionDetail: (T) -> String? = { null },
    override val enabled: Boolean = true,
    val onSelect: (T) -> Unit,
) : SettingsRow

/**
 * Left and Right change it while it has focus.
 *
 * @param onStep can be called again before [value] shows the last step, so it has to count from what is stored
 */
class StepRow(
    override val key: String,
    override val title: String,
    override val detail: String? = null,
    override val icon: ImageVector? = null,
    val value: String,
    override val enabled: Boolean = true,
    val onStep: (up: Boolean) -> Unit,
) : SettingsRow

/** Something to read. It can have focus, so that the list scrolls to it. */
class InfoRow(
    override val key: String,
    override val title: String,
    override val detail: String? = null,
    override val icon: ImageVector? = null,
) : SettingsRow

/**
 * Things beside each other that can each have focus, such as cards, with whatever belongs to them. For the list it is one row:
 * coming to it always leads to the thing at [start].
 *
 * @param title only for screen readers
 * @param start the one that is chosen now, as [RowItems.place] knows it
 */
internal class ItemsRow(
    override val key: String,
    override val title: String,
    val start: String,
    val content: @Composable (RowItems) -> Unit,
) : SettingsRow {
    override val detail: String? get() = null
    override val icon: ImageVector? get() = null
}

/** The things of an [ItemsRow]. */
@Stable
internal class RowItems(private val onPress: () -> Unit) {
    private val places = HashMap<String, FocusRequester>()
    internal var start = ""

    /** Marks the thing at [key]. Goes before what gives it focus. */
    fun place(key: String): Modifier = Modifier.focusRequester(places.getOrPut(key) { FocusRequester() })

    /** Call it when the thing at [key] is pressed. An air mouse can press one that has no focus. */
    fun press(key: String) {
        onPress()
        places[key]?.requestFocus()
    }

    /** Moves focus to the one that is chosen now. */
    fun goToStart() {
        places[start]?.requestFocus()
    }
}

/** The pane that [SettingsRows] are in, when they share the page with something else that has focus. */
@Stable
internal class RowsPane(val canFocus: () -> Boolean, val enter: () -> Unit)

/** Only for the rows. Their panels are above the whole page, and take focus wherever it is. */
internal val LocalRowsPane = staticCompositionLocalOf { RowsPane(canFocus = { true }, enter = {}) }

/** How long the rows are coming in already, in milliseconds, on a page where they come in one after the other. */
internal val LocalRowsEntrance = staticCompositionLocalOf<(() -> Float)?> { null }

private const val ROW_ENTER_MILLIS = 200
private const val ROW_DELAY_MILLIS = 50

/** The rows below it come in together with it. Without scrolling, a page has about as many. */
private const val LAST_DELAYED_ROW = 4

/** Until the last one is there. */
internal const val ROWS_ENTER_MILLIS = LAST_DELAYED_ROW * ROW_DELAY_MILLIS + ROW_ENTER_MILLIS

/** Lets something that isn't one of [SettingsRows] come in as the row at [index] does, where [LocalRowsEntrance] is given. */
@Composable
internal fun Modifier.comesIn(index: Int): Modifier {
    val millis = LocalRowsEntrance.current ?: return this
    return graphicsLayer {
        val time = millis() - index.coerceAtMost(LAST_DELAYED_ROW) * ROW_DELAY_MILLIS
        val shown = LinearOutSlowInEasing.transform((time / ROW_ENTER_MILLIS).coerceIn(0f, 1f))
        alpha = shown
        translationY = (1 - shown) * 16.dp.toPx()
    }
}

/**
 * A list of settings, with its own focus. Put it in a box that fills the screen, because its panels cover that.
 *
 * @param rows empty only while they aren't known yet
 * @param modifier where the list is. Its rows begin [RowInset] further in.
 */
@Composable
internal fun SettingsRows(rows: List<SettingsRow>, modifier: Modifier = Modifier) {
    val memory = rememberTvFocusMemory()
    val listState = rememberLazyListState()
    var choosing by remember { mutableStateOf<String?>(null) }
    val keys = rows.map { it.key }.let { remember(it) { it } }
    val pane = LocalRowsPane.current

    // An empty list would forget how far it was scrolled
    if (rows.isNotEmpty()) {
        KeepFocusInView(listState, memory, keys)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = RowInset, end = RowInset, top = 4.dp, bottom = TvSizes.SafeY),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = modifier.fillMaxSize(),
        ) {
            itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                SettingsLine(
                    row = row,
                    // An air mouse can press one that has no focus. Before its panel opens, which gives focus back to it.
                    onPress = {
                        if (!pane.canFocus()) {
                            pane.enter()
                            // Or the pane would begin on another row
                            memory.goTo(row.key)
                        }
                        memory.moveTo(row.key)
                    },
                    onChoose = { choosing = row.key },
                    modifier = Modifier.animateItem().comesIn(index).focusMemory(memory, row.key),
                )
            }
        }
    }

    ChoicePanel(rows.find { it.key == choosing } as? ChoiceRow<*>, onDismiss = { choosing = null })

    val fallback = rememberSaveable(saver = remember { FocusFallback.saver(whileEmpty = "") }) { FocusFallback(whileEmpty = "") }
    // Unobserved, or every focus move would run this again
    val last = Snapshot.withoutReadObservation { memory.lastKey }
    val isTopPage = LocalIsTopPage.current
    // The focus of the rows waits for their pane as if that were a page
    CompositionLocalProvider(LocalIsTopPage provides remember(isTopPage, pane) { { isTopPage() && pane.canFocus() } }) {
        RestoreFocus(memory, keys, keys.firstOrNull()?.let { fallback.update(keys, last, start = it) })
    }
}

/** Open while [row] isn't null. */
@Composable
private fun ChoicePanel(row: ChoiceRow<*>?, onDismiss: () -> Unit) = TvPanel(
    visible = row != null,
    title = row?.title.orEmpty(),
    subtitle = row?.detail,
    items = row?.items().orEmpty(),
    onDismiss = onDismiss,
)

private fun <T> ChoiceRow<T>.items(header: String? = null, closes: Boolean = true) = options.mapIndexed { index, option ->
    TvPanelItem(
        key = "$key $index",
        title = label(option),
        detail = optionDetail(option),
        header = header.takeIf { index == 0 },
        selected = option == selected,
        closes = closes,
    ) { onSelect(option) }
}

/**
 * Several rows in one panel, which stays open until Back. The first one gives it its title.
 *
 * @param rows only [ChoiceRow]s and [StepRow]s
 */
@Composable
internal fun RowsPanel(visible: Boolean, rows: List<SettingsRow>, onDismiss: () -> Unit) = TvPanel(
    visible = visible,
    title = rows.firstOrNull()?.title.orEmpty(),
    subtitle = rows.firstOrNull()?.detail,
    items = rows.flatMapIndexed { index, row ->
        when (row) {
            is ChoiceRow<*> -> row.items(header = row.title.takeIf { index > 0 }, closes = false)
            is StepRow -> listOf(
                TvPanelItem(
                    key = row.key,
                    title = row.title,
                    detail = "${row.value}. Left and Right change it.",
                    closes = false,
                    onLeftRight = { row.onStep(it > 0) },
                ) {}
            )

            else -> error("${row.key} has nothing to choose")
        }
    },
    onDismiss = onDismiss,
)

@Composable
private fun SettingsLine(row: SettingsRow, onPress: () -> Unit, onChoose: () -> Unit, modifier: Modifier) {
    when (row) {
        is OpenRow -> Line(row, onPress, { if (row.busy) row.onBusy() else row.onClick() }, modifier, row.value, row.announces) { color ->
            if (row.busy) {
                ProgressRing(20.dp, width = 2.dp, color = color, track = color.copy(alpha = .19f))
            } else {
                EndIcon(Icons.Default.ChevronRight, color)
            }
        }

        is ChoiceRow<*> -> Line(row, onPress, onChoose, modifier, row.selectedLabel()) { EndIcon(Icons.Default.ChevronRight, it) }

        is SwitchRow -> {
            val presses = remember { SwitchPresses() }
            LaunchedEffect(row.on) { presses.onStored(row.on) }
            Line(
                row = row,
                onPress = onPress,
                onClick = { row.onChange(presses.next(row.on, SystemClock.uptimeMillis())) },
                modifier = modifier.semantics { toggleableState = ToggleableState(row.on) },
            ) {
                TvSwitch(checked = row.on, enabled = row.enabled)
            }
        }

        is StepRow -> Line(row, onPress, {}, modifier.steps(row.onStep.takeIf { row.enabled })) { color ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                EndIcon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, color)
                Text(
                    row.value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = color,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 40.dp, max = 180.dp),
                )
                EndIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, color)
            }
        }

        is InfoRow -> Line(row, onPress, {}, modifier)

        is ItemsRow -> Items(row, onPress, modifier)
    }
}

internal fun <T> ChoiceRow<T>.selectedLabel() = label(selected)

@Composable
private fun Items(row: ItemsRow, onPress: () -> Unit, modifier: Modifier) {
    val currentOnPress by rememberUpdatedState(onPress)
    val items = remember { RowItems { currentOnPress() } }
    items.start = row.start
    Box(
        modifier
            .fillMaxWidth()
            .semantics { contentDescription = row.title }
            .focusProperties { onEnter = { items.goToStart() } }
            .focusGroup()
    ) { row.content(items) }
}

/**
 * @param onPress also while the row can't be used
 * @param end gets the color of what can't be used while the row isn't enabled
 */
@Composable
private fun Line(
    row: SettingsRow,
    onPress: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier,
    value: String? = null,
    announces: Boolean = false,
    end: (@Composable (Color) -> Unit)? = null,
) {
    FocusSurface(
        onClick = {
            onPress()
            if (row.enabled) onClick()
        },
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = .07f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        focusedScale = 1.02f,
        minHeight = 46.dp,
        padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        spacing = 14.dp,
        modifier = modifier
            .fillMaxWidth()
            .then(if (row.enabled) Modifier else Modifier.semantics { disabled() }),
    ) {
        val color = LocalContentColor.current.let { if (row.enabled) it else it.copy(alpha = .5f) }
        row.image?.invoke() ?: row.icon?.let { EndIcon(it, color) }
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.bodyMedium, color = color)
            // Each has its own lines, so none of them pushes another out
            listOfNotNull(value, row.detail).forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    // Not dimmed further in a row that isn't enabled, because it says why
                    color = LocalContentColor.current.copy(alpha = .75f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (announces) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                )
            }
        }
        end?.invoke(color)
    }
}

@Composable
private fun EndIcon(icon: ImageVector, color: Color) =
    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))

/** Decides what a press on a switch asks for. */
private class SwitchPresses {
    /** What the last press asked for. Null once that is what is stored. */
    private var asked: Boolean? = null
    private var time = 0L
    private var failures = 0

    /** @param on what is stored, which can still be older than what the last presses asked for */
    fun next(on: Boolean, now: Long): Boolean {
        // What wasn't stored won't come
        val last = asked.takeIf { now - time < QUICK_PRESS_MILLIS && failures == failedSaves } ?: on
        time = now
        failures = failedSaves
        return (!last).also { asked = it }
    }

    fun onStored(on: Boolean) {
        if (on == asked) asked = null
    }
}

/** Keeps Left and Right for [onStep]. Without it they do what they do in every row. */
@Composable
private fun Modifier.steps(onStep: ((up: Boolean) -> Unit)?): Modifier {
    val keys = remember { StepKeys() }
    if (onStep == null) return this
    return onFocusChanged { if (!it.hasFocus) keys.release() }.onKeyEvent {
        if (it.key != Key.DirectionLeft && it.key != Key.DirectionRight) return@onKeyEvent false
        val event = it.nativeKeyEvent
        if (it.type == KeyEventType.KeyDown && keys.press(event.repeatCount, event.eventTime)) onStep(it.key == Key.DirectionRight)
        true
    }
}

private class StepKeys {
    private var isPressed = false
    private var lastStep = 0L

    /** Whether to step. Not for the repeats of a key that was already down when the row got focus. */
    fun press(repeat: Int, time: Long): Boolean {
        if (repeat == 0) isPressed = true
        if (!isPressed || (repeat > 0 && time - lastStep < STEP_MILLIS)) return false
        lastStep = time
        return true
    }

    fun release() {
        isPressed = false
    }
}
