package com.programmersbox.animeworldtv.player

import androidx.media3.common.C
import com.programmersbox.animeworldtv.player.JumpSeeker.Jump
import org.junit.Assert.assertEquals
import org.junit.Test

class JumpSeekerTest {

    @Test
    fun quick_presses_in_one_direction_add_up() {
        val s = JumpSeeker()
        assertEquals(Jump(70_000, 10), s.press(1, 60_000, 600_000, nowMs = 0))
        assertEquals(Jump(80_000, 20), s.press(1, 70_000, 600_000, nowMs = 500))      // adds up
        assertEquals(Jump(90_000, 10), s.press(1, 80_000, 600_000, nowMs = 2_000))     // too late: starts again
        assertEquals(Jump(80_000, 10), s.press(-1, 90_000, 600_000, nowMs = 2_100))    // other way: starts again
    }

    @Test
    fun a_jump_stays_inside_the_video() {
        assertEquals(0L, JumpSeeker().press(-1, 4_000, 600_000, 0).targetMs)
        assertEquals(599_000L, JumpSeeker().press(1, 595_000, 600_000, 0).targetMs)    // never past the end
        assertEquals(70_000L, JumpSeeker().press(1, 60_000, C.TIME_UNSET, 0).targetMs) // unknown length
    }

    @Test
    fun forward_never_goes_back() {
        assertEquals(599_500L, JumpSeeker().press(1, 599_500, 600_000, 0).targetMs)
        assertEquals(0L, JumpSeeker().press(1, 0, 400, 0).targetMs)
    }

    @Test
    fun presses_at_the_end_do_not_count() {
        val s = JumpSeeker()
        s.press(1, 585_000, 600_000, 0)
        assertEquals(Jump(599_000, 20), s.press(1, 595_000, 600_000, 100))
        assertEquals(Jump(599_000, 20), s.press(1, 599_000, 600_000, 200))
    }
}
