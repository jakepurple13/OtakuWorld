package com.programmersbox.manga.pagetranslate.readers

import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderDictionaryTest {
    @Test
    fun txtDictionaryIgnoresBomCrlfAndTrailingLine() {
        val clean = parseReaderDictionary("d.txt", "가\n나\n다")
        assertEquals(clean, parseReaderDictionary("d.txt", "\uFEFF가\r\n나\r\n다\r\n"))
        assertEquals(3, clean.size)
    }

    @Test
    fun txtDictionaryKeepsASpaceEntry() = assertEquals(listOf("a", " "), parseReaderDictionary("d.txt", "a\n \n"))

    @Test
    fun jsonDictionary() = assertEquals(listOf("a", "b"), parseReaderDictionary("d.json", """["a","b"]"""))
}
