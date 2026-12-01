package com.programmersbox.anime.shared.videos

@androidx.compose.runtime.Composable
internal actual fun VideoPermissionGate(
    topBar: @androidx.compose.runtime.Composable () -> Unit,
    content: @androidx.compose.runtime.Composable com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageGateScope.() -> Unit,
) {
    with(com.programmersbox.kmpuiviews.presentation.components.storagegate.NoStorageGate) { content() }
}

@androidx.compose.runtime.Composable
internal actual fun VideoThumbnail(path: String, modifier: androidx.compose.ui.Modifier) {
}

internal actual fun videoExportRoute(path: String): androidx.navigation3.runtime.NavKey? = null

@androidx.compose.runtime.Composable
internal actual fun rememberSubtitleGenerator(): com.programmersbox.anime.shared.subtitlegen.SubtitleGenerator? = null
