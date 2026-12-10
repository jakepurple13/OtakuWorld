package com.programmersbox.manga.pagetranslate

import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.outsideBalloon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FreeTextTest {
    private val balloon = Box(0f, 0f, 10f, 10f)

    private fun bubble(source: String, inBalloon: Boolean = false, edit: String? = null, isSfx: Boolean = false) =
        Bubble(0, Box(1f, 1f, 9f, 9f), if (inBalloon) balloon else null, isSfx, false, source, edit = edit)

    private val sfxOn = LetterStyle(sfx = true)
    private val sfxOff = LetterStyle(sfx = false)

    @Test
    fun keepBeforeTranslating_table() {
        data class Case(val name: String, val bubble: Bubble, val lang: String, val style: LetterStyle, val keep: Boolean)
        val cases = listOf(
            Case("latin signature on a ja page", bubble("WFRO"), "ja", sfxOn, true),
            Case("latin in a balloon on a ja page", bubble("WFRO", inBalloon = true), "ja", sfxOn, false),
            Case("kana sound effect", bubble("ドン"), "ja", sfxOn, false),
            Case("one kana", bubble("ド"), "ja", sfxOn, false),
            Case("punctuation only", bubble("!"), "es", sfxOn, true),
            Case("one latin letter", bubble("Z"), "es", sfxOn, true),
            Case("latin word", bubble("BOOM"), "es", sfxOn, false),
            Case("sfx off keeps an edited bubble", bubble("ドン", edit = "BANG"), "ja", sfxOff, true),
            Case("sfx off keeps text outside balloons", bubble("ドン"), "ja", sfxOff, true),
            Case("sfx off never keeps text in a balloon", bubble("ドン", inBalloon = true), "ja", sfxOff, false),
            Case("edited is never kept with sfx on", bubble("WFRO", edit = "WFRO"), "ja", sfxOn, false),
            Case("isSfx with a balloon counts as outside", bubble("WFRO", inBalloon = true, isSfx = true), "ja", sfxOn, true),
            Case("regional tag", bubble("WFRO"), "zh-TW", sfxOn, true),
        )
        for (case in cases) {
            assertEquals(case.keep, keepBeforeTranslating(case.bubble, case.lang, case.style), case.name)
        }
    }

    @Test
    fun keepAfterTranslating_passThroughOnly() {
        assertTrue(keepAfterTranslating(bubble("BOOM"), "boom!"))
        assertFalse(keepAfterTranslating(bubble("ZAS"), "WHAM"))
        assertFalse(keepAfterTranslating(bubble("OK", inBalloon = true), "OK"), "never in a balloon")
        assertFalse(keepAfterTranslating(bubble("BOOM", edit = "BANG"), "BOOM"), "never edited")
        assertFalse(keepAfterTranslating(bubble("!"), "!"), "empty once reduced")
    }

    @Test
    fun outsideBalloon_noBalloonOrSfxFlag() {
        assertTrue(bubble("x").outsideBalloon)
        assertFalse(bubble("x", inBalloon = true).outsideBalloon)
        assertTrue(bubble("x", inBalloon = true, isSfx = true).outsideBalloon)
    }
}
