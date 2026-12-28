package com.programmersbox.anime.shared

import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.kmpmodels.CHAPTER_GROUP
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.createTestHistoryDatabase
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

class ContinueWatchingLogTest {

    private val history = createTestHistoryDatabase()
    private val items = createTestItemDatabase()
    private val sources = SourceRepository()
    private val log = ContinueWatchingLog(
        historyDao = history.historyDao(),
        favoritesRepository = FavoritesRepository(items.itemDao(), SystemAlerter(), FakeAuthManager(), sources),
    )

    @AfterTest
    fun closeDatabases() {
        history.close()
        items.close()
    }

    /** An episode of a show with the episodes e0 to e4. */
    private fun playing(episode: String, show: String = "show", source: String = "hoshi"): NowPlaying {
        val service = FakeApiService(source)
        val episodes = (0..4).map { KmpChapterModel("Part $it", "e$it", "", show, service) }
        return NowPlaying(
            KmpInfoModel("Lantern Road", "", show, "cover", episodes.reversed(), emptyList(), emptyList(), service),
            episodes.first { it.url == episode },
        )
    }

    private fun row(episode: String, name: String, positionMs: Long, durationMs: Long) =
        ContinueWatching("show", "hoshi", "Lantern Road", "cover", episode, name, positionMs, durationMs, time = NOW)

    @Test
    fun before_90_percent_it_is_this_episode() = assertEquals(
        ContinueChange.Save(row("e2", "Part 2", positionMs = 890, durationMs = 1_000)),
        continueChange(playing("e2"), 890, 1_000, NOW),
    )

    @Test
    fun from_90_percent_it_is_the_start_of_the_next_episode() = assertEquals(
        ContinueChange.Save(row("e3", "Part 3", positionMs = 0, durationMs = 0)),
        continueChange(playing("e2"), 900, 1_000, NOW),
    )

    @Test
    fun from_90_percent_of_the_last_episode_the_show_is_gone() =
        assertEquals(ContinueChange.Remove("show"), continueChange(playing("e4"), 900, 1_000, NOW))

    @Test
    fun after_the_last_dubbed_episode_the_show_is_gone() {
        val playing = playing("e2")
        playing.show.chapters.forEach { it.extras[CHAPTER_GROUP] = if (it.url <= "e2") "dub" else "sub" }

        assertEquals(ContinueChange.Remove("show"), continueChange(playing, 900, 1_000, NOW))
    }

    @Test
    fun without_a_length_there_is_nothing_to_save() {
        assertNull(continueChange(playing("e2"), 500, -1, NOW))
        assertNull(continueChange(playing("e2"), 500, 0, NOW))
    }

    /** The shows that are left once everything before this call is written: the log keeps the order. */
    private fun savedShows(): List<String> = runBlocking {
        log.save(playing("e0", show = "marker"), 1, 1_000)
        withTimeout(10.seconds) {
            history.historyDao().getContinueWatching().first { rows -> rows.any { it.itemUrl == "marker" } }
        }.map { it.itemUrl } - "marker"
    }

    @Test
    fun an_episode_is_saved() {
        log.save(playing("e2"), 500, 1_000)

        assertEquals(listOf("show"), savedShows())
    }

    @Test
    fun an_incognito_source_saves_nothing() {
        sources.setSources(listOf(KmpSourceInformation(FakeApiService("secret"), "Secret", null, "com.secret")))
        runBlocking { items.itemDao().insertIncognitoSource(IncognitoSource("com.secret", "Secret", isIncognito = true)) }

        log.save(playing("e2", source = "secret"), 500, 1_000)

        assertEquals(emptyList(), savedShows())
    }

    @Test
    fun an_incognito_title_saves_nothing() {
        runBlocking { items.itemDao().insertIncognitoSource(IncognitoSource("show", "Lantern Road", isIncognito = true)) }

        log.save(playing("e2"), 500, 1_000)

        assertEquals(emptyList(), savedShows())
    }

    @Test
    fun a_removal_right_after_a_save_leaves_no_row() {
        log.save(playing("e4"), 500, 1_000)
        log.save(playing("e4"), 900, 1_000)

        assertEquals(emptyList(), savedShows())
    }

    private fun saveShows(log: ContinueWatchingLog, count: Int) = runBlocking {
        val dao = history.historyDao()
        // Rows from before there was a limit
        repeat(count - 1) { dao.saveContinueWatching(row("e1", "Part 1", 1, 1_000).copy(itemUrl = "show$it", time = it.toLong())) }
        log.save(playing("e2", show = "last"), 500, 1_000)
        withTimeout(10.seconds) {
            dao.getContinueWatching().first { rows -> rows.any { it.itemUrl == "last" } }
        }.map { it.itemUrl }
    }

    @Test
    fun keeps_fifty() {
        val limited = ContinueWatchingLog(
            history.historyDao(), FavoritesRepository(items.itemDao(), SystemAlerter(), FakeAuthManager(), sources), maxShows = 50,
        )

        assertEquals(listOf("last") + (49 downTo 1).map { "show$it" }, saveShows(limited, 51))
    }

    @Test
    fun without_a_limit_everything_stays() = assertEquals(60, saveShows(log, 60).size)

    private companion object {
        const val NOW = 5L
    }
}
