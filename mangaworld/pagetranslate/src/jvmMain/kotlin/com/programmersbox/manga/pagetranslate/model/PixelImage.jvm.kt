package com.programmersbox.manga.pagetranslate.model

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

private fun PixelImage.toSkiaImage(): Image {
    // Skia BGRA_8888 is little-endian, so the bytes of each ARGB int go out as B, G, R, A.
    val bytes = ByteArray(argb.size * 4)
    argb.forEachIndexed { i, p ->
        bytes[i * 4] = p.toByte()
        bytes[i * 4 + 1] = (p shr 8).toByte()
        bytes[i * 4 + 2] = (p shr 16).toByte()
        bytes[i * 4 + 3] = (p shr 24).toByte()
    }
    val bitmap = Bitmap()
    bitmap.allocPixels(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL))
    bitmap.installPixels(bytes)
    return Image.makeFromBitmap(bitmap)
}

actual fun PixelImage.toImageBitmap(): ImageBitmap = toSkiaImage().toComposeImageBitmap()

actual fun PixelImage.encodePng(): ByteArray =
    requireNotNull(toSkiaImage().encodeToData(EncodedImageFormat.PNG)) { "PNG encode failed" }.bytes
