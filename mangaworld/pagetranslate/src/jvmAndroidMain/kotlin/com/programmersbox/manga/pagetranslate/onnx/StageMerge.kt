/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: the detection merge from LemonMTL's ai/Pipeline.kt
 * (linkBubbles), the reading order from ai/LayoutDetector.kt (mergeText) and the
 * writing-direction rule from ai/AnimeTextDetector.kt. LemonMTL's domain/StageMerge.kt
 * (merging a run into a page the user is editing) is editor-only and not included.
 */
package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.Box

/** Turns the text detector's boxes and the bubble detector's balloons into [Bubble]s. */
internal object StageMerge {

    /** A box at least this much taller than wide is read as a vertical column (LemonMTL's rule). */
    const val VERTICAL_RATIO = 1.15f

    /**
     * Links every text box to the smallest balloon that contains its centre; a box
     * outside every balloon gets null. Bubbles are numbered from 0 in reading order:
     * top first, then right to left.
     */
    fun bubbles(texts: List<Box>, balloons: List<Box>): List<Bubble> =
        texts
            .sortedWith(compareBy<Box> { it.top }.thenByDescending { it.left })
            .mapIndexed { index, text ->
                val balloon = balloons
                    .filter { it.contains(text.centerX, text.centerY) }
                    .minByOrNull { it.width * it.height }
                Bubble(
                    id = index,
                    text = text,
                    balloon = balloon,
                    // LemonMTL's layout model (deferred) would tell sound effects apart; v1 counts all text outside every balloon as one.
                    isSfx = balloon == null,
                    vertical = text.height >= text.width * VERTICAL_RATIO,
                )
            }
}
