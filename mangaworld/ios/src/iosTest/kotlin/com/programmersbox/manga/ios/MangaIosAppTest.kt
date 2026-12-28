package com.programmersbox.manga.ios

import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.manga.shared.reader.ReadViewModel
import org.koin.core.context.stopKoin
import org.koin.core.parameter.parametersOf
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MangaIosAppTest {
    @AfterTest
    fun tearDown() = stopKoin()

    @Test
    fun appBindsItsGenericInfoAndReader() {
        val koin = createMangaApp(isDebug = true).koin

        val genericInfo = assertIs<GenericMangaIos>(koin.get<KmpGenericInfo>())
        assertEquals("manga", genericInfo.sourceType)
        assertFalse(genericInfo.supportsBatchDownload)

        val reader = koin.get<ReadViewModel> {
            parametersOf(ReadViewModel.MangaReader(mangaTitle = "Title", downloaded = false))
        }
        assertEquals("Title", reader.title)
        assertTrue(reader.list.isEmpty())
    }
}
