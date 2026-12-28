package com.programmersbox.manga.shared.pageeditor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import com.programmersbox.sharedcomponents.share.sharePng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
actual fun rememberPageImageSharer(): PageImageSharer = remember {
    object : PageImageSharer {
        override val shareLabel: String = "Share"

        override suspend fun share(image: ImageBitmap, fileName: String) {
            val png = withContext(Dispatchers.Default) { encodePageImage(image, PageImageFormat.Png) }
            sharePng(png, fileName)
        }
    }
}
