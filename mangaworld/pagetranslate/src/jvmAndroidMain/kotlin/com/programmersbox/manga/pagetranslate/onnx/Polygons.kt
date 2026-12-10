/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: ported from LemonMTL's ai/Polygons.kt. Only the box
 * overlap helpers the detectors use are kept; the mask contour tracing,
 * simplification and point-in-polygon tests are not included.
 */
package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal object Polygons {

    fun area(box: Box): Float = abs(box.width) * abs(box.height)

    /** Intersection over union, used to drop a duplicate declaration of one box. */
    fun iou(a: Box, b: Box): Float {
        val interWidth = max(0f, min(a.right, b.right) - max(a.left, b.left))
        val interHeight = max(0f, min(a.bottom, b.bottom) - max(a.top, b.top))
        val intersection = interWidth * interHeight
        val union = area(a) + area(b) - intersection
        return if (union <= 0f) 0f else intersection / union
    }
}
