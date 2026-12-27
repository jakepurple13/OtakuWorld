package com.programmersbox.animeworldtv.data

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
    }

    @After
    fun tearDown() = test.close()

    private val cacheDir by lazy { File(test.cache, "app").apply { mkdirs() } }
    private val storage by lazy { TvStorage(test.files, cacheDir) }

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
        cached("journal", 10)
        cached("0a1b_c-d.0", 1_000)
        cached("0a1b_c-d.1", 4_000)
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
        assertEquals(setOf("journal", "extension.apk", "other.apk"), cacheDir.list()!!.toSet())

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
        assertEquals(setOf("journal", "other.apk"), cacheDir.list()!!.toSet())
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
        cached("0a1b.0", 1_000)
        // Nothing in it can be deleted then
        assertTrue(cacheDir.setWritable(false))
        try {
            show()
            page.waitFor("Images", "1 KB")
            page.ok()
            page.waitFor("Images", "couldn't be deleted")
            assertTrue(page.isShown("Images", "1 KB"))
        } finally {
            cacheDir.setWritable(true)
        }
    }
}
