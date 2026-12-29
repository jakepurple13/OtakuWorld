package com.programmersbox.sharedcomponents.qrcode

import androidx.compose.ui.graphics.ImageBitmap
import com.programmersbox.sharedcomponents.share.sharePng
import com.programmersbox.sharedcomponents.share.shareText
import com.programmersbox.sharedcomponents.share.toNSData
import io.github.vinceglb.filekit.dialogs.compose.util.encodeToByteArray
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Vision.VNBarcodeObservation
import platform.Vision.VNBarcodeSymbologyQR
import platform.Vision.VNDetectBarcodesRequest
import platform.Vision.VNImageRequestHandler

actual class QrCodeRepository {
    actual suspend fun getInfoFromQRCode(bitmap: ImageBitmap): Result<List<String>> = try {
        withContext(Dispatchers.Default) { readQrCodes(bitmap.encodeToByteArray().toNSData()) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    actual suspend fun shareImage(bitmap: ImageBitmap, title: String) = sharePng(bitmap.encodeToByteArray(), title)

    /** The share sheet has "Save to Files", so saving goes through it too. */
    actual suspend fun saveImage(bitmap: ImageBitmap, title: String) = shareImage(bitmap, title)

    actual suspend fun shareUrl(url: String, title: String) = shareText(url)
}

/**
 * The texts of the QR codes in [image], or why there are none: the picture couldn't be read, or it has no code.
 *
 * Vision kills the process on the iOS 17.5 simulator, on the CPU too, so `PlatformFeatures.qrScanning` is off until this
 * has read a picture on a device.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun readQrCodes(image: NSData): Result<List<String>> = memScoped {
    val request = VNDetectBarcodesRequest().apply { symbologies = listOf(VNBarcodeSymbologyQR) }
    val error = alloc<ObjCObjectVar<NSError?>>()
    val read = VNImageRequestHandler(data = image, options = emptyMap<Any?, Any>()).performRequests(listOf(request), error = error.ptr)
    val texts = request.results.orEmpty().filterIsInstance<VNBarcodeObservation>().mapNotNull { it.payloadStringValue }
    when {
        !read -> Result.failure(IllegalStateException(error.value?.localizedDescription ?: "The picture couldn't be read"))
        texts.isEmpty() -> Result.failure(NoSuchElementException("No QR code found"))
        else -> Result.success(texts)
    }
}
