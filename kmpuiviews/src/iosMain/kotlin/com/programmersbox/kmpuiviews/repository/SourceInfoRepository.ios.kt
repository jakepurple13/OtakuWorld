package com.programmersbox.kmpuiviews.repository

import androidx.compose.ui.platform.Clipboard
import com.programmersbox.jsextensionloader.JsExtensionRepository
import com.programmersbox.kmpmodels.KmpSourceInformation

actual class SourceInfoRepository(
    private val jsExtensionRepository: JsExtensionRepository,
) {
    /** The script's own version, or empty when the source isn't a loaded script. */
    actual fun versionName(kmpSourceInformation: KmpSourceInformation): String =
        jsExtensionRepository.extensions.value
            .find { "js.${it.manifest.id}" == kmpSourceInformation.packageName }
            ?.manifest
            ?.version
            .orEmpty()

    actual fun uninstall(kmpSourceInformation: KmpSourceInformation) {
    }

    actual suspend fun copyUrl(clipboard: Clipboard, url: String) {
    }
}
