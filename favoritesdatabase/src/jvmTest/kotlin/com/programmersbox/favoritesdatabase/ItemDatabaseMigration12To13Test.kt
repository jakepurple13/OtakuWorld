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

class ItemDatabaseMigration12To13Test {

    private val dbFile = File.createTempFile("item-migration-12-13-test", ".db").also {
        it.delete()
        it.deleteOnExit()
    }

    @AfterTest
    fun tearDown() {
        dbFile.delete()
    }

    // Room validates the new table against the v13 schema when it opens the migrated database.
    @Test fun `migration 12 to 13 adds list_moods and keeps mood_tags`() = runTest {
        createDatabaseAtVersion(
            file = dbFile,
            databaseClass = "com.programmersbox.favoritesdatabase.ItemDatabase",
            version = 12,
            seed = listOf(
                "INSERT INTO FavoriteItem (title, description, url, imageUrl, sources) " +
                    "VALUES ('Frieren', 'An elf mage', 'fav', '', 'Source')",
                "INSERT INTO mood_tags (url, moods, updated_at) VALUES ('fav', '[\"cozy\"]', 1)",
            ),
        )

        val database = Room.databaseBuilder<ItemDatabase>(name = dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*ItemDatabase.MIGRATIONS)
            .build()
        val dao = database.itemDao()

        assertEquals(listOf("fav"), dao.getAllFavoritesSync().map { it.url })
        assertEquals(listOf("fav"), dao.allMoodRows().first().map { it.url })
        assertTrue(dao.listMoodsFlow().first().isEmpty())

        database.close()
    }
}
