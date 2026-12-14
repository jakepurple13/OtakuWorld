package com.programmersbox.manga.pagetranslate.readers

import kotlin.test.Test
import kotlin.test.assertEquals

class LanguageGuessTest {
    @Test
    fun guessesFromPaddleFileNames() {
        assertEquals(listOf("ko"), guessLanguages("korean_PP-OCRv5_mobile_rec.onnx"))
        assertEquals(listOf("ru", "uk", "bg"), guessLanguages("cyrillic_PP-OCRv5_mobile_rec.onnx"))
        assertEquals(listOf("ar"), guessLanguages("arabic_PP-OCRv5_mobile_rec.onnx"))
        assertEquals(listOf("hi", "mr", "ne"), guessLanguages("devanagari_PP-OCRv5_mobile_rec.onnx"))
        assertEquals(listOf("th"), guessLanguages("th_PP-OCRv5_mobile_rec.onnx"))
        assertEquals(listOf("el"), guessLanguages("el_PP-OCRv5_mobile_rec.onnx"))
        assertEquals(listOf("ta"), guessLanguages("ta_PP-OCRv5_mobile_rec.onnx"))
        assertEquals(listOf("te"), guessLanguages("te_PP-OCRv5_mobile_rec.onnx"))
        assertEquals(listOf("ko"), guessLanguages("model.onnx", "someone/ppocr-onnx/korean"))
        assertEquals(emptyList(), guessLanguages("inference.onnx"))
    }

    @Test
    fun latinExcludesJapaneseAndChinese() {
        val latin = guessLanguages("latin_PP-OCRv5_mobile_rec.onnx")
        assertEquals(false, "ja" in latin || "zh" in latin)
        assertEquals(true, "en" in latin)
    }
}
