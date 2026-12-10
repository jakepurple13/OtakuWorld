package com.programmersbox.manga.pagetranslate.model

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream

private fun PixelImage.toBitmap(): Bitmap =
    Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)

actual fun PixelImage.toImageBitmap(): ImageBitmap = toBitmap().asImageBitmap()

actual fun PixelImage.encodePng(): ByteArray = ByteArrayOutputStream().also {
    toBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
}.toByteArray()
