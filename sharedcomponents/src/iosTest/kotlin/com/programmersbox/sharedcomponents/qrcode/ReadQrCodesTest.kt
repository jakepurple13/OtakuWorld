package com.programmersbox.sharedcomponents.qrcode

import com.programmersbox.sharedcomponents.share.toNSData
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs

class ReadQrCodesTest {
    /** Decoding a real picture isn't tested: Vision kills the process on the iOS 17.5 simulator. */
    @Test
    fun anUnreadablePictureIsNotReportedAsHavingNoCode() {
        val error = readQrCodes("not a picture".encodeToByteArray().toNSData()).exceptionOrNull()
        assertIs<IllegalStateException>(error)
        assertFalse(error.message.isNullOrBlank())
    }
}
