package com.programmersbox.manga.shared.downloads

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import com.programmersbox.kmpuiviews.presentation.components.storagegate.NoStorageGate
import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageGateScope

@Composable
actual fun PermissionRequester(
    contentPadding: PaddingValues,
    onAccessOpen: () -> Unit,
    content: @Composable StorageGateScope.() -> Unit,
) {
    NoStorageGate.content()
}
