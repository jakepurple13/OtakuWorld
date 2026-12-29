package com.programmersbox.favoritesdatabase

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HistoryDatabaseMigration3To4Test {

    private val dbFile = File.createTempFile("history-migration-3-4-test", ".db").also {
        it.delete()
        it.deleteOnExit()
    }

    @AfterTest
    fun tearDown() {
        dbFile.delete()
    }

    @Test fun `continue watching table is added and history survives`() = runTest {
        createDatabaseAtVersion(
            file = dbFile,
            databaseClass = "com.programmersbox.favoritesdatabase.HistoryDatabase",
            version = 3,
            seed = listOf(
                "INSERT INTO History (time, search_text) VALUES (1, 'blue lock')",
                "INSERT INTO RecentlyViewed (title, description, url, imageUrl, sources, timestamp) " +
                    "VALUES ('Blue Lock', '', 'u1', '', 'Source', 1)",
            ),
        )

        val database = Room.databaseBuilder<HistoryDatabase>(name = dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
        val dao = database.historyDao()

        assertEquals(listOf("blue lock"), dao.getAllHistory().first().map { it.searchText })
        assertEquals(listOf("Blue Lock"), dao.getRecentlyViewed().first().map { it.title })
        assertTrue(dao.getContinueWatching().first().isEmpty())

        database.close()
    }
}
