package com.programmersbox.kmpuiviews.repository

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import com.programmersbox.jsextensionloader.JsExtensionRepository
import com.programmersbox.kmpmodels.KmpSourceInformation

actual class SourceInfoRepository(
    private val jsExtensionRepository: JsExtensionRepository,
) {
    /** The version from the catalog or the script itself, or empty when the source isn't a loaded script. */
    actual fun versionName(kmpSourceInformation: KmpSourceInformation): String =
        kmpSourceInformation.version ?: jsExtensionRepository.extensions.value
            .find { "js.${it.manifest.id}" == kmpSourceInformation.packageName }
            ?.manifest
            ?.version
            .orEmpty()

    actual fun uninstall(kmpSourceInformation: KmpSourceInformation) {
    }

    @OptIn(ExperimentalComposeUiApi::class)
    actual suspend fun copyUrl(clipboard: Clipboard, url: String) {
        clipboard.setClipEntry(ClipEntry.withPlainText(url))
    }
}
