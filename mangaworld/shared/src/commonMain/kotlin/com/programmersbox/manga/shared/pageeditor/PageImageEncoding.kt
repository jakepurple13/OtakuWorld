package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.roundToLong

enum class PageImageFormat(val label: String, val extension: String, val mimeType: String) {
    Png("PNG", "png", "image/png"),
    Jpeg("JPEG", "jpg", "image/jpeg"),
    Webp("WebP", "webp", "image/webp"),
}

expect fun encodePageImage(image: ImageBitmap, format: PageImageFormat, quality: Int = 92): ByteArray

private const val MAX_PART = 40
private val NON_ALNUM = Regex("[^A-Za-z0-9]+")

private fun slug(s: String): String = s
    .replace(NON_ALNUM, "-")
    .trim('-')
    .take(MAX_PART)
    .trimEnd('-')

/** File name without extension. */
fun pageFileName(title: String, chapterName: String?, pageIndex: Int, edited: Boolean): String {
    val t = slug(title).ifEmpty { "page" }
    val c = chapterName?.let(::slug).orEmpty()
    return buildString {
        append(t)
        if (c.isNotEmpty()) append('_').append(c)
        append("_p").append(pageIndex + 1)
        if (edited) append("_edit")
    }
}

fun estimateBytes(width: Int, height: Int, format: PageImageFormat): Long {
    val factor = when (format) {
        PageImageFormat.Png -> 0.42
        PageImageFormat.Jpeg -> 0.12
        PageImageFormat.Webp -> 0.08
    }
    return (width.toLong() * height * factor).roundToLong()
}
