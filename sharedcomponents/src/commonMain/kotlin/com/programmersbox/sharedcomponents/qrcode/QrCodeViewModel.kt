package com.programmersbox.sharedcomponents.qrcode

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel

class QrCodeViewModel(
    val qrCodeRepository: QrCodeRepository,
) : ViewModel() {
    /** The text of the QR code in [bitmap]. */
    suspend fun scanQrCodeFromImage(bitmap: ImageBitmap): Result<String> {
        return qrCodeRepository
            .getInfoFromQRCode(bitmap)
            .mapCatching { texts -> texts.first() }
            .onFailure { it.printStackTrace() }
    }
}