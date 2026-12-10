package com.programmersbox.favoritesdatabase

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ListMoodsDaoTest {
    private lateinit var dbFile: File
    private lateinit var database: ItemDatabase
    private lateinit var dao: ItemDao

    @BeforeTest
    fun setUp() {
        dbFile = File.createTempFile("list-moods-dao-test", ".db").also { it.deleteOnExit() }
        database = Room.databaseBuilder<ItemDatabase>(name = dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
        dao = database.itemDao()
    }

    @AfterTest
    fun tearDown() {
        database.close()
        dbFile.delete()
    }

    @Test fun `upsert then flow returns the row`() = runTest {
        val row = ListMoodRow("l1", """["cozy"]""", 1)
        dao.upsertListMoods(row)
        assertEquals(listOf(row), dao.listMoodsFlow().first())
    }

    @Test fun `upsert replaces by uuid`() = runTest {
        dao.upsertListMoods(ListMoodRow("l1", """["cozy"]""", 1))
        dao.upsertListMoods(ListMoodRow("l1", """["dark"]""", 2))
        assertEquals("""["dark"]""", dao.listMoodsOnce("l1")!!.moods)
    }

    @Test fun `delete removes the row`() = runTest {
        dao.upsertListMoods(ListMoodRow("l1", """["cozy"]""", 1))
        dao.deleteListMoods("l1")
        assertNull(dao.listMoodsOnce("l1"))
    }

    @Test fun `moodRowsFor returns only the asked urls`() = runTest {
        dao.upsertMoods(MoodTagRow("u1", """["cozy"]""", 1))
        dao.upsertMoods(MoodTagRow("u2", """["dark"]""", 1))
        dao.upsertMoods(MoodTagRow("u3", """["funny"]""", 1))
        assertEquals(setOf("u1", "u3"), dao.moodRowsFor(listOf("u1", "u3")).map { it.url }.toSet())
    }
}
