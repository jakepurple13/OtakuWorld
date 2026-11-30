package com.programmersbox.anime.shared.videoplayer

import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayerSourceShowUrlTest {
    @Test
    fun downloadedFileClearsShowUrl() {
        val holder = StorageHolder().apply { showUrl = "show/1" }
        val source = playerSource(VideoScreen("/tmp/a.mp4", "a", true, ""), holder)
        assertEquals(PlayerSource.LocalFile("/tmp/a.mp4"), source)
        assertNull(holder.showUrl)
    }

    @Test
    fun streamKeepsShowUrl() {
        val holder = StorageHolder().apply { showUrl = "show/1" }
        playerSource(VideoScreen("http://v", "a", false, ""), holder)
        assertEquals("show/1", holder.showUrl)
    }
}
