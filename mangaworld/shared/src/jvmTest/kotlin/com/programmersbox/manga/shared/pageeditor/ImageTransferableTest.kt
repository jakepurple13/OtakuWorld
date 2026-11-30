package com.programmersbox.manga.shared.pageeditor

import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame

class ImageTransferableTest {
    private val image = BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB)
    private val transferable = ImageTransferable(image)

    @Test
    fun advertisesOnlyImageFlavor() {
        assertContains(transferable.transferDataFlavors.toList(), DataFlavor.imageFlavor)
        assertFalse(transferable.isDataFlavorSupported(DataFlavor.stringFlavor))
    }

    @Test
    fun returnsSameImage() {
        assertSame(image, transferable.getTransferData(DataFlavor.imageFlavor))
    }

    @Test
    fun otherFlavorThrows() {
        assertFailsWith<UnsupportedFlavorException> { transferable.getTransferData(DataFlavor.stringFlavor) }
    }
}
