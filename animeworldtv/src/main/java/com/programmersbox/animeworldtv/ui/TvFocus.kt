package com.programmersbox.animeworldtv.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.toOffset
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * Remembers which item of a screen had focus. Mark the items with [focusMemory] and put one [RestoreFocus]
 * on the screen.
 */
@Stable
class TvFocusMemory internal constructor(lastKey: String?) {

    /** The item that has focus, or had it before focus went to a panel or another screen. */
    var lastKey by mutableStateOf(lastKey)
        private set

    private var focusedKey: String? = null

    /** The items that are laid out now. A lazy list has only a few of its keys here. */
    private val placed = mutableStateMapOf<String, FocusMemoryNode>()

    /** What [RestoreFocus] was last given. Null while it isn't on screen. */
    private var keys by mutableStateOf<List<String>?>(null)
    private var first by mutableStateOf<String?>(null)

    /** The [RestoreFocus] that gave them. */
    private var owner: Any? = null

    /** [RestoreFocus] has to focus something. Stays true until there is something to focus. */
    private var pending by mutableStateOf(false)

    /** The item that should get focus, if it is there. */
    private var wanted: String? = null

    /** The item that got focus because [wanted] wasn't there. Null once the user moves. */
    private var standIn: String? = null

    /** Where the last item was in [keys], to find a neighbor once it is gone. */
    private var lastIndex = 0

    /** Which item gets focus when it comes back to the page, given the one that had it last. */
    internal var onReturn: (String?) -> String? = { it }

    internal val hasFocus get() = focusedKey != null

    /** Whether a [RestoreFocus] is on screen for this. */
    internal val isRestored get() = keys != null

    // Unobserved, or the composition that calls this would run again after its own changes and on every focus move
    internal fun update(owner: Any, keys: List<String>, first: String?) = Snapshot.withoutReadObservation {
        this.owner = owner
        val oldKeys = this.keys
        val oldFirst = this.first
        if (keys == oldKeys && first == oldFirst) return@withoutReadObservation
        this.keys = keys
        this.first = first
        rememberIndex(oldKeys.orEmpty())

        val focused = focusedKey
        when {
            oldKeys == null -> {
                wanted = onReturn(lastKey)
                pending = true
            }

            pending || focused == null -> Unit

            focused !in keys -> {
                wanted = focused
                pending = true
            }

            // The screen was still loading when it got focus, and now the right item is there
            focused == standIn && (keys.contains(wanted) || (focused == oldFirst && first != oldFirst)) -> pending = true
        }
    }

    /** Does nothing when another [RestoreFocus] took over, such as that of the next tab. It is there before the old one goes. */
    internal fun leave(owner: Any) {
        if (this.owner !== owner) return
        keys = null
        first = null
    }

    /** For a page that comes back before it was gone, so its composition never ended. */
    internal fun restoreAgain() {
        wanted = onReturn(lastKey)
        pending = true
    }

    /** [canTakeFocus] has to read snapshot state, because this waits for it to change. */
    internal suspend fun restoreWhenNeeded(canTakeFocus: () -> Boolean) {
        while (true) {
            snapshotFlow { pending && canTakeFocus() && canFocusAny() }.first { it }
            // Items that just arrived are laid out by the next frame. What is still missing then is scrolled off.
            val target = target()
            if (target != null && target !in placed) withFrameNanos { }
            // The menu may have opened or the page may have started to leave during that frame
            if (canTakeFocus()) focusBest()
        }
    }

    /** Focuses the item that had focus last, or the best one left. With none on screen, the next to arrive gets it. */
    internal fun focusAgain(): Boolean {
        wanted = onReturn(lastKey)
        val focused = focusBest()
        // What takes the place of a removed item may be new, and laid out only by the next frame
        if (focused && target() !in placed) pending = true
        return focused
    }

    internal fun isPlaced(key: String) = key in placed

    /** Focuses the item, as a move by the user. */
    internal fun moveTo(key: String): Boolean = placed[key]?.takeFocus() == true

    /** Focuses the item as soon as the page may have focus. For what needs the user, which can also come before the page. */
    internal fun goTo(key: String) {
        wanted = key
        pending = true
    }

    /** False while only removed items are still laid out. */
    private fun canFocusAny(): Boolean {
        val keys = keys.orEmpty()
        return placed.keys.any { it == first || it in keys }
    }

    private fun target() = wanted?.takeIf { it in keys.orEmpty() } ?: first

    private fun focusBest(): Boolean {
        pending = !canFocusAny()
        if (pending) return false
        val keys = keys.orEmpty()
        rememberIndex(keys)
        val focused = target()?.takeIf(::focus)
            ?: first?.takeIf(::focus)
            ?: placed.keys.filter { it in keys }
                .sortedBy { abs(keys.indexOf(it) - lastIndex) }
                .firstOrNull(::focus)
        standIn = focused.takeIf { it != wanted }
        return focused != null
    }

    private fun focus(key: String): Boolean {
        val node = placed[key] ?: return false
        // Set first, so that onFocused doesn't take this for a move by the user
        standIn = key
        return node.takeFocus()
    }

    private fun rememberIndex(keys: List<String>) {
        val index = keys.indexOf(lastKey)
        if (index >= 0) lastIndex = index
    }

    internal fun onFocused(key: String) {
        focusedKey = key
        lastKey = key
        if (!pending && key != standIn) {
            wanted = null
            standIn = null
        }
    }

    internal fun onUnfocused(key: String) {
        if (focusedKey == key) focusedKey = null
    }

    internal fun onPlaced(key: String, node: FocusMemoryNode) {
        placed[key] = node
    }

    internal fun onGone(key: String, node: FocusMemoryNode) {
        if (placed[key] === node) placed.remove(key)
        onUnfocused(key)
    }

    internal companion object {
        // An empty list stands for "nothing yet", because a saver can't tell null from "nothing saved"
        val Saver = Saver<TvFocusMemory, List<String>>(
            save = { listOfNotNull(it.lastKey) },
            restore = { TvFocusMemory(it.firstOrNull()) },
        )
    }
}

/** Survives leaving the screen and coming back to it. */
@Composable
fun rememberTvFocusMemory(): TvFocusMemory = rememberSaveable(saver = TvFocusMemory.Saver) { TvFocusMemory(null) }

/** Makes [memory] remember this item, as [key], when it or anything in it has focus. */
fun Modifier.focusMemory(memory: TvFocusMemory, key: String): Modifier = this then FocusMemoryElement(memory, key)

/**
 * Focuses [TvFocusMemory.lastKey] if it is still in [keys], else [first]. Runs on entry and when the focused key
 * leaves [keys].
 *
 * [keys] must list every [focusMemory] key of the screen, in order. If the item to focus is scrolled off, the nearest
 * one on screen gets focus. If the screen is still loading, focus moves on to the remembered item or the new [first]
 * once they arrive, unless the user already moved. While the side menu is open, the page is leaving or everything is
 * covered, all of this waits.
 */
@Composable
fun RestoreFocus(memory: TvFocusMemory, keys: List<String>, first: String?) {
    // Not in an effect: by then a removed item is gone, and with it the knowledge that it had focus
    val owner = remember { Any() }
    memory.update(owner, keys, first)
    val tracker = LocalTvFocusTracker.current
    val isTopPage = LocalIsTopPage.current
    LaunchedEffect(memory, tracker, isTopPage) { memory.restoreWhenNeeded { isTopPage() && !tracker.menuOpen && !tracker.isCovered } }
    LaunchedEffect(memory, isTopPage) {
        // The first value is not a return
        snapshotFlow(isTopPage).drop(1).filter { it }.collect { memory.restoreAgain() }
    }
    DisposableEffect(memory) { onDispose { memory.leave(owner) } }
}

/**
 * Keeps the item that has focus, or had it last, on screen when the items of a list change, also while the page was away.
 * Put it before the list, and only while the list has its items.
 *
 * @param keys the key of every item in the list, in order. Those that can have focus use it for [focusMemory] too.
 */
@Composable
internal fun KeepFocusInView(state: LazyListState, memory: TvFocusMemory, keys: List<String>) {
    val place = rememberSaveable(saver = FocusPlace.Saver) { FocusPlace(-1) }
    // While composing, or the list would first follow the item that was at its top
    remember(keys) {
        Snapshot.withoutReadObservation {
            val layout = state.layoutInfo
            place.update(
                memory = memory,
                keys = keys,
                shown = layout.visibleItemsInfo.firstOrNull { it.key == memory.lastKey }?.let { it.offset to it.size },
                end = layout.viewportEndOffset - layout.afterContentPadding,
                scroll = state::requestScrollToItem,
            )
        }
    }
}

/** As the one for a list. */
@Composable
internal fun KeepFocusInView(state: LazyGridState, memory: TvFocusMemory, keys: List<String>) {
    val place = rememberSaveable(saver = FocusPlace.Saver) { FocusPlace(-1) }
    remember(keys) {
        Snapshot.withoutReadObservation {
            val layout = state.layoutInfo
            place.update(
                memory = memory,
                keys = keys,
                shown = layout.visibleItemsInfo.firstOrNull { it.key == memory.lastKey }?.let { it.offset.y to it.size.height },
                end = layout.viewportEndOffset - layout.afterContentPadding,
                scroll = state::requestScrollToItem,
            )
        }
    }
}

/** @param restored where the item was when the page was left. The list remembers its own position then. */
private class FocusPlace(private val restored: Int) {
    private var index: () -> Int = { -1 }

    /**
     * @param shown the offset and the size of the item, if it is on screen
     * @param end where the list ends on screen
     */
    fun update(memory: TvFocusMemory, keys: List<String>, shown: Pair<Int, Int>?, end: Int, scroll: (index: Int, offset: Int) -> Unit) {
        index = { keys.indexOf(memory.lastKey) }
        val now = index()
        if (now < 0) return
        if (shown != null) {
            // The others move around it
            val (offset, size) = shown
            scroll(now, -offset.coerceAtMost(end - size).coerceAtLeast(0))
        } else if (now != restored) {
            scroll(now, 0)
        }
    }

    companion object {
        val Saver = Saver<FocusPlace, Int>(save = { it.index() }, restore = ::FocusPlace)
    }
}

/**
 * Decides the `first` of [RestoreFocus] for a page whose items can go: which one gets focus when the one that had it is
 * gone, or when none had it yet.
 *
 * @param whileEmpty the item to begin with while there is nothing better
 */
internal class FocusFallback(private val whileEmpty: String) {
    private var keys = emptyList<String>()
    private var key = whileEmpty

    /**
     * @param last the item that has focus or had it last
     * @param start the item to begin with. It is only followed until it isn't [whileEmpty], because focus that moves by
     * itself makes the user press OK on something else.
     * @param instead gets the item that is gone and the one that took its place, and may choose another one
     */
    fun update(
        newKeys: List<String>,
        last: String?,
        start: String,
        instead: (gone: String, next: String) -> String = { _, next -> next },
    ): String {
        if (newKeys === keys) return key
        val left = newKeys.toSet()
        val goneFrom = if (last in left) -1 else keys.indexOf(last)
        if (goneFrom >= 0) {
            // What took its place: the item after the nearest one above it that is still there
            val above = (goneFrom - 1 downTo 0).firstOrNull { keys[it] in left }?.let { newKeys.indexOf(keys[it]) } ?: -1
            key = instead(keys[goneFrom], newKeys[(above + 1).coerceAtMost(newKeys.lastIndex)])
        } else if (key == whileEmpty || key !in left) {
            key = start
        }
        keys = newKeys
        return key
    }

    companion object {
        /** For a page whose items can go while another page is over it. */
        fun saver(whileEmpty: String) = listSaver<FocusFallback, String>(
            save = { listOf(it.key) + it.keys },
            restore = { saved ->
                FocusFallback(whileEmpty).apply {
                    key = saved.first()
                    keys = saved.drop(1)
                }
            },
        )
    }
}

/** Knows what has focus, so that a panel can give it back. */
internal class TvFocusTracker {
    var memory: TvFocusMemory? = null
    var control: FocusTrackerNode? = null

    /** The open side menu keeps focus, so [RestoreFocus] waits until it closes. */
    var menuOpen by mutableStateOf(false)

    /** The page shows something over all of itself, so the menu has to go until it is done. */
    var pageCoversMenu by mutableStateOf(false)

    /** The open panels, the top one last. */
    private val panels = mutableListOf<Opener>()

    /** What had focus before something covered all pages, the menu and their panels. */
    private var beforeCover by mutableStateOf<Opener?>(null)

    /** How many of [panels] were open then. */
    private var coveredPanels = 0

    /**
     * Something that opened by itself is over everything this knows. What is under it, or opens there, waits for focus until
     * that is gone.
     */
    val isCovered get() = beforeCover != null

    /** Whether any panel is open, for what is drawn over a page and has to dim with it. */
    var panelOpen by mutableStateOf(false)
        private set

    /** How many panels are on the screen, also while they slide away. */
    var shownPanels by mutableIntStateOf(0)

    /** The open panels with a text field, whose text is gone when another page opens. */
    var textPanels by mutableIntStateOf(0)

    /** What has focus now. Read it before the panel takes focus. */
    fun opener(): Opener = Opener(
        memory = memory?.takeIf { it.hasFocus },
        control = control,
        behind = beforeCover?.takeIf { panels.size <= coveredPanels } ?: panels.lastOrNull(),
    )

    /** Call it before what covers everything takes focus. That needs a tracker of its own. */
    fun cover() {
        coveredPanels = panels.size
        beforeCover = opener()
    }

    /** Gives focus back to what had it, unless something else opened meanwhile. */
    fun uncover() {
        val before = beforeCover
        beforeCover = null
        before?.focus()
    }

    fun isTop(opener: Opener) = panels.lastOrNull() === opener

    fun onOpen(opener: Opener) {
        panels += opener
        panelOpen = true
    }

    fun onClose(opener: Opener) {
        panels -= opener
        panelOpen = panels.isNotEmpty()
        opener.focus()
    }

    /** Whatever had focus when a panel opened. [behind] is the panel it was in, which may be gone by now. */
    class Opener(
        private val memory: TvFocusMemory?,
        private val control: FocusTrackerNode?,
        private val behind: Opener?,
    ) {
        fun focus(): Boolean = focusHere() || behind?.focus() == true

        // The memory knows when its item is about to be removed, and the control doesn't
        private fun focusHere() =
            if (memory != null && memory.isRestored) memory.focusAgain() else control?.focus() == true
    }
}

/**
 * False on a page that is only still here to fade out. Provide it with a function that reads snapshot state. True where
 * nothing provides it.
 */
internal val LocalIsTopPage = staticCompositionLocalOf<() -> Boolean> { { true } }

internal val LocalTvFocusTracker = staticCompositionLocalOf<TvFocusTracker> { error("Put TvTheme around this screen") }

/** Lets a panel give focus back to this control even when it has no [focusMemory]. */
internal fun Modifier.trackFocus(): Modifier = this then FocusTrackerElement

private data object FocusTrackerElement : ModifierNodeElement<FocusTrackerNode>() {
    override fun create() = FocusTrackerNode()
    override fun update(node: FocusTrackerNode) = Unit
    override fun InspectorInfo.inspectableProperties() {
        name = "trackFocus"
    }
}

internal class FocusTrackerNode :
    Modifier.Node(), FocusEventModifierNode, FocusRequesterModifierNode, CompositionLocalConsumerModifierNode {

    private var tracker: TvFocusTracker? = null

    override fun onAttach() {
        tracker = currentValueOf(LocalTvFocusTracker)
    }

    override fun onDetach() = untrack()

    override fun onFocusEvent(focusState: FocusState) {
        if (focusState.hasFocus) tracker?.control = this else untrack()
    }

    fun focus() = isAttached && requestFocus()

    /** In root coordinates. */
    fun middle(): Offset? = if (isAttached) requireLayoutCoordinates().let { it.localToRoot(it.size.center.toOffset()) } else null

    private fun untrack() {
        tracker?.let { if (it.control === this) it.control = null }
    }
}

private data class FocusMemoryElement(
    private val memory: TvFocusMemory,
    private val key: String,
) : ModifierNodeElement<FocusMemoryNode>() {
    override fun create() = FocusMemoryNode(memory, key)
    override fun update(node: FocusMemoryNode) = node.update(memory, key)
    override fun InspectorInfo.inspectableProperties() {
        name = "focusMemory"
        properties["key"] = key
    }
}

internal class FocusMemoryNode(private var memory: TvFocusMemory, private var key: String) :
    Modifier.Node(), FocusEventModifierNode, FocusRequesterModifierNode, LayoutAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var tracker: TvFocusTracker? = null
    private var hasFocus = false

    // Kept here because reading the memory's map while placing would place this again on every change to it
    private var isPlaced = false

    override fun onAttach() {
        tracker = currentValueOf(LocalTvFocusTracker)
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        if (isPlaced) return
        isPlaced = true
        memory.onPlaced(key, this)
    }

    override fun onDetach() {
        isPlaced = false
        hasFocus = false
        memory.onGone(key, this)
    }

    override fun onFocusEvent(focusState: FocusState) {
        if (hasFocus == focusState.hasFocus) return
        hasFocus = focusState.hasFocus
        if (hasFocus) onFocused() else memory.onUnfocused(key)
    }

    /** A list without item keys reuses this node for another item, focus included. */
    fun update(memory: TvFocusMemory, key: String) {
        if (this.memory === memory && this.key == key) return
        this.memory.onGone(this.key, this)
        this.memory = memory
        this.key = key
        if (isPlaced) memory.onPlaced(key, this)
        if (hasFocus) onFocused()
    }

    /** Does nothing when something in it has focus already, or that could go to another thing in it. */
    fun takeFocus() = hasFocus || requestFocus()

    private fun onFocused() {
        tracker?.memory = memory
        memory.onFocused(key)
    }
}
