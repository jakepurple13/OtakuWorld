package com.programmersbox.manga.shared.downloads

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import com.programmersbox.kmpuiviews.presentation.components.storagegate.FrameStyle
import com.programmersbox.kmpuiviews.presentation.components.storagegate.MediaKind
import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageAccessGate
import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageGateCopy
import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageGateScope

@Composable
actual fun PermissionRequester(
    contentPadding: PaddingValues,
    onAccessOpen: () -> Unit,
    content: @Composable StorageGateScope.() -> Unit,
) {
    StorageAccessGate(
        kind = MediaKind.Images,
        copy = StorageGateCopy(
            headline = "See your downloaded chapters",
            ask = "MangaWorld reads the chapter pages saved in Downloads. To find them, it needs access to photos. Nothing leaves your device.",
            denied = "Without access, your downloaded chapters stay hidden. You can allow it any time.",
            blocked = "Access is turned off for MangaWorld. Turn it on in Settings:",
            selectedOnly = "Showing selected photos only. Some chapters may be hidden.",
        ),
        frameStyle = FrameStyle.Page,
        contentPadding = contentPadding,
        onAccessOpen = onAccessOpen,
        content = content,
    )
}
