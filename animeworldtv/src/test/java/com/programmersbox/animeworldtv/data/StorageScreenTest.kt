package com.programmersbox.animeworldtv.data

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.bumptech.glide.Glide
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.anime.shared.downloads.QueuedDownloadState
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.datastore.otakuDataStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class StorageScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val test by lazy { TestBackups() }
    private val page by lazy { DataPage(compose) }

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
        // There is one for all tests, with the folder of the first one
        Glide.tearDown()
    }

    @After
    fun tearDown() = test.close()

    private val cacheDir by lazy { File(test.cache, "app").apply { mkdirs() } }
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The real one of the image loader. */
    private val imageFolder by lazy { Glide.getPhotoCacheDir(context)!! }
    private var canClearImages = true
    private fun image(size: Int) = File(imageFolder, "${"0a".repeat(32)}.0").apply { writeText("x".repeat(size)) }
    private val storage by lazy { TvStorage(test.files, cacheDir, imageFolder) { if (canClearImages) Glide.get(context).clearDiskCache() } }

    private fun episode(name: String, size: Int = 3_000) = test.drives.write("$name.mp4", text = "x".repeat(size))
    private fun cached(name: String, size: Int, age: Long = 0) = File(cacheDir, name).apply {
        writeText("x".repeat(size))
        setLastModified(System.currentTimeMillis() - age)
    }

    private fun show() {
        page.show { StorageScreen(storage) }
        page.waitForFocus("Images")
    }

    private fun answerYes() {
        page.waitForFocus("Cancel")
        compose.press(Key.DirectionDown)
        page.ok()
    }

    @Test
    fun free_up_space() {
        val hour = 60 * 60 * 1_000L
        File(imageFolder, "journal").writeText("x".repeat(3_000))
        image(5_000)
        cached("extension.apk", 7_000, age = 2 * hour)
        // It may be installed right now
        cached("other.apk", 9_000)
        episode("Lantern Road - Part 1")
        episode("Lantern Road - Part 2")
        test.drives.write("Lantern Road - Part 1.0.English.vtt", text = "x".repeat(2_000))
        test.drives.write("Tea House - Part 1.0.English.vtt", text = "x".repeat(1_000)).setLastModified(System.currentTimeMillis() - 2 * hour)
        show()
        page.waitFor("Images", "5 KB")
        page.waitFor("Downloaded episodes", "6 KB")
        page.waitFor("Subtitles", "2 KB")
        page.waitFor("Leftovers", "8 KB")

        // Images come again by themselves, so it doesn't ask
        page.ok()
        page.waitFor("Images", "Nothing")
        assertEquals(emptyList<String>(), imageFolder.list().orEmpty().filter { it.endsWith(".0") })
        assertEquals(setOf("extension.apk", "other.apk"), cacheDir.list()!!.toSet())

        page.goTo("Downloaded episodes")
        page.ok()
        page.waitFor("Delete 2 episodes?")
        page.waitFor("6 KB will be free")
        page.waitForFocus("Cancel")
        page.ok()
        assertEquals(2, test.drives.names().count { it.endsWith(".mp4") })
        page.waitForFocus("Downloaded episodes")
        page.goTo("Subtitles")
        page.ok()
        answerYes()
        page.waitFor("Subtitles", "Nothing")
        page.waitFor("Downloaded episodes", "6 KB")
        page.goTo("Leftovers")
        page.ok()
        page.waitFor("Leftovers", "Nothing")
        assertEquals(setOf("other.apk"), cacheDir.list()!!.toSet())
        assertEquals(setOf("Lantern Road - Part 1.mp4", "Lantern Road - Part 2.mp4"), test.drives.names())
        page.goTo("Downloaded episodes", Key.DirectionUp)
        page.ok()
        answerYes()
        page.waitFor("Downloaded episodes", "Nothing")
        assertEquals(emptySet<String>(), test.drives.names())
    }

    @Test
    fun a_running_download_is_left_alone() {
        episode("Lantern Road - Part 1")
        episode("Lantern Road - Part 2")
        val old = System.currentTimeMillis() - 2 * 60 * 60 * 1_000L
        listOf("Lantern Road - Part 2.0.English.vtt", "Lantern Road - Part 3.0.English.vtt").forEach { test.drives.write(it).setLastModified(old) }
        test.queue.value = listOf("Lantern Road - Part 2", "Lantern Road - Part 3").map {
            QueuedDownload(
                key = "${File(test.drives.own, "Episodes")}/$it",
                title = it,
                state = QueuedDownloadState.Running,
                progress = .5f,
                error = null,
            )
        }
        show()
        page.waitFor("Downloaded episodes", "3 KB")
        page.waitFor("Subtitles", "Nothing")
        page.waitFor("Leftovers", "Nothing")
        page.goTo("Downloaded episodes")
        page.ok()
        page.waitFor("Delete 1 episode?")
        page.waitFor("3 KB will be free")
        answerYes()
        page.waitFor("Downloaded episodes", "Nothing")
        assertEquals(
            setOf("Lantern Road - Part 2.mp4", "Lantern Road - Part 2.0.English.vtt", "Lantern Road - Part 3.0.English.vtt"),
            test.drives.names(),
        )
    }

    @Test
    fun what_cannot_be_deleted_is_said() {
        image(1_000)
        // The loader only writes to the log that it couldn't
        canClearImages = false
        show()
        page.waitFor("Images", "1 KB")
        page.ok()
        page.waitFor("Images", "couldn't be deleted")
        assertTrue(page.isShown("Images", "1 KB"))
    }

    @Test
    fun the_files_of_the_user_are_no_leftovers() {
        val old = System.currentTimeMillis() - 2 * 60 * 60 * 1_000L
        val kept = listOf(
            "Holiday.avi", "Holiday.0.English.vtt", "Holiday.otaku.json", "poster.jpg", "Episode 1.mp4", "Episode 1.srt", "Movie.srt",
            "notes.json", "Show 1.5.mkv", "Show 1.5.0.English.vtt", "archive.zip.part",
        )
        val left = listOf(
            "Gone.0.English.vtt", "Gone.subtitles.json", "Gone.otaku.json", "Gone.mp4.part", "Gone 2.5.12.Español (LA).ass", "Alone.1.a.srt", "Alone.2.b.SSA",
        )
        (kept + left).forEach { test.drives.write(it).setLastModified(old) }
        show()
        page.waitFor("Leftovers", "${left.size} B")
        page.goTo("Leftovers")
        page.ok()
        page.waitFor("Leftovers", "Nothing")
        assertEquals(kept.toSet(), test.drives.names())
    }

    @Test
    fun only_subtitles_that_exist_are_counted() {
        episode("Lantern Road - Part 1")
        test.drives.write("Lantern Road - Part 1.0.English.vtt", text = "x".repeat(2_000))
        // The list of them is no subtitle, but it goes too
        test.drives.write("Lantern Road - Part 1.subtitles.json", text = "x".repeat(4_000))
        show()
        page.waitFor("Subtitles", "2 KB")
        page.goTo("Subtitles")
        page.ok()
        page.waitFor("Delete 1 subtitle file?")
        page.waitFor("2 KB will be free")
        answerYes()
        page.waitFor("Subtitles", "Nothing")
        assertEquals(setOf("Lantern Road - Part 1.mp4"), test.drives.names())
    }

    @Test
    fun what_backups_left_behind() {
        val old = System.currentTimeMillis() - 2 * 60 * 60 * 1_000L
        val folder = test.folder().apply { mkdirs() }
        File(folder, "a.zip.part").apply { writeText("x".repeat(1_000)) }.setLastModified(old)
        File(folder, "b.zip.part").writeText("x".repeat(1_000))
        File(folder, "c.zip").apply { writeText("x".repeat(1_000)) }.setLastModified(old)
        listOf("restore/checked.zip", "backups/made").forEach { name ->
            File(cacheDir, name).apply { parentFile!!.mkdirs() }.apply { writeText("x".repeat(1_000)) }.setLastModified(old)
        }
        show()
        page.waitFor("Leftovers", "3 KB")
        page.goTo("Leftovers")
        page.ok()
        page.waitFor("Leftovers", "Nothing")
        assertEquals(setOf("b.zip.part", "c.zip"), test.names())
    }
}
