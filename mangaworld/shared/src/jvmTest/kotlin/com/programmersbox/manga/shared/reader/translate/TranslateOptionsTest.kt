package com.programmersbox.manga.shared.reader.translate

import com.programmersbox.kmpuiviews.translation.languageName
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.reader.PageLanguages
import com.programmersbox.manga.pagetranslate.readers.FromRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TranslateOptionsTest {

    @Test
    fun fromListGroupsUserReadersFirst() {
        val sections = fromSections(listOf(FromRow("ko", "Korean reader"), FromRow("ja", null), FromRow("en", null)))
        assertEquals(listOf(FromRow("ko", "Korean reader")), sections.yours)
        // Built in sorted by name: English, Japanese.
        assertEquals(listOf("en", "ja"), sections.builtIn.map { it.code })
    }

    @Test
    fun userOwnedBuiltInLanguageMovesToYourReaders() {
        val sections = fromSections(listOf(FromRow("en", "Latin reader"), FromRow("ja", null), FromRow("zh", null)))
        assertEquals(listOf("en"), sections.yours.map { it.code })
        assertEquals(listOf("zh", "ja").sortedBy(::languageName), sections.builtIn.map { it.code })
        assertFalse(sections.builtIn.any { it.code == "en" })
    }

    @Test
    fun readByUserReader_followsTheSourceThenTheDetectedLanguage() {
        val rows = listOf(FromRow("ko", "Korean reader"), FromRow("ja", null))
        assertTrue(PageLanguages("ko", "en", "en", null, true).readByUserReader(rows))
        assertTrue(PageLanguages(null, "en", "en", "ko", true).readByUserReader(rows))
        assertFalse(PageLanguages("ja", "en", "en", "ko", true).readByUserReader(rows))
        assertFalse(PageLanguages(null, "en", "en", null, true).readByUserReader(rows))
    }

    @Test
    fun chip_noReader_offersAddAReader_andStays() {
        assertEquals(
            ChipMessage("No reader for Korean", addReader = true),
            chipMessage(PageStage.NoReader("ko"), 3, emptyList()),
        )
    }

    @Test
    fun chip_noText_onAUserReaderPage_saysTheFinderMayMissTheScript() {
        assertEquals(
            ChipMessage(
                "No text found on this page. The text finder may not see this script; your reader only runs on text the finder finds.",
                autoHide = true,
            ),
            chipMessage(PageStage.NoText, 3, emptyList(), userReader = true),
        )
        assertEquals(ChipMessage("No text on this page", autoHide = true), chipMessage(PageStage.NoText, 3, emptyList()))
    }
}
