/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: ported from LemonMTL's domain/TextBoxes.kt and the Box
 * helpers in model/Scene.kt. The editor-only resize/handle maths of domain/BoxMath.kt
 * is not included.
 */
package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box

internal val Box.width: Float get() = right - left
internal val Box.height: Float get() = bottom - top
internal val Box.centerX: Float get() = (left + right) / 2f
internal val Box.centerY: Float get() = (top + bottom) / 2f

internal fun Box.contains(x: Float, y: Float): Boolean = x >= left && x <= right && y >= top && y <= bottom

internal fun Box.union(other: Box): Box = Box(
    minOf(left, other.left),
    minOf(top, other.top),
    maxOf(right, other.right),
    maxOf(bottom, other.bottom),
)

/**
 * Indices of text boxes that are essentially the union of two or more smaller
 * boxes.
 *
 * The detector sometimes reports "sentence 1 + sentence 2" as one text box next
 * to the two boxes that are the real lines, so the page gets three boxes where it
 * should have two. A box is treated as that union when at least two smaller boxes
 * sit almost entirely inside it and, together, fill it: a big box that merely
 * contains two small ones in its corners is not the same thing and is kept.
 */
internal fun unionBoxIndices(boxes: List<Box>): Set<Int> {
    if (boxes.size < 3) return emptySet()
    val dropped = HashSet<Int>()
    for ((index, box) in boxes.withIndex()) {
        val area = box.width * box.height
        if (area <= 0f) continue
        val contained = boxes.indices.filter { other ->
            val inner = boxes[other]
            val innerArea = inner.width * inner.height
            // 90 %, not 95: the union box is drawn a few pixels tighter than
            // the pieces on one side, and a stricter threshold let it survive.
            innerArea < area * 0.9f && containment(box, inner) >= 0.9f
        }
        if (contained.size < 2) continue
        var union: Box? = null
        for (other in contained) {
            union = union?.union(boxes[other]) ?: boxes[other]
        }
        val unionArea = union!!.width * union.height
        if (unionArea >= area * 0.75f) dropped += index
    }
    return dropped
}

/** The share of the smaller box that lies inside the larger one. */
private fun containment(outer: Box, inner: Box): Float {
    val left = maxOf(outer.left, inner.left)
    val top = maxOf(outer.top, inner.top)
    val right = minOf(outer.right, inner.right)
    val bottom = minOf(outer.bottom, inner.bottom)
    val intersection = maxOf(0f, right - left) * maxOf(0f, bottom - top)
    val area = inner.width * inner.height
    return if (area <= 0f) 0f else intersection / area
}

/**
 * Indices of boxes that enclose exactly one other box: the bubble box the model
 * draws around a text box inside a square balloon.
 *
 * The one worth keeping is the small one — it hugs the lettering, which is what
 * OCR and the ink mask want. Exactly one, because two or more is the union rule's
 * case; that one keeps the pieces and already drops the container. [dropped]
 * carries the union rule's answer so a box it removed is not counted as a piece.
 */
internal fun singleContainerIndices(boxes: List<Box>, dropped: Set<Int> = emptySet()): Set<Int> {
    if (boxes.size < 2) return emptySet()
    val result = HashSet<Int>()
    for ((index, box) in boxes.withIndex()) {
        if (index in dropped) continue
        val area = box.width * box.height
        if (area <= 0f) continue
        val inside = boxes.indices.count { other ->
            other != index && other !in dropped && run {
                val inner = boxes[other]
                inner.width * inner.height < area * 0.85f && containment(box, inner) >= 0.9f
            }
        }
        if (inside == 1) result += index
    }
    return result
}
