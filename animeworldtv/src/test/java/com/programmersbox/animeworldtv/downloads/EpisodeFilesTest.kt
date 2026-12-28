package com.programmersbox.animeworldtv.downloads

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Looper
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.anime.shared.downloads.QueuedDownloadState
import com.programmersbox.anime.shared.downloads.sanitizeFileName
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.PlaybackSession
import com.programmersbox.anime.shared.videoplayer.watchTarget
import com.programmersbox.animeworldtv.player.idleReadMarker
import com.programmersbox.animeworldtv.player.testContinueWatchingLog
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class EpisodeFilesTest {

    private val drives = TestDrives()
    private val context = drives.context
    private val queue = MutableStateFlow(emptyList<QueuedDownload>())
    private val files = EpisodeFiles(context) { queue }
    private val scope = CoroutineScope(Dispatchers.Default + Job())
    private val positions = context.getSharedPreferences("videos", Context.MODE_PRIVATE)

    @After
    fun tearDown() {
        scope.cancel()
        drives.delete()
    }

    private fun saved(): List<SavedEpisode> = runBlocking { files.observe().first() }
    private fun delete(vararg episodes: SavedEpisode) = runBlocking { files.delete(episodes.toList()) }
    private fun saved(name: String) = saved().single { it.file.name == name }

    private fun sidecar(video: File, number: String = "1") = DownloadSidecar(
        chapterUrl = "https://hoshi.example/lantern/$number",
        chapterName = "Part $number",
        itemUrl = "https://hoshi.example/lantern",
        source = "hoshi",
    ).also { DownloadSidecars.write(DownloadSidecars.videoFile(video), it) }

    @Test
    fun drives() {
        assertEquals(
            listOf(
                DownloadDrive("", "This TV", File(drives.own, "Episodes"), 6_800_000_000 / 4096 * 4096, 8_000_000_000),
                DownloadDrive(TestDrives.USB, "SanDisk USB drive", File(drives.usb, "Episodes"), 6_800_000_000 / 4096 * 4096, 8_000_000_000),
            ),
            files.drives(),
        )

        drives.setState(drives.usb, Environment.MEDIA_UNMOUNTED)
        assertEquals(listOf(""), files.drives().map { it.id })

        // The USB drive doesn't become the TV's own storage
        drives.setState(drives.usb, Environment.MEDIA_MOUNTED)
        drives.setState(drives.own, Environment.MEDIA_UNMOUNTED)
        assertEquals(listOf(TestDrives.USB), files.drives().map { it.id })
    }

    @Test
    fun saved_episodes() {
        val first = drives.write("Lantern Road - Episode 1.mp4", text = "video").apply { setLastModified(1_000_000) }
        val sidecar = sidecar(first)
        drives.write("Lantern Road - Episode 1.0.English.vtt")
        drives.write("Lantern Road - Episode 1.subtitles.json")
        drives.write("Lantern Road - Episode 2.ts.part")
        val second = drives.write("Tea House.mkv", drives.usb).apply { setLastModified(2_000_000) }

        assertEquals(
            listOf(
                SavedEpisode(second, "Tea House", null, null, 1, 2_000_000, TestDrives.USB),
                SavedEpisode(first, "Lantern Road", "Episode 1", sidecar, 5, 1_000_000, ""),
            ),
            saved(),
        )
    }

    @Test
    fun odd_names_play() {
        listOf("Show #1 100% - Episode 5?", "ランタンの道 - 第5話", "Tea + Cake & Co - 50%25").forEach { title ->
            val base = sanitizeFileName(title)
            val video = drives.write("$base.mp4")
            val sidecar = sidecar(video)
            drives.write("$base.0.English.vtt")
            drives.write("$base.subtitles.json", text = """[{"file":"$base.0.English.vtt","lang":"en","label":"English"}]""")

            val screen = saved(video.name).toVideoScreen()
            val session = PlaybackSession(
                screen, context, null, InMemorySubtitleSettingsRepository(), idleReadMarker(context), scope, null as NowPlaying?,
                testContinueWatchingLog(context),
            )

            assertEquals(base, screen.showName)
            assertEquals(video, session.localFile)
            assertEquals(listOf("English"), session.subtitles.map { it.lang })
            assertEquals(sidecar, screen.watchTarget(session.localFile))
        }
    }

    private fun SavedEpisode.setPosition() = positions.edit().putLong(toVideoScreen().showPath, 90_000).commit()

    @Test
    fun deleting_removes_everything() {
        val video = drives.write("Lantern - Episode 12.mp4")
        sidecar(video)
        drives.write("Lantern - Episode 12.0.English.vtt")
        drives.write("Lantern - Episode 12.1.Español.ass")
        drives.write("Lantern - Episode 12.subtitles.json")
        val neighbor = drives.write("Lantern - Episode 12.5.mp4")
        sidecar(neighbor)
        drives.write("Lantern - Episode 12.5.0.English.vtt")
        drives.write("Lantern - Episode 12.5.subtitles.json")
        drives.write("Lantern - Episode 120.mp4")
        drives.write("Lantern - Episode 12 (2).mp4")
        drives.write("Lantern - Episode 12.mp4", drives.usb)
        val all = drives.names()
        saved().forEach { it.setPosition() }

        delete(saved().single { it.file == video })

        val removed = listOf("mp4", "otaku.json", "0.English.vtt", "1.Español.ass", "subtitles.json").map { "Lantern - Episode 12.$it" }
        assertEquals(all - removed.toSet(), drives.names())
        assertEquals(setOf("Lantern - Episode 12.mp4"), drives.names(drives.usb))
        assertEquals(saved().map { it.toVideoScreen().showPath }.toSet(), positions.all.keys)
    }

    @Test
    fun deleting_never_follows_what_a_file_says() {
        val video = drives.write("Lantern - Episode 1.mp4")
        val other = drives.write("Lantern - Episode 2.mp4")
        val outside = File(drives.own, "keep.txt").apply { writeText("x") }
        val names = listOf(other.name, "../keep.txt", outside.path, "..", "").joinToString(",") { """{"file":"$it","lang":"en","label":"en"}""" }
        drives.write("Lantern - Episode 1.subtitles.json", text = "[$names]")

        delete(saved(video.name))

        assertEquals(setOf(other.name), drives.names())
        assertTrue(outside.exists())
    }

    @Test
    fun deleting_never_leaves_the_folders_of_the_app() {
        val inside = drives.write("Lantern - Episode 1.mp4")
        val outside = File(drives.own, "Lantern - Episode 1.mp4").apply { writeText("x") }
        val nested = File(drives.own, "Episodes/more.mp4").apply { mkdirs() }
        val episode = saved(inside.name)
        val wrong = listOf(
            outside,
            File(drives.own, "Episodes/../Lantern - Episode 1.mp4"),
            File(drives.own, "Episodes/.."),
            File(drives.own, "Episodes"),
            nested,
        )

        delete(*wrong.map { episode.copy(file = it) }.toTypedArray())

        assertTrue(inside.exists() && outside.exists() && nested.exists())
    }

    @Test
    fun a_drive_that_disappears() {
        drives.write("Lantern - Episode 1.mp4")
        drives.write("Lantern - Episode 2.mp4", drives.usb)
        val gone = saved("Lantern - Episode 2.mp4")
        gone.setPosition()

        drives.pullOutUsb()

        assertEquals(listOf("Lantern - Episode 1.mp4"), saved().map { it.file.name })
        delete(gone)
        // The file may still be on it, so nothing was deleted
        assertEquals(setOf(gone.toVideoScreen().showPath), positions.all.keys)
    }

    @Test
    fun a_drive_that_is_pulled_out_during_a_delete() {
        drives.write("Lantern - Episode 2.mp4", drives.usb)
        val episode = saved().single()
        episode.setPosition()
        // Read after the drives and before the files
        val files = EpisodeFiles(context) {
            flow {
                drives.pullOutUsb()
                emit(emptyList())
            }
        }

        val left = runBlocking { files.delete(listOf(episode)) }

        assertEquals(setOf(episode.toVideoScreen().showPath), positions.all.keys)
        assertEquals(listOf(episode), left)
    }

    @Test
    fun it_says_what_was_not_deleted() {
        val folder = drives.write("Lantern - Episode 1.mp4").parentFile!!
        val locked = saved().single()
        locked.setPosition()
        drives.write("Lantern - Episode 2.mp4", drives.usb)
        drives.write("Tea - Episode 1.mp4", drives.usb)
        queue.value = listOf(queued("Tea - Episode 1", QueuedDownloadState.Running, drives.usb))
        val episodes = saved()
        folder.setWritable(false)

        val left = runBlocking { files.delete(episodes) }
        folder.setWritable(true)

        assertEquals(setOf("Lantern - Episode 1.mp4", "Tea - Episode 1.mp4"), left.map { it.file.name }.toSet())
        assertEquals(setOf(locked.toVideoScreen().showPath), positions.all.keys)
    }

    @Test
    fun an_episode_that_is_gone_leaves_nothing_behind() {
        val video = drives.write("Lantern - Episode 1.mp4")
        sidecar(video)
        val episode = saved().single()
        episode.setPosition()
        video.delete()

        delete(episode)

        assertEquals(emptySet<String>(), drives.names())
        assertEquals(emptySet<String>(), positions.all.keys)
    }

    private fun queued(title: String, state: QueuedDownloadState, folder: File = drives.own) =
        QueuedDownload("$folder/Episodes/$title", title, state)

    @Test
    fun a_download_that_is_not_over_cannot_be_deleted() {
        listOf(
            // Two characters that files can't have, in the title only
            "Show 1 - Episode 5.mp4", "Show 1 - Episode 5 (2).mp4", "Show 1 - Episode 50.mp4", "Tea - Episode 1.mp4", "Jam - Episode 1.mp4",
        ).forEach { drives.write(it) }
        drives.write("Show 1 - Episode 5.mp4", drives.usb)
        queue.value = listOf(
            queued("Show: 1 - Episode 5?", QueuedDownloadState.Running),
            queued("Tea - Episode 1", QueuedDownloadState.Waiting),
            queued("Jam - Episode 1", QueuedDownloadState.Failed),
        )
        val episodes = saved()
        assertEquals(
            setOf("Show 1 - Episode 5.mp4", "Show 1 - Episode 5 (2).mp4", "Tea - Episode 1.mp4"),
            episodes.filter { it.downloading }.map { it.file.name }.toSet(),
        )
        assertEquals(setOf(""), episodes.filter { it.downloading }.map { it.driveId }.toSet())

        // Whatever the caller knew
        delete(*episodes.map { it.copy(downloading = false) }.toTypedArray())

        assertEquals(setOf("Show 1 - Episode 5.mp4", "Show 1 - Episode 5 (2).mp4", "Tea - Episode 1.mp4"), drives.names())
        assertEquals(emptySet<String>(), drives.names(drives.usb))
        queue.value = emptyList()
        delete(*episodes.toTypedArray())
        assertEquals(emptySet<String>(), drives.names())
    }

    /** The worker deletes what it wrote a moment after its row is gone. */
    @Test
    fun a_cancelled_download_leaves_no_row() {
        val seen = LinkedBlockingQueue<List<String>>()
        val video = drives.write("Tea - Episode 1.mp4")
        queue.value = listOf(queued("Tea - Episode 1", QueuedDownloadState.Running))
        scope.launch { files.observe().collect { list -> seen.add(list.map { "${it.file.name} ${it.downloading}" }) } }
        assertEquals(listOf("Tea - Episode 1.mp4 true"), seen.poll(5, TimeUnit.SECONDS))
        queue.value = emptyList()
        assertEquals(listOf("Tea - Episode 1.mp4 false"), seen.poll(5, TimeUnit.SECONDS))

        video.delete()

        assertEquals(emptyList<String>(), seen.poll(5, TimeUnit.SECONDS))
    }

    @Test
    fun changes_are_seen() {
        val seen = LinkedBlockingQueue<List<String>>()
        scope.launch { files.observe().collect { list -> seen.add(list.map { it.file.name }) } }
        fun next(): List<String>? {
            shadowOf(Looper.getMainLooper()).idle()
            return seen.poll(5, TimeUnit.SECONDS)
        }
        assertEquals(emptyList<String>(), next())

        drives.write("a.mp4", drives.usb)
        files.refresh()
        assertEquals(listOf("a.mp4"), next())

        drives.setState(drives.usb, Environment.MEDIA_EJECTING)
        context.sendBroadcast(Intent(Intent.ACTION_MEDIA_EJECT, Uri.fromFile(drives.usb)))
        assertEquals(emptyList<String>(), next())

        drives.setState(drives.usb, Environment.MEDIA_MOUNTED)
        context.sendBroadcast(Intent(Intent.ACTION_MEDIA_MOUNTED, Uri.fromFile(drives.usb)))
        assertEquals(listOf("a.mp4"), next())

        val part = drives.write("b.mp4.part").apply { setLastModified(1) }
        queue.value = listOf(QueuedDownload("b", "b", QueuedDownloadState.Running, progress = .5f))
        part.renameTo(File(part.parentFile, "b.mp4"))
        queue.value = emptyList()
        assertEquals(listOf("a.mp4", "b.mp4"), next())
        assertNull(seen.poll())
    }
}
