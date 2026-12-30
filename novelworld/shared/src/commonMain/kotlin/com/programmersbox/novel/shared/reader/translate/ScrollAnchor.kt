package com.programmersbox.novel.shared.reader.translate

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Constraints
import com.programmersbox.novel.shared.reader.ReaderPage
import com.programmersbox.novel.shared.translate.ReadPosition
import kotlin.math.abs
import kotlin.math.roundToInt

/** What is above the chapter's blocks and may change its height too. */
internal const val ABOVE_BLOCKS = -1

/** No block to keep in place: nothing is laid out, or the reader is at the very top. */
private const val NOTHING = -2

/** The space below a paragraph, and that with one line of it, in text sizes. */
private const val GAP_EM = 0.75f
private const val LINE_AND_GAP_EM = 2.25f

/**
 * Keeps the first visible block of a chapter where it is on screen while blocks change their height, and tells [onPosition] which
 * one that is.
 *
 * Blocks ([anchoredItem]) report a new height while they are measured. The sum of what changed above the first visible block is
 * added to [scroll] once the scrolling column ([anchoredScroll]) knows its new range and before it is placed, so in the same
 * frame. Only a change looks for that block, with a binary search. The scroll offset is moved without starting a scroll, so a drag or
 * a fling goes on.
 */
@Stable
class ScrollAnchor(private val scroll: ScrollState, private val onPosition: (ReadPosition) -> Unit = {}) {
    /** How much of the window's top is covered, in pixels. */
    internal var coveredTop: () -> Int = { 0 }

    /** The text size in pixels. A block with less than a line left on screen isn't the one being read. */
    internal var em = 0f
        set(value) {
            if (value != field) placeBefore = null
            field = value
        }

    /** The page when it is plain text, which is one text while translation is off and blocks while it is on. */
    internal var plain: ReaderPage.Plain? = null

    /** The layout of [plain]'s text. */
    internal var textLayout: TextLayoutResult? = null

    /** Translation changed the layout and the reader hasn't scrolled on since, so being at the end says nothing. */
    internal var changedSinceScroll by mutableStateOf(false)
        private set

    internal val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            // Also when there is nothing left to scroll to
            if (consumed.y < 0f || available.y < 0f) changedSinceScroll = false
            return Offset.Zero
        }
    }

    // All below belongs to layout. None of it is observed, so scrolling doesn't measure anything again.

    private var viewport: ViewportNode? = null
    private var content: ContentNode? = null
    private var above: AnchoredItemNode? = null
    private val blocks = mutableListOf<AnchoredItemNode?>()
    private var text: AnchoredTextNode? = null

    /** How many of [blocks] were there at the last placement. */
    private var placedBlocks = 0
    private var width = 0
    private var height = 0
    private var resized = false

    /** Empty space below the chapter, for when it got too short for the scroll offset. It goes as the reader scrolls up. */
    private var slack = 0
    private var contentHeight = 0
    private var lastValue = 0

    // One layout pass, from the first change to the correction
    private var changing = false
    private var kept = NOTHING
    private var keptTop = 0
    private var keptHeight = 0
    private var from = 0
    private var shift = 0
    private var target = 0

    /** Where the reader is in a plain chapter, for the change between text and blocks. [top] and [bottom] are the paragraph's on screen. */
    private class Place(
        val page: ReaderPage.Plain,
        val inText: Boolean,
        val paragraph: Int,
        val top: Int,
        val bottom: Int,
        /** The top of the page's content in the scrolling column. */
        val origin: Int,
    )

    private var place: Place? = null

    /**
     * The place before the last change between text and blocks, to go back to. Null once the reader has scrolled, or the
     * width or the text size has changed.
     */
    private var placeBefore: Place? = null

    /** The paragraph that was read when a plain chapter was last on screen as one text, or null when it is blocks. */
    internal fun paragraphFromText(): Int? = place?.takeIf { it.inText }?.paragraph

    /** Whether block [index] was on screen in the last frame. */
    internal fun isOnScreen(index: Int): Boolean = Snapshot.withoutReadObservation {
        val block = blocks.getOrNull(index)
        if (block == null || !block.placed) return false
        val top = top(block) - scroll.value
        top < height && top + block.height > coveredTop()
    }

    internal fun attach(node: ViewportNode) {
        viewport = node
    }

    internal fun attach(node: ContentNode) {
        content = node
    }

    internal fun attach(node: AnchoredTextNode) {
        text = node
        // Also when it is exactly as high as the blocks it replaces
        viewport?.invalidateMeasurement()
    }

    internal fun attach(node: AnchoredItemNode) {
        if (node.index == ABOVE_BLOCKS) {
            above = node
            return
        }
        while (blocks.size <= node.index) blocks.add(null)
        blocks[node.index] = node
    }

    internal fun detach(node: Modifier.Node) {
        if (viewport === node) viewport = null
        if (content === node) content = null
        if (text === node) text = null
        if (above === node) above = null
        if (node is AnchoredItemNode) {
            if (blocks.getOrNull(node.index) === node) blocks[node.index] = null
            while (blocks.isNotEmpty() && blocks.last() == null) blocks.removeAt(blocks.lastIndex)
        }
    }

    private fun top(node: Modifier.Node): Int =
        checkNotNull(content).requireLayoutCoordinates().localPositionOf(node.requireLayoutCoordinates(), Offset.Zero).y.roundToInt()

    /** The first block with at least a line below [y], or [ABOVE_BLOCKS], or [NOTHING]. */
    private fun firstVisible(y: Int): Int {
        fun reaches(node: AnchoredItemNode): Boolean {
            val top = top(node)
            return top >= y || top + node.height - y >= em * LINE_AND_GAP_EM && top + node.height > y
        }
        if (content == null) return NOTHING
        above?.let { if (it.placed && it.height > 0 && reaches(it)) return ABOVE_BLOCKS }
        // A plain chapter's one text, in the place of the first block
        if (text != null) return 0
        var low = 0
        var high = minOf(placedBlocks, blocks.size)
        val count = high
        while (low < high) {
            val middle = (low + high) / 2
            val node = blocks[middle]
            // Another chapter's blocks took their place
            if (node == null || !node.placed) return NOTHING
            if (reaches(node)) high = middle else low = middle + 1
        }
        return if (low < count) low else if (count == 0) NOTHING else count - 1
    }

    private fun beginChange() {
        if (changing) return
        changing = true
        shift = 0
        from = scroll.value
        val covered = coveredTop()
        kept = if (from == 0) NOTHING else firstVisible(from + covered)
        val node = if (kept == ABOVE_BLOCKS) above else blocks.getOrNull(kept)
        if (node != null) {
            keptTop = top(node)
            keptHeight = node.height
        }
    }

    /** [node]'s height is about to change to [height], from 0 when it is new. */
    internal fun onHeight(node: AnchoredItemNode, height: Int) = Snapshot.withoutReadObservation {
        beginChange()
        if (node.index < kept) shift += height - node.height
        if (node.placed && node.isTranslated && !resized) changedSinceScroll = true
        // Needed when the changes add up to nothing, as the scrolling column keeps its size then
        viewport?.invalidateMeasurement()
    }

    internal fun beforeMeasure(constraints: Constraints) {
        resized = width != 0 && width != constraints.maxWidth
        if (resized) placeBefore = null
        width = constraints.maxWidth
        height = constraints.maxHeight
    }

    /** The height for content of [measured], which is laid out anew but not placed. Finds [target]. */
    internal fun contentHeight(measured: Int): Int = Snapshot.withoutReadObservation {
        val now = scroll.value
        val moved = place?.let(::offsetOf)
        when {
            moved != null -> {
                changing = true
                changedSinceScroll = true
                target = moved
            }

            changing && kept != NOTHING -> target = from + shift + keptBlockShift()
            else -> {
                changing = false
                target = now
            }
        }
        target = target.coerceAtLeast(0)
        val keepsPlace = changing || slack > 0 && blocks.isNotEmpty()
        contentHeight = if (keepsPlace && height != Constraints.Infinity) maxOf(measured, target + height) else measured
        // A chapter that fits doesn't scroll, unless the reader was further down
        if (target == 0) contentHeight = measured
        slack = contentHeight - measured
        contentHeight
    }

    /** The kept block's own change moves what is below it, unless that would take it off the screen. */
    private fun keptBlockShift(): Int {
        val node = (if (kept == ABOVE_BLOCKS) above else blocks.getOrNull(kept)) ?: return 0
        val covered = coveredTop()
        val top = keptTop - from
        val goesOff = top < covered && top + node.height - covered < maxOf(1f, em * LINE_AND_GAP_EM)
        return if (goesOff) node.height - keptHeight else 0
    }

    /** The scroll range is that of the new layout. */
    internal fun afterMeasure(): Unit = Snapshot.withoutReadObservation {
        if (!changing) return
        changing = false
        kept = NOTHING
        val delta = target - scroll.value
        if (delta != 0) scroll.dispatchRawDelta(delta.toFloat())
        lastValue = scroll.value
    }

    internal fun afterPlacement(value: Int): Unit = Snapshot.withoutReadObservation {
        if (value > lastValue) changedSinceScroll = false
        if (value != lastValue) placeBefore = null
        lastValue = value
        resized = false
        placedBlocks = blocks.size
        if (slack > 0 && value + height < contentHeight) viewport?.invalidateMeasurement()

        val covered = coveredTop()
        val page = plain?.takeIf { it.text.isNotEmpty() }
        val textNode = text
        if (page != null && textNode != null) {
            remember(layoutOf(page)?.let { placeInText(page, it, textNode, value, covered) })
            place?.let { onPosition(ReadPosition(it.paragraph, Int.MAX_VALUE)) }
            return
        }
        val first = firstVisible(value + covered)
        remember(if (page == null || first == NOTHING) null else placeInBlocks(page, first.coerceAtLeast(0), value))
        if (first == NOTHING) return
        onPosition(ReadPosition(first.coerceAtLeast(0), placedBlocks))
    }

    // A plain chapter

    private fun remember(now: Place?) {
        val before = place
        if (before != null && now != null && before.inText != now.inText) placeBefore = before
        place = now
    }

    private fun placeInText(page: ReaderPage.Plain, layout: TextLayoutResult, node: AnchoredTextNode, value: Int, covered: Int): Place? {
        val starts = page.paragraphStarts
        if (starts.isEmpty()) return null
        val origin = top(node)
        val textTop = origin + node.padding
        val y = value + covered - textTop
        val offset = layout.getLineStart(layout.getLineForVerticalPosition(y.toFloat()))
        var paragraph = starts.binarySearch(offset).let { if (it >= 0) it else -it - 2 }.coerceAtLeast(0)
        // The same choice as for blocks
        if (paragraph < starts.lastIndex && layout.topOf(page, paragraph) < y && isOff(layout.bottomOf(page, paragraph) - y)) paragraph++
        return Place(
            page = page,
            inText = true,
            paragraph = paragraph,
            top = textTop + layout.topOf(page, paragraph) - value,
            bottom = textTop + layout.bottomOf(page, paragraph) - value,
            origin = origin,
        )
    }

    private fun placeInBlocks(page: ReaderPage.Plain, first: Int, value: Int): Place? {
        val node = blocks.getOrNull(first) ?: return null
        val top = top(node) - value
        return Place(page, inText = false, first, top, bottom = top + textHeight(node), origin = top(blocks[0] ?: return null))
    }

    /** [textLayout], unless it is still that of older text. */
    private fun layoutOf(page: ReaderPage.Plain) = textLayout?.takeIf { it.layoutInput.text.length == page.text.length }

    private fun TextLayoutResult.topOf(page: ReaderPage.Plain, paragraph: Int) =
        getLineTop(getLineForOffset(page.paragraphStarts[paragraph])).roundToInt()

    private fun TextLayoutResult.bottomOf(page: ReaderPage.Plain, paragraph: Int) =
        getLineBottom(getLineForOffset(page.paragraphStarts[paragraph] + page.paragraphs[paragraph].text.length)).roundToInt()

    private fun textHeight(node: AnchoredItemNode) = node.height - (em * GAP_EM).roundToInt()

    /** Whether [left] pixels of a paragraph, without the space below it, are too few to read. */
    private fun isOff(left: Int) = left < em * (LINE_AND_GAP_EM - GAP_EM)

    /** The scroll offset that keeps [place] on screen, when the page has just changed between text and blocks. */
    private fun offsetOf(place: Place): Int? {
        val page = plain
        val textNode = text
        if (place.page !== page || place.inText == (textNode != null)) return null
        val now = scroll.value
        val layout = if (textNode != null) layoutOf(page) ?: return null else null
        fun height(paragraph: Int): Int? =
            if (layout != null) layout.bottomOf(page, paragraph) - layout.topOf(page, paragraph)
            else blocks.getOrNull(paragraph)?.let(::textHeight)

        val back = placeBefore?.takeIf { before ->
            before.page === page && before.inText == (textNode != null) && now == lastValue &&
                    // The display option may be another one now, or a translation has arrived
                    height(before.paragraph)?.let { abs(it - (before.bottom - before.top)) <= 1 } == true
        }
        if (now == 0 && back == null) return 0
        val kept = back ?: place
        val height = height(kept.paragraph) ?: return null
        val top = place.origin + if (textNode != null && layout != null) {
            textNode.padding + layout.topOf(page, kept.paragraph)
        } else {
            (0 until kept.paragraph).sumOf { blocks[it]?.height ?: 0 }
        }
        // The reader may have scrolled since the last frame
        val moved = now - lastValue
        val covered = coveredTop()
        val shownTop = kept.top - moved
        val goesOff = back == null && shownTop < covered && isOff(shownTop + height - covered)
        return if (goesOff) top + height - (kept.bottom - moved) else top - shownTop
    }
}

/** [verticalScroll], with [anchor] keeping the place. */
internal fun Modifier.anchoredScroll(scroll: ScrollState, anchor: ScrollAnchor?): Modifier =
    if (anchor == null) {
        verticalScroll(scroll)
    } else {
        nestedScroll(anchor.connection)
            .then(ViewportElement(anchor, scroll))
            .verticalScroll(scroll)
            .then(ContentElement(anchor))
    }

/** Block [index], or [ABOVE_BLOCKS]. [isTranslated]: its height may change because of translation. */
internal fun Modifier.anchoredItem(anchor: ScrollAnchor?, index: Int, isTranslated: Boolean): Modifier =
    if (anchor == null) this else then(AnchoredItemElement(anchor, index, isTranslated))

/** The one text of a plain chapter, which has [padding] pixels above it. */
internal fun Modifier.anchoredText(anchor: ScrollAnchor?, padding: Int): Modifier =
    if (anchor == null) this else then(AnchoredTextElement(anchor, padding))

private data class ViewportElement(val anchor: ScrollAnchor, val scroll: ScrollState) : ModifierNodeElement<ViewportNode>() {
    override fun create() = ViewportNode(anchor, scroll)
    override fun update(node: ViewportNode) {
        node.anchor.detach(node)
        node.anchor = anchor
        node.scroll = scroll
        anchor.attach(node)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "anchoredScroll"
    }
}

internal class ViewportNode(var anchor: ScrollAnchor, var scroll: ScrollState) : Modifier.Node(), LayoutModifierNode {
    override fun onAttach() = anchor.attach(this)
    override fun onDetach() = anchor.detach(this)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        anchor.beforeMeasure(constraints)
        val placeable = measurable.measure(constraints)
        anchor.afterMeasure()
        return layout(placeable.width, placeable.height) {
            // Read here, so that this runs again for each scroll
            val value = scroll.value
            placeable.place(0, 0)
            if (!isLookingAhead) anchor.afterPlacement(value)
        }
    }
}

private data class ContentElement(val anchor: ScrollAnchor) : ModifierNodeElement<ContentNode>() {
    override fun create() = ContentNode(anchor)
    override fun update(node: ContentNode) {
        node.anchor.detach(node)
        node.anchor = anchor
        anchor.attach(node)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "anchoredContent"
    }
}

internal class ContentNode(var anchor: ScrollAnchor) : Modifier.Node(), LayoutModifierNode {
    override fun onAttach() = anchor.attach(this)
    override fun onDetach() = anchor.detach(this)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, anchor.contentHeight(placeable.height)) { placeable.place(0, 0) }
    }
}

private data class AnchoredItemElement(
    val anchor: ScrollAnchor,
    val index: Int,
    val isTranslated: Boolean,
) : ModifierNodeElement<AnchoredItemNode>() {
    override fun create() = AnchoredItemNode(anchor, index, isTranslated)
    override fun update(node: AnchoredItemNode) {
        node.anchor.detach(node)
        node.anchor = anchor
        node.index = index
        node.isTranslated = isTranslated
        anchor.attach(node)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "anchoredItem"
        properties["index"] = index
    }
}

internal class AnchoredItemNode(
    var anchor: ScrollAnchor,
    var index: Int,
    var isTranslated: Boolean,
) : Modifier.Node(), LayoutModifierNode {
    var height = 0
        private set
    var placed = false
        private set

    override fun onAttach() = anchor.attach(this)
    override fun onDetach() {
        anchor.detach(this)
        placed = false
        height = 0
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        if (placeable.height != height) {
            anchor.onHeight(this@AnchoredItemNode, placeable.height)
            height = placeable.height
        }
        return layout(placeable.width, placeable.height) {
            placeable.place(0, 0)
            if (!isLookingAhead) placed = true
        }
    }
}

private data class AnchoredTextElement(val anchor: ScrollAnchor, val padding: Int) : ModifierNodeElement<AnchoredTextNode>() {
    override fun create() = AnchoredTextNode(anchor, padding)
    override fun update(node: AnchoredTextNode) {
        node.anchor.detach(node)
        node.anchor = anchor
        node.padding = padding
        anchor.attach(node)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "anchoredText"
    }
}

internal class AnchoredTextNode(var anchor: ScrollAnchor, var padding: Int) : Modifier.Node() {
    override fun onAttach() = anchor.attach(this)
    override fun onDetach() = anchor.detach(this)
}
