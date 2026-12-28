package com.programmersbox.sharedcomponents.qrcode

import androidx.compose.ui.graphics.ImageBitmap
import com.programmersbox.sharedcomponents.share.sharePng
import com.programmersbox.sharedcomponents.share.shareText
import com.programmersbox.sharedcomponents.share.toNSData
import io.github.vinceglb.filekit.dialogs.compose.util.encodeToByteArray
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Vision.VNBarcodeObservation
import platform.Vision.VNBarcodeSymbologyQR
import platform.Vision.VNDetectBarcodesRequest
import platform.Vision.VNImageRequestHandler

actual class QrCodeRepository {
    @OptIn(ExperimentalForeignApi::class)
    actual suspend fun getInfoFromQRCode(bitmap: ImageBitmap): Result<List<String>> = try {
        val texts = withContext(Dispatchers.Default) {
            val request = VNDetectBarcodesRequest().apply { symbologies = listOf(VNBarcodeSymbologyQR) }
            VNImageRequestHandler(data = bitmap.encodeToByteArray().toNSData(), options = emptyMap<Any?, Any>())
                .performRequests(listOf(request), error = null)
            request.results.orEmpty().filterIsInstance<VNBarcodeObservation>().mapNotNull { it.payloadStringValue }
        }
        if (texts.isEmpty()) Result.failure(NoSuchElementException("No QR code found")) else Result.success(texts)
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
