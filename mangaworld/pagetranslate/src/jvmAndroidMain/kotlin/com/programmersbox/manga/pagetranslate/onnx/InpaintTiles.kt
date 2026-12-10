/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: ported from LemonMTL's ai/InpaintTiles.kt and
 * domain/MaskTrim.kt. The per-panel grouping is dropped (no panel detection here),
 * so every component may share a tile with any other.
 */
package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box

/*
 * The inpaint mask's connected components and the 512 crops they are grouped
 * into. Pure functions over the mask: no image, no session.
 */

/** One eight-connected run of masked pixels, in raster order. */
internal data class Component(
    val label: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val count: Int,
)

internal class Labels(val labels: IntArray, val components: List<Component>)

/** Eight-connected labels, one per component, in raster order. */
internal fun labelAll(maskBits: BooleanArray, width: Int, height: Int): Labels {
    val labels = IntArray(maskBits.size)
    var maskCount = 0
    for (bit in maskBits) if (bit) maskCount++
    val stack = IntArray(maskCount.coerceAtLeast(1))
    val components = ArrayList<Component>()
    var next = 1
    for (start in maskBits.indices) {
        if (!maskBits[start] || labels[start] != 0) continue
        val label = next++
        var top = 0
        stack[top++] = start
        labels[start] = label
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        var count = 0
        while (top > 0) {
            val index = stack[--top]
            count++
            val x = index % width
            val y = index / width
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
            for (dy in -1..1) {
                val ny = y + dy
                if (ny !in 0 until height) continue
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    if (nx !in 0 until width) continue
                    val nextIndex = ny * width + nx
                    if (maskBits[nextIndex] && labels[nextIndex] == 0) {
                        labels[nextIndex] = label
                        stack[top++] = nextIndex
                    }
                }
            }
        }
        components += Component(label, minX, minY, maxX + 1, maxY + 1, count)
    }
    return Labels(labels, components)
}

/** A crop the model sees whole, and the components to write back from it. */
internal data class Tile(
    var left: Int,
    var top: Int,
    var right: Int,
    var bottom: Int,
    val labels: MutableList<Int>,
) {
    fun area(): Long = (right - left).toLong() * (bottom - top)
}

/**
 * Groups components into crops the 512 model can see whole, as koharu's window
 * plan does: a component joins the tile that grows least while the union stays
 * within one model side.
 *
 * A component larger than the model keeps its own tile and is scaled inside it,
 * the only case that has to lose resolution.
 */
internal fun planTiles(components: List<Component>, tileSize: Int): List<Tile> {
    val tiles = ArrayList<Tile>()
    for (component in components.sortedBy { it.label }) {
        val componentWidth = component.right - component.left
        val componentHeight = component.bottom - component.top
        if (componentWidth > tileSize || componentHeight > tileSize) {
            tiles += Tile(
                component.left,
                component.top,
                component.right,
                component.bottom,
                mutableListOf(component.label),
            )
            continue
        }
        var best = -1
        var bestGrowth = Long.MAX_VALUE
        var bestLeft = 0
        var bestTop = 0
        var bestRight = 0
        var bestBottom = 0
        for (index in tiles.indices) {
            val tile = tiles[index]
            val left = minOf(tile.left, component.left)
            val top = minOf(tile.top, component.top)
            val right = maxOf(tile.right, component.right)
            val bottom = maxOf(tile.bottom, component.bottom)
            if (right - left > tileSize || bottom - top > tileSize) continue
            val growth = (right - left).toLong() * (bottom - top) - tile.area()
            if (growth < bestGrowth) {
                best = index
                bestGrowth = growth
                bestLeft = left
                bestTop = top
                bestRight = right
                bestBottom = bottom
            }
        }
        if (best >= 0) {
            val tile = tiles[best]
            tile.left = bestLeft
            tile.top = bestTop
            tile.right = bestRight
            tile.bottom = bestBottom
            tile.labels += component.label
        } else {
            tiles += Tile(
                component.left,
                component.top,
                component.right,
                component.bottom,
                mutableListOf(component.label),
            )
        }
    }
    return tiles.sortedWith(compareBy<Tile> { it.top }.thenBy { it.left })
}

/**
 * Trimming a page mask down to its boxes: every mask cell no box claims is
 * dropped, so only the lettering of the boxes handed over is filled.
 */
internal object MaskTrim {

    /**
     * Clears [bits] outside every box, each grown by [pad] pixels so the mask's
     * own dilation and anti-aliased edges are not clipped off.
     *
     * Returns how many cells were dropped.
     */
    fun keepInside(
        bits: BooleanArray,
        width: Int,
        height: Int,
        boxes: List<Box>,
        pad: Int,
    ): Int {
        if (bits.isEmpty()) return 0
        val claimed = BooleanArray(bits.size)
        for (box in boxes) {
            val left = (box.left.toInt() - pad).coerceIn(0, width - 1)
            val top = (box.top.toInt() - pad).coerceIn(0, height - 1)
            val right = (box.right.toInt() + pad).coerceIn(left + 1, width)
            val bottom = (box.bottom.toInt() + pad).coerceIn(top + 1, height)
            for (y in top until bottom) {
                val row = y * width
                for (x in left until right) claimed[row + x] = true
            }
        }
        var dropped = 0
        for (index in bits.indices) {
            if (!bits[index] || claimed[index]) continue
            bits[index] = false
            dropped++
        }
        return dropped
    }
}
