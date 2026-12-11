package com.programmersbox.manga.pagetranslate.stage

import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.models.ModelFile

/** Finds text boxes, balloons, SFX flags and writing direction. */
interface TextDetector {
    suspend fun detect(image: PixelImage): List<Bubble>
}

/** Fills [Bubble.source] for each bubble. */
interface TextReader {
    suspend fun read(image: PixelImage, bubbles: List<Bubble>): List<Bubble>
}

/** Removes the original text from the page. */
interface Cleaner {
    suspend fun clean(image: PixelImage, bubbles: List<Bubble>): PixelImage
}

/** Draws [Bubble.translation] onto the cleaned page. */
interface Letterer {
    suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float): PixelImage
}

interface StageFactory {
    suspend fun detector(): TextDetector
    suspend fun reader(script: SourceScript): TextReader
    suspend fun cleaner(): Cleaner
    fun letterer(): Letterer

    /**
     * Lets go of anything open on [files], then runs [then] (which deletes them); the next use
     * opens them again.
     */
    fun release(files: List<ModelFile>, then: () -> Unit = {}) = then()

    fun close()
}
