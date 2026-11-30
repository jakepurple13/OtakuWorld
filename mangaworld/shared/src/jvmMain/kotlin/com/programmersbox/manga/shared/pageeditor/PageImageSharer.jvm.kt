package com.programmersbox.manga.shared.pageeditor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException

internal class ImageTransferable(val image: java.awt.Image) : Transferable {
    override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)

    override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == DataFlavor.imageFlavor

    override fun getTransferData(flavor: DataFlavor): Any {
        if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
        return image
    }
}

@Composable
actual fun rememberPageImageSharer(): PageImageSharer = remember {
    object : PageImageSharer {
        override val shareLabel: String = "Copy image"

        override suspend fun share(image: ImageBitmap, fileName: String) {
            withContext(Dispatchers.IO) {
                Toolkit.getDefaultToolkit().systemClipboard
                    .setContents(ImageTransferable(image.toAwtImage()), null)
            }
        }
    }
}
