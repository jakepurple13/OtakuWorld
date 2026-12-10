package com.programmersbox.manga.pagetranslate.model

import androidx.compose.ui.graphics.ImageBitmap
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
    val translation: String = "",
)

@Serializable
data class PageResult(
    val pageUrl: String,
    val width: Int,
    val height: Int,
    val sourceLang: String,
    val targetLang: String,
    val bubbles: List<Bubble>,
)

/** Packed ARGB pixels, row-major. */
class PixelImage(val width: Int, val height: Int, val argb: IntArray)

/** v1 only: Japanese uses CharSpot, everything else uses the PaddleOCR built-in dictionary. */
enum class SourceScript { Japanese, PaddleBuiltIn }

fun scriptFor(lang: String): SourceScript =
    if (lang == "ja") SourceScript.Japanese else SourceScript.PaddleBuiltIn

expect fun PixelImage.toImageBitmap(): ImageBitmap

expect fun PixelImage.encodePng(): ByteArray

fun ImageBitmap.toPixelImage(): PixelImage {
    val pixels = IntArray(width * height)
    readPixels(pixels)
    return PixelImage(width, height, pixels)
}

/** Decodes any format the platform decoder reads (PNG, JPEG, WebP), not only PNG. */
fun decodePng(bytes: ByteArray): PixelImage = bytes.decodeToImageBitmap().toPixelImage()
