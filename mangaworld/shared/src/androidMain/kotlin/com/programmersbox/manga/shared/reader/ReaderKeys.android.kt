package com.programmersbox.manga.shared.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.programmersbox.mangasettings.ReaderBarDevice

internal actual val platformBarDevices: List<ReaderBarDevice> = listOf(ReaderBarDevice.Phone, ReaderBarDevice.Tablet)

@Composable
internal actual fun rememberReaderPlatformActions(): ReaderPlatformActions = remember {
    ReaderPlatformActions(
        toggleFullscreen = null,
        exitFullscreen = { false },
        openShortcuts = null,
        showEditPageButton = false,
        barDevices = platformBarDevices,
    )
}

internal actual fun androidx.compose.ui.Modifier.trackpadZoom(zoomState: net.engawapg.lib.zoomable.ZoomState): androidx.compose.ui.Modifier = this
