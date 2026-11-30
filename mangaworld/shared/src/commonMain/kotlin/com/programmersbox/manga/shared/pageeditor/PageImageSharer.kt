package com.programmersbox.manga.shared.pageeditor

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

interface PageImageSharer {
    /** "Share" on Android (system sheet), "Copy image" on desktop. */
    val shareLabel: String
    suspend fun share(image: ImageBitmap, fileName: String)
}

@Composable
expect fun rememberPageImageSharer(): PageImageSharer
