package com.programmersbox.kmpuiviews.repository

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.favoritesdatabase.WorkRunDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

class WorkRunHistoryTest {

    private lateinit var dbFile: File
    private lateinit var database: WorkRunDatabase
    private lateinit var history: WorkRunHistoryImpl
    private var lastPrune = 0L

    private val day = 1.days.inWholeMilliseconds

    @BeforeTest
    fun setUp() {
        dbFile = File.createTempFile("work-run-history-test", ".db").also { it.deleteOnExit() }
        database = Room.databaseBuilder<WorkRunDatabase>(name = dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
        lastPrune = 0L
        history = WorkRunHistoryImpl(
            dao = database.workRunDao(),
            lastPrune = { lastPrune },
            setLastPrune = { lastPrune = it },
        )
    }

    @AfterTest
    fun tearDown() {
        database.close()
        dbFile.delete()
    }

    @Test
    fun `recentRuns groups by key oldest first`() = runBlocking {
        history.runStarted("w30", "A", 30)
        history.runStarted("w10", "A", 10)
        history.runStarted("w20", "A", 20)
        history.runStarted("b1", "B", 5)
        val runs = history.recentRuns().first()
        assertEquals(listOf(10L, 20L, 30L), runs.getValue("A").map { it.startedAtMillis })
        assertEquals(1, runs.getValue("B").size)
    }

    @Test
    fun `runFinished maps enum to stored result`() = runBlocking {
        history.runStarted("w1", "A", 10)
        history.runFinished("w1", WorkRunResult.Stopped, "bye", 20)
        val run = history.snapshot().getValue("A").single()
        assertEquals(WorkRunResult.Stopped, run.result)
        assertEquals(20L, run.endedAtMillis)
        assertEquals("bye", run.message)
    }

    @Test
    fun `reportFailure marks run failed`() = runBlocking {
        history.reportFailure("w1", "A", "boom", 10)
        history.runFinished("w1", WorkRunResult.Succeeded, null, 20)
        val run = history.snapshot().getValue("A").single()
        assertEquals(WorkRunResult.Failed, run.result)
        assertEquals("boom", run.message)
    }

    @Test
    fun `closeOpenRunsExcept closes runs not in the running set`() = runBlocking {
        history.runStarted("keep", "A", 10)
        history.runStarted("gone", "B", 10)
        history.closeOpenRunsExcept(setOf("keep"), 50)
        val runs = history.snapshot()
        assertNull(runs.getValue("A").single().result)
        val closed = runs.getValue("B").single()
        assertEquals(WorkRunResult.Stopped, closed.result)
        assertEquals("App closed during run", closed.message)
        assertEquals(50L, closed.endedAtMillis)
    }

    @Test
    fun `closeOpenRunsExcept with empty set closes all open runs`() = runBlocking {
        history.runStarted("a", "A", 10)
        history.runStarted("b", "B", 10)
        history.closeOpenRunsExcept(emptySet(), 50)
        val runs = history.snapshot()
        assertTrue(runs.values.flatten().all { it.result == WorkRunResult.Stopped && it.endedAtMillis == 50L })
    }

    @Test
    fun `closeOpenRunsForKeys closes only those keys and keeps failures`() = runBlocking {
        history.runStarted("a", "A", 10)
        history.reportFailure("b", "B", "boom", 10)
        history.runStarted("c", "C", 10)
        history.closeOpenRunsForKeys(setOf("A", "B"), 50)
        val runs = history.snapshot()
        assertEquals(WorkRunResult.Stopped, runs.getValue("A").single().result)
        assertEquals("App closed during run", runs.getValue("A").single().message)
        assertEquals(WorkRunResult.Failed, runs.getValue("B").single().result)
        assertEquals("boom", runs.getValue("B").single().message)
        assertEquals(50L, runs.getValue("B").single().endedAtMillis)
        assertNull(runs.getValue("C").single().endedAtMillis)
    }

    @Test
    fun `desktop launch closes in-app runs but not the scheduler sync`() = runBlocking {
        val sync = BackgroundWorkHandlerImpl.SyncId.value
        val inApp = listOf(
            BackgroundWorkHandlerImpl.BackupId,
            BackgroundWorkHandlerImpl.RestoreId,
            BackgroundWorkHandlerImpl.ManualSyncId,
        ).map { it.value }
        inApp.forEach { history.runStarted(it + "-1", it, 10) }
        history.runStarted(sync + "-1", sync, 10)

        history.closeInAppRunsOnLaunch(50)

        val runs = history.snapshot()
        inApp.forEach {
            val run = runs.getValue(it).single()
            assertEquals(WorkRunResult.Stopped, run.result)
            assertEquals(50L, run.endedAtMillis)
        }
        assertNull(runs.getValue(sync).single().endedAtMillis)
    }

    @Test
    fun `pruneIfDue runs once per 7 days`() = runBlocking {
        val now = 40 * day
        history.runStarted("old", "A", now - 31 * day)
        history.runFinished("old", WorkRunResult.Succeeded, null, now - 31 * day + 1)
        history.runStarted("recent", "A", now - 2 * day)
        history.runFinished("recent", WorkRunResult.Succeeded, null, now - 2 * day + 1)
        history.runStarted("stale-open", "B", now - 2 * day)

        assertTrue(history.pruneIfDue(now))
        assertEquals(now, lastPrune)
        val runs = history.snapshot()
        assertEquals(listOf(now - 2 * day), runs.getValue("A").map { it.startedAtMillis })
        val stale = runs.getValue("B").single()
        assertEquals(WorkRunResult.Stopped, stale.result)
        assertEquals("App closed during run", stale.message)

        assertFalse(history.pruneIfDue(now + day))
    }
}
