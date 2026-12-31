package com.programmersbox.kmpuiviews.translation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LanguageCodesTest {
    @Test fun `codes are normalized`() = assertEquals("ja-jp", " JA_jp ".normalizeLang())
    @Test fun `aliases use the translator's code`() {
        assertEquals("tl", "fil".primaryLang()); assertEquals("no", "nb-no".primaryLang()); assertEquals("no", "nn".primaryLang())
    }
    @Test fun `multi-language sources state nothing`() {
        listOf(null, "", "all", "other", "multi", "auto").forEach { assertNull(statedLanguage(it)) }
    }
    @Test fun `a regional code still has a name`() {
        assertEquals("Portuguese", languageName("pt-BR")); assertEquals("xx", languageName("xx"))
    }
}
