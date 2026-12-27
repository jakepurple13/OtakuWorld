package com.programmersbox.animeworldtv.downloads

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.anime.shared.downloads.QueuedDownloadState
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.testFavorites
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class DownloadsViewModelTest {

    private val drives = TestDrives()
    private val queue = MutableStateFlow(emptyList<QueuedDownload>())
    private val watched = MutableStateFlow(emptyList<ChapterWatched>())
    private val history = listOf(RecentModel("Lantern Road?", "", SHOW, "https://hoshi.example/cover.jpg", "hoshi", timestamp = 1))
    private val viewModel by lazy {
        DownloadsViewModel(
            files = EpisodeFiles(drives.context) { queue },
            queue = DownloadQueueSource(drives.context),
            settings = DataStoreHandling(),
            favoritesRepository = testFavorites(drives.context, watched),
            historyDao = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(HistoryDao::class.java)) { _, method, _ ->
                if (method.name == "getRecentlyViewed") flowOf(history) else error(method.name)
            } as HistoryDao,
            sourceRepository = SourceRepository(),
            notifier = DefaultInAppNotifier(),
        )
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        otakuDataStore = TestPreferences()
    }

    @After
    fun tearDown() {
        runBlocking { viewModel.viewModelScope.coroutineContext.job.cancelAndJoin() }
        Dispatchers.resetMain()
        drives.delete()
    }

    private fun save(part: Int) = drives.write("Lantern Road - Part $part.mp4").also {
        DownloadSidecars.write(DownloadSidecars.videoFile(it), DownloadSidecar(1, "$SHOW/$part", "Part $part", SHOW, "hoshi"))
    }

    private fun waitFor(condition: (DownloadsUi) -> Boolean) =
        runBlocking { withTimeout(5_000) { viewModel.ui.filterNotNull().first(condition) } }

    @Test
    fun watched_comes_from_the_database() {
        save(1)
        save(2)
        watched.value = listOf(ChapterWatched("$SHOW/2", "Part 2", SHOW))

        val saved = waitFor { ui -> ui.saved.any { it.watched } }.saved

        assertEquals(mapOf("$SHOW/1" to false, "$SHOW/2" to true), saved.associate { it.episode.sidecar?.chapterUrl to it.watched })
    }

    @Test
    fun the_show_comes_from_the_history() {
        save(1)
        drives.write("Tea House.mkv")

        val saved = waitFor { it.saved.size == 2 }.saved.associate { it.title to it.imageUrl }

        assertEquals(mapOf("Lantern Road?" to "https://hoshi.example/cover.jpg", "Tea House" to ""), saved)
    }

    @Test
    fun progress_changes_nothing_else() {
        val row = QueuedDownload("k", "Lantern Road - Part 1", QueuedDownloadState.Running, .1f)
        queue.value = listOf(row)
        val before = waitFor { it.queue.isNotEmpty() }

        queue.value = listOf(row.copy(progress = .7f))

        runBlocking { withTimeout(5_000) { viewModel.progress.first { it["k"]?.progress == .7f } } }
        assertSame(before, viewModel.ui.value)
        queue.value = emptyList()
        assertTrue(waitFor { it.queue.isEmpty() }.saved.isEmpty())
    }

    private companion object {
        const val SHOW = "https://hoshi.example/lantern"
    }
}
