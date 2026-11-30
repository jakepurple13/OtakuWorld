package com.programmersbox.kmpuiviews.downloads

import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DownloadReadMarkerTest {

    private lateinit var database: ItemDatabase
    private lateinit var settings: NewSettingsHandling
    private lateinit var repository: FavoritesRepository
    private lateinit var marker: DownloadReadMarker

    private val sidecar = DownloadSidecar(
        chapterUrl = "https://example.com/item/ch1",
        chapterName = "Chapter 1",
        itemUrl = "https://example.com/item",
        source = "ExampleService",
    )

    @BeforeTest
    fun setUp() {
        database = createTestItemDatabase()
        settings = createTestNewSettingsHandling()
        repository = FavoritesRepository(
            dao = database.itemDao(),
            systemAlerter = SystemAlerter(),
            authManager = FakeAuthManager(loggedIn = false),
            sourceRepository = SourceRepository(),
        )
        marker = DownloadReadMarker(repository, settings)
    }

    @AfterTest
    fun tearDown() {
        database.close()
    }

    private suspend fun rows() = repository.getChaptersLocal(sidecar.itemUrl).first()

    private suspend fun makeIncognito() =
        database.itemDao().insertIncognitoSource(IncognitoSource(sidecar.source, sidecar.source, true))

    @Test fun `download finished does nothing with setting off`() = runTest {
        marker.onDownloadFinished(sidecar)
        assertTrue(rows().isEmpty())
    }

    @Test fun `download finished marks without read time when on`() = runTest {
        settings.markReadOnDownload.set(true)
        marker.onDownloadFinished(sidecar)
        assertEquals(0L, rows().single().createdAt)
    }

    @Test fun `download finished keeps an existing read row`() = runTest {
        settings.markReadOnDownload.set(true)
        marker.onFinishedReading(sidecar)
        val stamped = rows().single().createdAt
        assertTrue(stamped > 0)
        marker.onDownloadFinished(sidecar)
        assertEquals(stamped, rows().single().createdAt)
    }

    @Test fun `download finished skips incognito source`() = runTest {
        settings.markReadOnDownload.set(true)
        makeIncognito()
        marker.onDownloadFinished(sidecar)
        assertTrue(rows().isEmpty())
    }

    @Test fun `finished reading marks with read time`() = runTest {
        marker.onFinishedReading(sidecar)
        assertTrue(rows().single().createdAt > 0)
    }

    @Test fun `finished reading skips incognito source`() = runTest {
        makeIncognito()
        marker.onFinishedReading(sidecar)
        assertTrue(rows().isEmpty())
    }
}
