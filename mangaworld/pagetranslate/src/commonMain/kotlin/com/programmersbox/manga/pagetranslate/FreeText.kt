package com.programmersbox.manga.pagetranslate

import com.programmersbox.kmpuiviews.translation.normalizeLang
import com.programmersbox.kmpuiviews.translation.primaryLang
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.outsideBalloon

/*
 * Text outside every balloon (signatures, credits, watermarks, sound effects) is left as the
 * page's own art when it isn't worth lettering. Text inside a balloon is never kept.
 */

/**
 * True when [bubble] is kept before it is translated: sound effects are off, or it has too few
 * characters of [sourceLang]'s script (fewer than 1 Han/kana on a Japanese or Chinese page, fewer
 * than 2 Latin letters otherwise). A bubble the reader edited is kept only when sound effects are off.
 */
internal fun keepBeforeTranslating(bubble: Bubble, sourceLang: String, style: LetterStyle): Boolean {
    if (!bubble.outsideBalloon) return false
    if (!style.sfx) return true
    if (bubble.edit != null) return false
    val lang = sourceLang.normalizeLang().primaryLang()
    return if (lang == "ja" || lang == "zh") {
        bubble.source.count { it.isCjk() } < 1
    } else {
        // Every language that isn't ja/zh counts Latin letters: right for the v1 readers, but once
        // reader packs add other scripts (Korean, Cyrillic, ...) this keeps all their outside-balloon text.
        bubble.source.count { it.isLatinLetter() } < 2
    }
}

/** True when the translator passed [bubble]'s text through unchanged (ignoring case, spaces and punctuation): it isn't words in the source language. */
internal fun keepAfterTranslating(bubble: Bubble, translation: String): Boolean {
    if (!bubble.outsideBalloon || bubble.edit != null) return false
    val source = bubble.source.reduced()
    return source.isNotEmpty() && source == translation.reduced()
}

private fun String.reduced() = lowercase().filter { it.isLetterOrDigit() }

private fun Char.isCjk() =
    this in '぀'..'ヿ' || this in '㐀'..'䶿' || this in '一'..'鿿' || this in 'ｦ'..'ﾟ'

private fun Char.isLatinLetter() =
    this in 'A'..'Z' || this in 'a'..'z' || (this in 'À'..'ɏ' && this != '×' && this != '÷')
