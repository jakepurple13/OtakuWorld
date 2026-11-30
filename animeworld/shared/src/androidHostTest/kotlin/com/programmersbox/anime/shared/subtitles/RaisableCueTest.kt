package com.programmersbox.anime.shared.subtitles

import androidx.media3.common.text.Cue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class RaisableCueTest {

    private fun cue(line: Float, lineType: Int, anchor: Int): Cue = Cue.Builder()
        .setText("Hello")
        .setLine(line, lineType)
        .setLineAnchor(anchor)
        .build()

    @Test
    fun ssaDefaultBottomCueLosesItsLineSoBottomPaddingApplies() {
        // SsaParser puts bottom-aligned dialogue at line 0.95, anchor END.
        val raised = cue(0.95f, Cue.LINE_TYPE_FRACTION, Cue.ANCHOR_TYPE_END).raisable()
        assertEquals(Cue.DIMEN_UNSET, raised.line)
    }

    @Test
    fun srtBottomAlignmentTagCueLosesItsLine() {
        // SubripParser puts {\an1..3} cues at line 0.92, anchor END.
        val raised = cue(0.92f, Cue.LINE_TYPE_FRACTION, Cue.ANCHOR_TYPE_END).raisable()
        assertEquals(Cue.DIMEN_UNSET, raised.line)
    }

    @Test
    fun topAndMiddleCuesKeepTheirPlace() {
        val top = cue(0.05f, Cue.LINE_TYPE_FRACTION, Cue.ANCHOR_TYPE_START)
        val middle = cue(0.5f, Cue.LINE_TYPE_FRACTION, Cue.ANCHOR_TYPE_MIDDLE)
        assertSame(top, top.raisable())
        assertSame(middle, middle.raisable())
    }

    @Test
    fun unpositionedAndLineNumberCuesAreUntouched() {
        val unset = Cue.Builder().setText("Hi").build()
        val numbered = cue(-1f, Cue.LINE_TYPE_NUMBER, Cue.ANCHOR_TYPE_END)
        assertSame(unset, unset.raisable())
        assertSame(numbered, numbered.raisable())
    }
}
