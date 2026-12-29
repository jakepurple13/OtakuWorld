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
import kotlin.test.assertTrue

class HistoryDaoTest {

    private lateinit var dbFile: File
    private lateinit var database: HistoryDatabase
    private lateinit var dao: HistoryDao

    private fun history(searchText: String, time: Long = 0L) = HistoryItem(
        time = time,
        searchText = searchText,
    )

    private fun recent(url: String, title: String = "Title", timestamp: Long = 0L) = RecentModel(
        title = title,
        description = "Description",
        url = url,
        imageUrl = "https://example.com/$url.jpg",
        source = "ExampleService",
        timestamp = timestamp,
    )

    private fun watching(itemUrl: String, episodeUrl: String = "$itemUrl/1", time: Long = 0L) = ContinueWatching(
        itemUrl = itemUrl,
        source = "ExampleService",
        title = "Title",
        imageUrl = "$itemUrl.jpg",
        episodeUrl = episodeUrl,
        episodeName = "Episode",
        positionMs = 1_000L,
        durationMs = 0L,
        time = time,
    )

    @BeforeTest
    fun setUp() {
        dbFile = File.createTempFile("history-dao-test", ".db").also { it.deleteOnExit() }
        database = Room.databaseBuilder<HistoryDatabase>(name = dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
        dao = database.historyDao()
    }

    @AfterTest
    fun tearDown() {
        database.close()
        dbFile.delete()
    }

    @Test fun `insertHistory then getAllHistory returns it`() = runTest {
        dao.insertHistory(history("one"))

        val all = dao.getAllHistory().first()

        assertEquals(1, all.size)
        assertEquals("one", all[0].searchText)
    }

    @Test fun `getAllHistory excludes soft-deleted rows`() = runTest {
        dao.insertHistory(history("one"))
        dao.insertHistory(history("two"))
        dao.softDeleteHistory("one", timestamp = 1_000L)

        val visible = dao.getAllHistory().first()

        assertEquals(1, visible.size)
        assertEquals("two", visible[0].searchText)
    }

    @Test fun `searchHistory matches with LIKE`() = runTest {
        dao.insertHistory(history("one piece"))
        dao.insertHistory(history("naruto"))

        val results = dao.searchHistory("%piece%").first()

        assertEquals(1, results.size)
        assertEquals("one piece", results[0].searchText)
    }

    @Test fun `insertRecentlyViewed then getRecentlyViewed returns it`() = runTest {
        dao.insertRecentlyViewed(recent("https://example.com/1"))

        val all = dao.getRecentlyViewed().first()

        assertEquals(1, all.size)
        assertEquals("https://example.com/1", all[0].url)
    }

    @Test fun `deleteRecent removes a row`() = runTest {
        val item = recent("https://example.com/1")
        dao.insertRecentlyViewed(item)

        dao.deleteRecent(item)

        assertTrue(dao.getRecentlyViewed().first().isEmpty())
    }

    @Test fun `deleteAllRecentHistory clears the table`() = runTest {
        dao.insertRecentlyViewed(recent("https://example.com/1"))
        dao.insertRecentlyViewed(recent("https://example.com/2"))

        dao.deleteAllRecentHistory()

        assertTrue(dao.getRecentlyViewed().first().isEmpty())
    }

    @Test fun `removeOldData keeps only the newest limit rows`() = runTest {
        (1..5).forEach { dao.insertRecentlyViewed(recent("https://example.com/$it", timestamp = it.toLong())) }

        dao.removeOldData(2)

        assertEquals(listOf("https://example.com/4", "https://example.com/5"), dao.getRecentlyViewed().first().map { it.url })
    }

    @Test fun `soft-deleted recents are hidden`() = runTest {
        dao.insertRecentlyViewed(recent("https://example.com/1"))
        dao.insertRecentlyViewed(recent("https://example.com/2"))

        dao.softDeleteRecentlyViewed("https://example.com/1", timestamp = 1_000L)

        assertEquals(listOf("https://example.com/2"), dao.getRecentlyViewed().first().map { it.url })
        assertEquals(1, dao.getAllRecentHistoryCount().first())
    }

    @Test fun `saveContinueWatching keeps one row per show`() = runTest {
        dao.saveContinueWatching(watching("show", episodeUrl = "show/1"))
        dao.saveContinueWatching(watching("show", episodeUrl = "show/2"))

        assertEquals(listOf("show/2"), dao.getContinueWatching().first().map { it.episodeUrl })
    }

    @Test fun `getContinueWatching returns the newest first`() = runTest {
        listOf(1L, 3L, 2L).forEach { dao.saveContinueWatching(watching("show$it", time = it)) }

        assertEquals(listOf(3L, 2L, 1L), dao.getContinueWatching().first().map { it.time })
    }

    @Test fun `getNewestContinueWatching returns the newest rows first`() = runTest {
        (1L..4L).forEach { dao.saveContinueWatching(watching("show$it", time = it)) }

        assertEquals(listOf("show4", "show3"), dao.getNewestContinueWatching(2).map { it.itemUrl })
    }

    @Test fun `getContinueWatchingTime is null for a title without a row`() = runTest {
        dao.saveContinueWatching(watching("show", time = 7L))

        assertEquals(7L, dao.getContinueWatchingTime("show"))
        assertEquals(null, dao.getContinueWatchingTime("other"))
    }

    @Test fun `saveNewestContinueWatching removes the oldest by time, in any order`() = runTest {
        listOf(5L, 1L, 4L, 2L, 3L).forEach { dao.saveNewestContinueWatching(watching("show$it", time = it), limit = 3) }

        assertEquals(listOf("show5", "show4", "show3"), dao.getContinueWatching().first().map { it.itemUrl })
    }

    @Test fun `saveNewestContinueWatching keeps the row it wrote among equal times`() = runTest {
        // Whatever order the rows are found in
        listOf("b", "c", "a", "d").forEach { url ->
            dao.saveNewestContinueWatching(watching(url, time = 1L), limit = 2)

            assertTrue(url in dao.getContinueWatching().first().map { it.itemUrl }, url)
        }
        assertEquals(2, dao.getContinueWatching().first().size)
    }

    @Test fun `saveNewestContinueWatching touches no other table`() = runTest {
        dao.insertRecentlyViewed(recent("show1"))
        dao.saveNewestContinueWatching(watching("show1", time = 1L), limit = 1)
        dao.saveNewestContinueWatching(watching("show2", time = 2L), limit = 1)

        assertEquals(listOf("show2"), dao.getContinueWatching().first().map { it.itemUrl })
        assertEquals(listOf("show1"), dao.getRecentlyViewed().first().map { it.url })
    }
}
