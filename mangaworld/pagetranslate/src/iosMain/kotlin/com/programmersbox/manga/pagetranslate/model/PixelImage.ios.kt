package com.programmersbox.manga.pagetranslate.model

import androidx.compose.ui.graphics.ImageBitmap

actual fun PixelImage.toImageBitmap(): ImageBitmap =
    throw UnsupportedOperationException("Page translation is not supported on iOS")

actual fun PixelImage.encodePng(): ByteArray =
    throw UnsupportedOperationException("Page translation is not supported on iOS")
