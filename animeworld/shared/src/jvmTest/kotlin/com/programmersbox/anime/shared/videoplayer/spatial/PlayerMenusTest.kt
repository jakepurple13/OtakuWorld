package com.programmersbox.anime.shared.videoplayer.spatial

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class PlayerMenusTest {
    private val time = TestTimeSource()
    private val menus = PlayerMenus(time)

    @Test
    fun a_button_opens_and_closes_its_menu() {
        menus.toggle(PlayerMenu.Cast)
        assertEquals(PlayerMenu.Cast, menus.open)
        menus.toggle(PlayerMenu.Cast)
        assertNull(menus.open)
    }

    @Test
    fun another_button_switches_to_its_menu() {
        menus.toggle(PlayerMenu.Cast)
        // A press on it is outside the open menu
        menus.dismiss(PlayerMenu.Cast)
        menus.toggle(PlayerMenu.Subtitles)
        assertEquals(PlayerMenu.Subtitles, menus.open)
        // The one that fades out
        menus.dismiss(PlayerMenu.Cast)
        assertEquals(PlayerMenu.Subtitles, menus.open)
    }

    @Test
    fun a_button_doesnt_open_the_menu_that_its_own_press_closed() {
        menus.toggle(PlayerMenu.Cast)
        menus.dismiss(PlayerMenu.Cast)
        time += 100.milliseconds
        menus.toggle(PlayerMenu.Cast)
        assertNull(menus.open)

        menus.toggle(PlayerMenu.Cast)
        assertEquals(PlayerMenu.Cast, menus.open)
        menus.dismiss(PlayerMenu.Cast)
        time += 1000.milliseconds
        menus.toggle(PlayerMenu.Cast)
        assertEquals(PlayerMenu.Cast, menus.open)
    }

    @Test
    fun close_tells_whether_there_was_a_menu() {
        assertFalse(menus.close())

        menus.toggle(PlayerMenu.Cast)
        assertTrue(menus.close())
        assertNull(menus.open)
        assertFalse(menus.close())

        menus.toggle(PlayerMenu.Cast)
        menus.dismiss(PlayerMenu.Cast)
        assertTrue(menus.close())
        assertFalse(menus.close())

        menus.toggle(PlayerMenu.Cast)
        menus.dismiss(PlayerMenu.Cast)
        time += 1000.milliseconds
        assertFalse(menus.close())
    }
}
