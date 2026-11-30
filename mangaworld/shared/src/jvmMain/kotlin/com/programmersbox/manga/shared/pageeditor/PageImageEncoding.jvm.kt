package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

actual fun encodePageImage(image: ImageBitmap, format: PageImageFormat, quality: Int): ByteArray {
    val skiaFormat = when (format) {
        PageImageFormat.Png -> EncodedImageFormat.PNG
        PageImageFormat.Jpeg -> EncodedImageFormat.JPEG
        PageImageFormat.Webp -> EncodedImageFormat.WEBP
    }
    return Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(skiaFormat, quality)?.bytes
        ?: error("Failed to encode page as ${format.label}")
}
