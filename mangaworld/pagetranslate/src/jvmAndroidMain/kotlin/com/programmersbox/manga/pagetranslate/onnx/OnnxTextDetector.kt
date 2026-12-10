/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: the detection step of LemonMTL's ai/Pipeline.kt
 * (text detector, then the bubble model, falling back to no balloons on failure).
 */
package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.stage.TextDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** AnimeText YOLO12n text boxes merged with the comic bubble detector's balloons. */
class OnnxTextDetector(sessions: OnnxSessions) : TextDetector {

    private val text = AnimeTextDetector(sessions, ModelManifest.detector.first())
    private val balloons = ComicBubbleDetector(sessions, ModelManifest.bubbles.first())

    override suspend fun detect(image: PixelImage): List<Bubble> = withContext(Dispatchers.Default) {
        val texts = text.detect(image)
        ensureActive()
        // A bubble-model failure must not lose the text boxes just found.
        val found = try {
            balloons.detect(image)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("pagetranslate: bubble detection failed, continuing without balloons: $e")
            emptyList()
        }
        ensureActive()
        StageMerge.bubbles(texts, found)
    }
}
