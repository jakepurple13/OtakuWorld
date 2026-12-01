package com.programmersbox.anime.shared.videoplayer.upscaling

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * The frame [surfaceView] shows now, at the view's own (untransformed) size, or `null` when it
 * can't be read. Call on the main thread.
 */
suspend fun snapshotVideo(surfaceView: View): Bitmap? {
    val width = surfaceView.width
    val height = surfaceView.height
    if (width <= 0 || height <= 0) return null
    return try {
        when (surfaceView) {
            is TextureView -> surfaceView.bitmap
            is SurfaceView -> pixelCopy(surfaceView, width, height)
            else -> null
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

private suspend fun pixelCopy(view: SurfaceView, width: Int, height: Int): Bitmap? {
    if (!view.holder.surface.isValid) return null
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { continuation ->
        PixelCopy.request(
            view,
            bitmap,
            { result -> if (continuation.isActive) continuation.resume(bitmap.takeIf { result == PixelCopy.SUCCESS }) },
            Handler(Looper.getMainLooper()),
        )
    }
}
