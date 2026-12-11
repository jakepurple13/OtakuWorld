package com.programmersbox.manga.pagetranslate.model

import androidx.compose.ui.graphics.ImageBitmap
import com.programmersbox.manga.pagetranslate.readers.UserReader
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.decodeToImageBitmap

@Serializable
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float)

@Serializable
data class Bubble(
    val id: Int,
    val text: Box,
    val balloon: Box?,
    val isSfx: Boolean,
    val vertical: Boolean,
    val source: String = "",
    /** The machine translation for the page's target; blank until translated for it. */
    val translation: String = "",
    /** The reader's own wording, kept over [translation] for the chapter (and across targets); null = not edited. */
    val edit: String? = null,
    /** Left as the page's own art: not cleaned, lettered, ringed or tappable. */
    val keepOriginal: Boolean = false,
)

/** The text lettered into the bubble: the reader's edit, else the machine translation. */
val Bubble.lettering: String get() = edit ?: translation

/** Text outside every balloon (a sound effect, signature or caption). Old caches have `isSfx = false`, so a missing balloon counts too. */
val Bubble.outsideBalloon: Boolean get() = isSfx || balloon == null

/** How a page is lettered: [size] scales the fitted text size, [sfx] says whether sound effects are lettered. */
@Serializable
data class LetterStyle(val size: Float = DEFAULT_SIZE, val sfx: Boolean = true) {
    companion object {
        const val DEFAULT_SIZE = 0.9f
        val SIZES = listOf(0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1.0f)
    }
}

@Serializable
data class PageResult(
    val pageUrl: String,
    val width: Int,
    val height: Int,
    val sourceLang: String,
    val targetLang: String,
    val bubbles: List<Bubble>,
    /** Set by [com.programmersbox.manga.pagetranslate.cache.PageCache.put], bumped on every put, so each render gets a new file (image loaders cache by URL). */
    val revision: Int = 0,
    /** The style this render used; old files without one read as the default. */
    val style: LetterStyle = LetterStyle(),
    /** The reader that read [bubbles] ([SourceScript.readerId]); old files without one were read by a built-in reader. */
    val reader: String? = null,
)

/** Packed ARGB pixels, row-major. */
class PixelImage(val width: Int, val height: Int, val argb: IntArray)

/**
 * The reader a page's text goes through: CharSpot for Japanese, PaddleOCR's built-in dictionary,
 * or a reader the user added. [com.programmersbox.manga.pagetranslate.readers.ReaderLookup] picks one.
 */
sealed interface SourceScript {
    data object Japanese : SourceScript

    data object PaddleBuiltIn : SourceScript

    data class User(val reader: UserReader) : SourceScript
}

/** What the page cache records as a page's reader: the user reader's revision, or which built-in reader. */
val SourceScript.readerId: String
    get() = when (this) {
        SourceScript.Japanese -> "builtin:ja"
        SourceScript.PaddleBuiltIn -> "builtin:paddle"
        is SourceScript.User -> reader.revision
    }

/**
 * Languages the built-in readers can read, for the reader's From list: Japanese ([SourceScript.Japanese]),
 * and Chinese plus Latin-script languages ([SourceScript.PaddleBuiltIn], whose dictionary holds kana,
 * kanji and Latin). Other scripts (Korean, Cyrillic, ...) need reader packs, which come later.
 */
val builtInReaderLanguages: List<String> = listOf(
    "ja", "zh",
    "af", "sq", "ca", "hr", "cs", "da", "nl", "en", "eo", "et", "fi", "fr", "gl", "de", "ht", "hu", "is",
    "id", "ga", "it", "lv", "lt", "ms", "mt", "no", "pl", "pt", "ro", "sk", "sl", "es", "sw", "sv", "tl",
    "tr", "vi", "cy",
)

expect fun PixelImage.toImageBitmap(): ImageBitmap

expect fun PixelImage.encodePng(): ByteArray

fun ImageBitmap.toPixelImage(): PixelImage {
    val pixels = IntArray(width * height)
    readPixels(pixels)
    return PixelImage(width, height, pixels)
}

/** Decodes any format the platform decoder reads (PNG, JPEG, WebP), not only PNG. */
fun decodePng(bytes: ByteArray): PixelImage = bytes.decodeToImageBitmap().toPixelImage()
