package com.programmersbox.kmpuiviews.presentation.details

import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestHeatMapDatabase
import com.programmersbox.kmpuiviews.testing.createTestHistoryDatabase
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SaveVisitTest {
    private val itemDatabase = createTestItemDatabase()
    private val historyDatabase = createTestHistoryDatabase()
    private val heatMapDatabase = createTestHeatMapDatabase()

    @AfterTest
    fun tearDown() = listOf(itemDatabase, historyDatabase, heatMapDatabase).forEach { it.close() }

    @Test
    fun `each visit counts in the heat map and the title is in History once`() = runBlocking {
        val info = KmpInfoModel("Show", "", "https://example.com/", "", emptyList(), emptyList(), emptyList(), ExampleService())
        val favorites = FavoritesRepository(itemDatabase.itemDao(), SystemAlerter(), FakeAuthManager(), SourceRepository())
        val settings = createTestDataStoreHandling()

        repeat(2) { historyDatabase.historyDao().saveVisit(info, heatMapDatabase.heatMapDao(), favorites, settings) }

        assertEquals(listOf("Show"), historyDatabase.historyDao().getAllRecentlyViewedSync().map { it.title })
        assertEquals(listOf(2), heatMapDatabase.heatMapDao().getAllHeatMapsSync().map { it.count })
    }
}
