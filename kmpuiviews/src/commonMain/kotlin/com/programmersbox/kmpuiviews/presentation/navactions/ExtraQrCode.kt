package com.programmersbox.kmpuiviews.presentation.navactions

/** An app that understands another kind of QR code registers one in Koin. The scanner of titles then opens those too. */
interface ExtraQrCode {
    /** What the scanner asks for, in place of its own text. */
    val hint: String

    fun accepts(text: String): Boolean

    /** The scanner is closed by then. [text] can hold a secret, so don't log it. */
    fun open(text: String, navController: NavigationActions)
}
