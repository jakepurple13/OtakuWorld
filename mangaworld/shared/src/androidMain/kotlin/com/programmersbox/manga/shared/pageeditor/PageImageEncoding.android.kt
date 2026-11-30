package com.programmersbox.manga.shared.pageeditor

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.ByteArrayOutputStream

actual fun encodePageImage(image: ImageBitmap, format: PageImageFormat, quality: Int): ByteArray {
    val compress = when (format) {
        PageImageFormat.Png -> Bitmap.CompressFormat.PNG
        PageImageFormat.Jpeg -> Bitmap.CompressFormat.JPEG
        PageImageFormat.Webp ->
            if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
            else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
    }
    val out = ByteArrayOutputStream()
    check(image.asAndroidBitmap().compress(compress, quality, out)) { "Failed to encode page as ${format.label}" }
    return out.toByteArray()
}
