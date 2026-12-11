package com.programmersbox.manga.shared.translate.readers

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.vinceglb.filekit.PlatformFile

@Composable
actual fun Modifier.readerFilesDrop(onHover: (Boolean) -> Unit, onFiles: (List<PlatformFile>) -> Unit): Modifier = this
