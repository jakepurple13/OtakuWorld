package com.programmersbox.manga.shared.settings.readerbar

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.onGloballyPositioned
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.manga.shared.reader.bar.BarZone
import com.programmersbox.manga.shared.reader.bar.EditOutcome
import com.programmersbox.manga.shared.reader.bar.ReaderBarEditor
import com.programmersbox.mangasettings.isSeparator
import kotlinx.coroutines.CancellationException

enum class DragZone { Bar, More, Available }

/** [index] is the item's place in its zone's list (the layout's items or more, or the Available chips). */
data class DragSource(val item: ReaderBarItem, val zone: DragZone, val index: Int)

/** Where a drop lands: [zone] null is outside every zone. [index] counts in the zone's list without the source. */
data class DropTarget(val zone: DragZone?, val index: Int)

/**
 * Insertion index for [pointer] among [itemBounds]. The bar ([horizontalOnly]) counts the centres left of the pointer;
 * chip areas take the first chip on a later row, or on the pointer's row right of the pointer.
 */
internal fun insertionIndex(itemBounds: List<Rect>, pointer: Offset, horizontalOnly: Boolean): Int =
    if (horizontalOnly) {
        itemBounds.count { it.center.x < pointer.x }
    } else {
        itemBounds
            .indexOfFirst { pointer.y < it.top || (pointer.y <= it.bottom && pointer.x < it.center.x) }
            .takeIf { it >= 0 } ?: itemBounds.size
    }

private fun DragZone.barZone() = if (this == DragZone.Bar) BarZone.Bar else BarZone.More

/** Where [source] would land on [zone]: null means nowhere (off every zone, on Available, or Gap/Divider on More). */
private fun landingZone(source: DragSource, zone: DragZone?) =
    zone?.takeUnless { it == DragZone.Available || (it == DragZone.More && source.item.isSeparator) }

/** True when dropping a placed item on [zone] sends it back to Available. */
internal fun isRemoval(source: DragSource, zone: DragZone?) =
    source.zone != DragZone.Available && landingZone(source, zone) == null

/** What dropping [source] on [zone] at [index] does. A removal (see [isRemoval]) takes the item off. */
internal fun dropOutcome(layout: ReaderBarLayout, source: DragSource, zone: DragZone?, index: Int): EditOutcome {
    val target = landingZone(source, zone)
    return when {
        source.zone == DragZone.Available ->
            if (target == null) EditOutcome(layout) else ReaderBarEditor.insert(layout, source.item, target.barZone(), index)

        target == null -> EditOutcome(ReaderBarEditor.remove(layout, source.zone.barZone(), source.index))
        else -> ReaderBarEditor.move(layout, source.zone.barZone(), source.index, target.barZone(), index)
    }
}

/** Root bounds not clipped by a scrolling parent, so a part-scrolled item still maps pointer positions right. */
internal fun LayoutCoordinates.unclippedBoundsInRoot() = Rect(positionInRoot(), size.toSize())

/** Drag state for the reader bar editor. Bounds are in root coordinates. */
@Stable
class BarDragState {
    var dragging: DragSource? by mutableStateOf(null)
    var pointer: Offset by mutableStateOf(Offset.Zero)

    /** True from a drop until its ghost has landed and faded; no new pickup starts meanwhile. */
    var dropping: Boolean by mutableStateOf(false)

    /**
     * Where the editor's root Box sits with the list scrolled to the top, so the ghost can be drawn inside it. The
     * ghost takes the current scroll off this as it is placed, so a scroll never leaves it a frame behind.
     */
    internal var origin: Offset by mutableStateOf(Offset.Zero)

    /** Centre of the slot the hovered drop opens, reported by the slot itself; where the ghost settles. */
    internal var slotCentre: Offset? = null

    // Snapshot maps, so a hover derived from them follows bounds that change without the pointer moving.
    // Writes only happen on a real change, so a layout pass with the same bounds invalidates nothing.

    /** Items in each drop zone's list; registered bounds past this are stale. Set through [setCount]. */
    internal val counts: Map<DragZone, Int> get() = countMap
    private val countMap = mutableStateMapOf<DragZone, Int>()

    private val zones = mutableStateMapOf<DragZone, Rect>()
    private val items = mutableStateMapOf<DragZone, SnapshotStateMap<Int, Rect>>()

    internal fun setCount(zone: DragZone, count: Int) {
        if (countMap[zone] != count) countMap[zone] = count
    }

    fun zoneAt(p: Offset): DragZone? = zones.entries.firstOrNull { it.value.contains(p) }?.key

    fun registerZone(zone: DragZone, bounds: Rect) {
        if (zones[zone] != bounds) zones[zone] = bounds
    }

    fun unregisterZone(zone: DragZone) {
        zones.remove(zone)
    }

    fun registerItem(zone: DragZone, index: Int, bounds: Rect) {
        val zoneItems = items.getOrPut(zone) { mutableStateMapOf() }
        if (zoneItems[index] != bounds) zoneItems[index] = bounds
    }

    fun itemBounds(zone: DragZone, index: Int): Rect? = items[zone]?.get(index)

    /** The zone's item indices other than [source], in order. */
    internal fun others(zone: DragZone, source: DragSource): List<Int> =
        (0 until (counts[zone] ?: 0)).filterNot { source.zone == zone && it == source.index }

    /** Gap and Divider over More count as outside, so they drop as a removal. */
    fun dropTarget(source: DragSource, p: Offset = pointer): DropTarget {
        val zone = zoneAt(p)?.takeUnless { it == DragZone.More && source.item.isSeparator }
        if (zone == null || zone == DragZone.Available) return DropTarget(zone, 0)
        val bounds = others(zone, source).mapNotNull { itemBounds(zone, it) }
        return DropTarget(zone, insertionIndex(bounds, p, horizontalOnly = zone == DragZone.Bar))
    }
}

/**
 * Picks [source] up and drags it: touch after a long press (so the screen still scrolls), a mouse once it moves past
 * touch slop. Also reports the item's bounds and dims it to 30% while it is the one dragged.
 */
fun Modifier.barDraggable(
    state: BarDragState,
    source: DragSource,
    onPickUp: () -> Unit = {},
    onDrop: (DragSource, DragZone?, Int) -> Unit,
): Modifier = this
    .onGloballyPositioned { state.registerItem(source.zone, source.index, it.unclippedBoundsInRoot()) }
    .graphicsLayer { alpha = if (state.dragging == source) 0.3f else 1f }
    .pointerInput(source) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (state.dragging != null || state.dropping) return@awaitEachGesture
            val start = if (down.type == PointerType.Mouse) {
                awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            } else {
                awaitLongPressOrCancellation(down.id)
            } ?: return@awaitEachGesture
            // The last drop may have started landing during the long press.
            if (state.dragging != null || state.dropping) return@awaitEachGesture
            // From the item's current bounds, since neighbours opening a slot can shift the item mid-drag.
            fun rootOf(local: Offset) = (state.itemBounds(source.zone, source.index)?.topLeft ?: Offset.Zero) + local
            state.pointer = rootOf(start.position)
            state.dragging = source
            onPickUp()
            try {
                // Initial pass, so the chip's own click never sees the release.
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == start.id }
                    if (change == null) {
                        state.dragging = null
                        break
                    }
                    change.consume()
                    state.pointer = rootOf(change.position)
                    if (change.changedToUpIgnoreConsumed()) {
                        val target = state.dropTarget(source)
                        onDrop(source, target.zone, target.index)
                        break
                    }
                }
            } catch (e: CancellationException) {
                state.dragging = null
                throw e
            }
        }
    }
