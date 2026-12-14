package com.programmersbox.manga.shared.translate.readers

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.vinceglb.filekit.PlatformFile

/** Desktop: files dropped on this element go to [onFiles]; [onHover] while a drag is over it. Elsewhere a no-op. */
@Composable
expect fun Modifier.readerFilesDrop(onHover: (Boolean) -> Unit, onFiles: (List<PlatformFile>) -> Unit): Modifier
