package com.programmersbox.manga.shared.pageeditor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap

@Composable
actual fun rememberPageImageSharer(): PageImageSharer = remember {
    object : PageImageSharer {
        override val shareLabel: String = "Share"

        override suspend fun share(image: ImageBitmap, fileName: String) {
            // TODO: present a UIActivityViewController with the encoded PNG.
        }
    }
}
