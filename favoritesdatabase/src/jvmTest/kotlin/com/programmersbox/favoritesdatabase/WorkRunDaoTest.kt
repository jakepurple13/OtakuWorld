package com.programmersbox.favoritesdatabase

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkRunDaoTest {

    private lateinit var dbFile: File
    private lateinit var database: WorkRunDatabase
    private lateinit var dao: WorkRunDao

    @BeforeTest
    fun setUp() {
        dbFile = File.createTempFile("work-run-dao-test", ".db").also { it.deleteOnExit() }
        database = Room.databaseBuilder<WorkRunDatabase>(name = dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
        dao = database.workRunDao()
    }

    @AfterTest
    fun tearDown() {
        database.close()
        dbFile.delete()
    }

    @Test fun `ensureOpen twice for same workId inserts one row`() = runTest {
        dao.ensureOpen("w1", "A", 1)
        dao.ensureOpen("w1", "A", 2)

        assertEquals(1, dao.getAll().size)
    }

    @Test fun `ensureOpen trims to newest 20 per worker key`() = runTest {
        (1..25).forEach {
            dao.ensureOpen("a$it", "A", it.toLong())
            dao.finish("a$it", it + 100L, "Succeeded", null)
        }
        dao.ensureOpen("b1", "B", 1)

        val all = dao.getAll()
        val a = all.filter { it.workerKey == "A" }
        assertEquals(20, a.size)
        assertEquals(6L, a.minOf { it.startedAt })
        assertEquals(1, all.count { it.workerKey == "B" })
    }

    @Test fun `finish keeps a result already set by markFailed`() = runTest {
        dao.markFailed("w1", "A", "boom", 10)
        dao.finish("w1", 20, "Succeeded", null)

        val row = dao.getAll().single()
        assertEquals("Failed", row.result)
        assertEquals("boom", row.message)
        assertEquals(20L, row.endedAt)
    }

    @Test fun `markFailed opens a run when none is open`() = runTest {
        dao.markFailed("w1", "A", "boom", 10)

        val row = dao.getAll().single()
        assertEquals(10L, row.startedAt)
        assertEquals("Failed", row.result)
    }

    @Test fun `closeOpenExcept closes only runs not listed`() = runTest {
        dao.ensureOpen("w1", "A", 1)
        dao.ensureOpen("w2", "B", 2)

        dao.closeOpenExcept(listOf("w2"), 50, "App closed during run")

        val rows = dao.getAll().associateBy { it.workId }
        assertEquals("Stopped", rows.getValue("w1").result)
        assertEquals(50L, rows.getValue("w1").endedAt)
        assertEquals("App closed during run", rows.getValue("w1").message)
        assertNull(rows.getValue("w2").endedAt)
    }

    @Test fun `closeOpenExcept keeps a failure already recorded`() = runTest {
        dao.markFailed("w1", "A", "boom", 1)

        dao.closeOpenExcept(emptyList(), 50, "App closed during run")

        val row = dao.getAll().single()
        assertEquals("Failed", row.result)
        assertEquals("boom", row.message)
        assertEquals(50L, row.endedAt)
    }

    @Test fun `closeOpenStartedBefore keeps a failure already recorded`() = runTest {
        dao.markFailed("w1", "A", "boom", 1)
        dao.ensureOpen("w2", "B", 2)

        dao.closeOpenStartedBefore(10, 50, "App closed during run")

        val rows = dao.getAll().associateBy { it.workId }
        assertEquals("Failed", rows.getValue("w1").result)
        assertEquals("boom", rows.getValue("w1").message)
        assertEquals(50L, rows.getValue("w1").endedAt)
        assertEquals("Stopped", rows.getValue("w2").result)
        assertEquals("App closed during run", rows.getValue("w2").message)
    }

    @Test fun `closeOpenForKeys closes only the listed keys and keeps failures`() = runTest {
        dao.ensureOpen("w1", "A", 1)
        dao.markFailed("w2", "B", "boom", 2)
        dao.ensureOpen("w3", "C", 3)

        dao.closeOpenForKeys(listOf("A", "B"), 50, "App closed during run")

        val rows = dao.getAll().associateBy { it.workId }
        assertEquals("Stopped", rows.getValue("w1").result)
        assertEquals("App closed during run", rows.getValue("w1").message)
        assertEquals(50L, rows.getValue("w1").endedAt)
        assertEquals("Failed", rows.getValue("w2").result)
        assertEquals("boom", rows.getValue("w2").message)
        assertEquals(50L, rows.getValue("w2").endedAt)
        assertNull(rows.getValue("w3").endedAt)
    }

    @Test fun `deleteStartedBefore removes old rows only`() = runTest {
        dao.ensureOpen("w1", "A", 5)
        dao.ensureOpen("w2", "A", 15)

        dao.deleteStartedBefore(10)

        assertEquals(listOf("w2"), dao.getAll().map { it.workId })
    }
}
