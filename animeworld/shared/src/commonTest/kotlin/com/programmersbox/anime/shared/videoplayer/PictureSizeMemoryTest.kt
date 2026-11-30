package com.programmersbox.anime.shared.videoplayer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PictureSizeMemoryTest {
    @Test
    fun savesAndReads() {
        val m = emptyMap<String, PictureSize>().withPictureSize("show/1", PictureSize(PicturePreset.Fill))
        assertEquals(PictureSize(PicturePreset.Fill), m.pictureSizeFor("show/1"))
    }

    @Test
    fun defaultRemovesEntry() {
        val m = mapOf("show/1" to PictureSize(PicturePreset.Fill)).withPictureSize("show/1", PictureSize.Default)
        assertTrue(m.isEmpty())
    }

    @Test
    fun nullSizeRemovesEntry() {
        val m = mapOf("show/1" to PictureSize(PicturePreset.Fill)).withPictureSize("show/1", null)
        assertTrue(m.isEmpty())
    }

    @Test
    fun nullShowUrlNeverSaves() {
        assertTrue(emptyMap<String, PictureSize>().withPictureSize(null, PictureSize(PicturePreset.Fill)).isEmpty())
        assertEquals(PictureSize.Default, mapOf("x" to PictureSize(PicturePreset.Fill)).pictureSizeFor(null))
    }

    @Test
    fun roundTripsJson() {
        val m = mapOf("a" to PictureSize(PicturePreset.Fit, 1.5f), "b" to PictureSize(PicturePreset.Original))
        assertEquals(m, decodePictureSizes(encodePictureSizes(m)))
    }

    @Test
    fun corruptStoreReadsAsEmpty() {
        assertTrue(decodePictureSizes("{not json").isEmpty())
        assertTrue(decodePictureSizes("""{"a":{"preset":"Huge","zoom":2.0}}""").isEmpty())
    }
}
