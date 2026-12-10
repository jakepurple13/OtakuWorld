package com.programmersbox.uiviews

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.SourceRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExampleSourceSetupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var dataStoreHandling: DataStoreHandling

    @Before
    fun setUp() {
        otakuDataStore = PreferenceDataStoreFactory.create(
            produceFile = { File(tempFolder.newFolder(), "test.preferences_pb") }
        )
        dataStoreHandling = DataStoreHandling()
    }

    @Test
    fun `null current service selects the example`() = runBlocking {
        val repository = SourceRepository()
        val registered = mutableListOf<String>()

        setUpExampleSources("anime", repository, dataStoreHandling.currentService) { registered += it }

        assertEquals("ExampleService", dataStoreHandling.currentService.getOrNull())
        assertTrue(repository.list.any { it.packageName == "com.example" })
        assertEquals(listOf("example_anime"), registered)
    }

    @Test
    fun `stored source is kept`() = runBlocking {
        dataStoreHandling.currentService.set("MangaDex")

        setUpExampleSources("manga", SourceRepository(), dataStoreHandling.currentService) { }

        assertEquals("MangaDex", dataStoreHandling.currentService.getOrNull())
    }

    @Test
    fun `registerJs failure still selects the example and does not throw`() = runBlocking {
        setUpExampleSources("anime", SourceRepository(), dataStoreHandling.currentService) {
            error("boom")
        }

        assertEquals("ExampleService", dataStoreHandling.currentService.getOrNull())
    }
}
