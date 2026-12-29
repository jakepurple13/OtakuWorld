package com.programmersbox.novel.ios

import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.OtakuIosApp
import com.programmersbox.novel.shared.reader.ReadViewModel
import org.koin.core.context.stopKoin
import org.koin.core.parameter.parametersOf
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NovelIosAppTest {
    private var app: OtakuIosApp? = null

    @AfterTest
    fun tearDown() {
        // Without an app, Koin may still have started before the failure.
        app?.stop() ?: stopKoin()
    }

    @Test
    fun appBindsItsGenericInfoAndReader() {
        val koin = createNovelApp(isDebug = true).also { app = it }.koin

        val genericInfo = assertIs<GenericNovelIos>(koin.get<KmpGenericInfo>())
        assertEquals("novel", genericInfo.sourceType)

        val reader = koin.get<ReadViewModel> {
            parametersOf(ReadViewModel.NovelReader(novelTitle = "Title", downloaded = false))
        }
        assertEquals("Title", reader.title)
        assertTrue(reader.list.isEmpty())
    }
}
