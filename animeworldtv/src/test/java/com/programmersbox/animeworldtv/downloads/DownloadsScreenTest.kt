package com.programmersbox.animeworldtv.downloads

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.downloads.DownloadFailure
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.downloads.EpisodeDownloadRequest
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.anime.shared.downloads.QueuedDownloadState
import com.programmersbox.anime.shared.downloads.enqueueEpisodeDownload
import com.programmersbox.anime.shared.downloads.episodeDownloadsDir
import com.programmersbox.anime.shared.downloads.requestFileFor
import com.programmersbox.anime.shared.downloads.writeFailure
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.library.LibraryFixture
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class DownloadsScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val drives = TestDrives()
    private val library by lazy { LibraryFixture(compose).apply { storage = drives.context } }

    @After
    fun tearDown() {
        drives.delete()
    }

    private fun ok() = compose.press(Key.DirectionCenter)
    private fun control(text: String) = library.control(text)
    private fun assertFocused(text: String) = library.assertFocused(text)

    /** Several rows can have the same episode's name, so a row is found by its show. */
    private fun waitFor(text: String) = library.waitFor(hasText(text))
    private fun waitForNo(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty()
    }

    private fun waitUntil(condition: () -> Boolean) {
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun goDownTo(text: String) {
        repeat(40) {
            if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()) return
            compose.press(Key.DirectionDown)
        }
        assertFocused(text)
    }

    /** Saves part 1 of [show]. The one with the highest [at] is the newest. */
    private fun save(show: String, at: Long, mb: Int = 400, drive: File = drives.own, sidecar: Boolean = true): File {
        val file = drives.write("$show - Part 1.mp4", drive)
        RandomAccessFile(file, "rw").use { it.setLength(mb * 1_000_000L) }
        file.setLastModified(at * 1_000_000)
        if (sidecar) {
            val url = "https://hoshi.example/$show"
            DownloadSidecars.write(DownloadSidecars.videoFile(file), DownloadSidecar(1, "$url/1", "Part 1", url, "hoshi"))
        }
        return file
    }

    private fun markWatched(vararg shows: String) {
        library.chaptersWatched.value = shows.map { ChapterWatched("https://hoshi.example/$it/1", "Part 1", "https://hoshi.example/$it") }
    }

    private fun download(
        show: String,
        state: QueuedDownloadState = QueuedDownloadState.Running,
        progress: Float? = 0f,
        error: String? = null,
    ) = "$show - Part 1".let { QueuedDownload("${drives.own}/Episodes/$it", it, state, progress, error = error) }

    private fun show(waitFor: String) {
        library.install(library.hoshi)
        library.show(TvDestination.Downloads)
        waitFor(waitFor)
        compose.waitForIdle()
    }

    private fun pullOutUsb() {
        drives.setState(drives.usb, Environment.MEDIA_REMOVED)
        drives.context.sendBroadcast(Intent(Intent.ACTION_MEDIA_REMOVED, Uri.fromFile(drives.usb)))
    }

    private fun plugInUsb() {
        drives.setState(drives.usb, Environment.MEDIA_MOUNTED)
        drives.context.sendBroadcast(Intent(Intent.ACTION_MEDIA_MOUNTED, Uri.fromFile(drives.usb)))
    }

    /** Opens "Free up space" from a saved episode. */
    private fun openFreeUpSpace() {
        repeat(10) {
            if (compose.onAllNodes(isFocused() and hasText("Free up space")).fetchSemanticsNodes().isNotEmpty()) return@repeat
            if (compose.onAllNodes(isFocused() and SemanticsMatcher("is a button above") {
                    it.config.getOrNull(SemanticsProperties.Text)?.first()?.text?.startsWith("Save to") == true
                }).fetchSemanticsNodes().isNotEmpty()
            ) compose.press(Key.DirectionRight) else compose.press(Key.DirectionUp)
        }
        assertFocused("Free up space")
        ok()
        // A second press of the same OK must not delete anything
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
    }

    @Test
    fun the_page() {
        drives.setSpace(drives.own, freeBytes = 6_800_100_000)
        save("Ember", at = 1)
        library.favorites.value = listOf(library.favorite("Ember"))
        library.downloads.value = listOf(download("Harbor", progress = .5f))
        show("Ember")

        compose.onNodeWithText("6.8 GB free of 8 GB on this TV").assertExists()
        val used = SemanticsMatcher("shows how full it is") {
            it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current?.let { used -> used in .14f..<.16f } == true
        }
        compose.onNode(used).assertExists()
        compose.onNodeWithText("Deleting the app also deletes these episodes.").assertExists()
        assertTrue(control("Harbor").getBoundsInRoot().right <= control("Ember").getBoundsInRoot().left)
        control("Ember").assert(hasText("400 MB, Part 1"))
        assertFocused("Ember")
        assertEquals(emptyList<String>(), library.played)
    }

    @Test
    fun queue_rows() {
        val states = listOf(
            QueuedDownload("${drives.own}/Episodes/a", "Ember - Part 1", QueuedDownloadState.Running, .45f, 180_000_000, 400_000_000),
            download("Harbor", QueuedDownloadState.Waiting),
            download("Lantern", QueuedDownloadState.Failed, error = "Not enough space"),
        )
        library.downloads.value = states
        show("Ember")

        assertFocused("Ember")
        control("Ember").assert(hasText("45% · 180 of 400 MB")).assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(.45f, 0f..1f)))
        control("Harbor").assert(hasText("Waiting"))
        control("Lantern").assert(hasText("Failed: Not enough space"))
        // Only its text changes
        library.downloads.value = listOf(states[0].copy(progress = .5f, bytesDownloaded = 200_000_000)) + states.drop(1)
        waitUntil { compose.onAllNodes(hasText("50% · 200 of 400 MB")).fetchSemanticsNodes().isNotEmpty() }

        ok()
        assertFocused("Cancel download")
        control("Retry").assertDoesNotExist()
        // It fails while the panel is open
        library.downloads.value = listOf(states[1], states[0].copy(state = QueuedDownloadState.Failed, error = "HTTP 503"), states[2])
        waitFor("Retry")
        assertFocused("Retry")
        control("Remove").assertExists()
        control("Cancel download").assertDoesNotExist()
        compose.pressBack()
        assertFocused("Ember")
    }

    private fun enqueue(show: String) = enqueueEpisodeDownload(
        drives.context,
        EpisodeDownloadRequest(
            "https://videos.example/$show.mp4", emptyMap(), null, null, emptyList(), "$show - Part 1", "${drives.own}/Episodes/",
        ),
    )

    /** Opens what can be done with the focused download. */
    private fun openQueueRow() {
        ok()
        // A second press of the same OK must not cancel anything
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
    }

    @Test
    fun cancel_retry_and_remove() {
        val context = drives.context
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        library.downloadQueue = DownloadQueueSource(context)
        val folder = "${drives.own}/Episodes/"
        listOf("Ember", "Harbor", "Lantern").forEach(::enqueue)
        val requests = episodeDownloadsDir(context)
        fun fail(show: String, at: Long) {
            val key = "$folder$show - Part 1"
            WorkManager.getInstance(context).cancelUniqueWork(key).result.get()
            writeFailure(requestFileFor(requests, key), DownloadFailure(key, "$show - Part 1", "HTTP 503", at))
        }
        fail("Harbor", 2)
        fail("Lantern", 1)
        show("Ember")
        assertFocused("Ember")

        openQueueRow()
        assertFocused("Cancel download")
        ok()
        waitForNo("Ember")
        library.waitForFocus("Harbor")

        openQueueRow()
        assertFocused("Retry")
        ok()
        waitUntil { compose.onAllNodes(hasText("Harbor") and hasText("Waiting")).fetchSemanticsNodes().isNotEmpty() }
        assertFocused("Harbor")

        compose.press(Key.DirectionDown)
        assertFocused("Lantern")
        openQueueRow()
        goDownTo("Remove")
        ok()
        waitForNo("Lantern")
        library.waitForFocus("Harbor")
        waitUntil { requests.list().orEmpty().size == 1 }
    }

    @Test
    fun a_saved_episode_plays() {
        val file = save("Ember", at = 1)
        show("Ember")
        ok()
        compose.waitForIdle()
        assertEquals(Uri.fromFile(file).toString(), (library.navigation.backStack.last() as VideoScreen).showPath)
        compose.pressBack()
        assertFocused("Ember")

        compose.hold(Key.DirectionCenter)
        assertFocused("Play")
        compose.press(Key.DirectionDown)
        assertFocused("Details")
        ok()
        waitUntil { library.opened == listOf("Ember from Hoshi Stream") }
        // On this episode
        library.waitForFocus("Part 1")
        compose.pressBack()
        assertFocused("Ember")

        compose.hold(Key.DirectionCenter)
        goDownTo("Delete")
        ok()
        assertFocused("Cancel")
        ok()
        assertFocused("Ember")
        assertTrue(file.exists())
        assertEquals(emptyList<String>(), library.played)
    }

    @Test
    fun deleting_the_last_one() {
        val file = save("Ember", at = 1)
        show("Ember")
        compose.hold(Key.DirectionCenter)
        goDownTo("Delete")
        ok()
        compose.press(Key.DirectionDown)
        assertFocused("Delete")
        ok()
        library.waitForFocus("Open Library")
        assertFalse(file.exists())
    }

    private fun waitForBanner(title: String) {
        waitUntil { library.notifier.banners.value.any { it.title == title } }
        library.notifier.dismissAll()
    }

    @Test
    fun what_cannot_be_deleted_says_so() {
        val folder = save("Ember", at = 2).parentFile!!
        save("Harbor", at = 1)
        markWatched("Ember", "Harbor")
        show("Ember")
        folder.setWritable(false)

        compose.hold(Key.DirectionCenter)
        goDownTo("Delete")
        ok()
        compose.press(Key.DirectionDown)
        assertFocused("Delete")
        ok()
        waitForBanner("Couldn't delete the episode")
        assertFocused("Ember")

        openFreeUpSpace()
        assertFocused("Delete 2 episodes, 800 MB")
        ok()
        waitForBanner("Couldn't delete 2 episodes")
        folder.setWritable(true)
        assertEquals(setOf("Ember", "Harbor"), videos())
    }

    /** With real widths, or no text is too long. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun a_long_episode_name_does_not_hide_the_size() {
        val name = "Part 1: " + "The lantern keeper who walked home through the rain. ".repeat(6).trim()
        val file = drives.write("Ember - Part 1.mp4")
        RandomAccessFile(file, "rw").use { it.setLength(400_000_000) }
        val url = "https://hoshi.example/Ember"
        DownloadSidecars.write(DownloadSidecars.videoFile(file), DownloadSidecar(1, "$url/1", name, url, "hoshi"))
        fun assertSizeIsVisible(rows: Int) {
            val details = compose.onAllNodes(hasText(name, substring = true), useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals(rows, details.size)
            details.forEach { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
                val layout = layouts.single()
                val end = layout.getLineEnd(layout.lineCount - 1, visibleEnd = true)
                val text = layout.layoutInput.text.text
                assertTrue("All of it is visible", end < text.length)
                assertTrue("Visible: ${text.take(end)}", "400 MB" in text.take(end))
            }
        }
        show("Ember")
        assertSizeIsVisible(rows = 1)
        openFreeUpSpace()
        assertSizeIsVisible(rows = 2)
    }

    @Test
    fun without_a_sidecar() {
        save("Ember", at = 1, sidecar = false)
        show("Ember - Part 1")
        assertFocused("Ember - Part 1")
        compose.hold(Key.DirectionCenter)
        control("Details").assertDoesNotExist()
        control("Delete").assertExists()
        assertFocused("Play")
        ok()
        assertTrue(library.navigation.backStack.last() is VideoScreen)
    }

    @Test
    fun covers_and_names_of_shows() {
        save("Ember", at = 2)
        save("Harbor", at = 1)
        library.favorites.value = listOf(library.favorite("Ember").copy(title = "Ember: a story?"))
        library.watched("Harbor", at = 1)
        show("Ember: a story?")
        control("Harbor").assertExists()
        control("Ember").assertDoesNotExist()
    }

    @Test
    fun a_download_that_is_not_over_cannot_be_deleted() {
        // Its subtitles are still being saved
        save("Ember", at = 2, sidecar = false)
        save("Harbor", at = 1)
        markWatched("Harbor")
        library.downloads.value = listOf(download("Ember", progress = 1f))
        show("Harbor")
        goDownTo("Harbor")
        compose.press(Key.DirectionUp)
        assertFocused("Ember - Part 1")
        compose.hold(Key.DirectionCenter)
        assertFocused("Play")
        control("Delete").assertDoesNotExist()
        compose.pressBack()

        openFreeUpSpace()
        control("Delete 1 episode, 400 MB").assertExists()
        assertEquals(1, compose.onAllNodes(hasText("Ember - Part 1") and hasClickAction()).fetchSemanticsNodes().size)
    }

    @Test
    fun finishing_keeps_focus() {
        save("Orchard", at = 1)
        val (ember, harbor, lantern) = listOf("Ember", "Harbor", "Lantern").map { download(it) }
        library.downloads.value = listOf(ember, harbor, lantern)
        show("Ember")
        assertFocused("Orchard")
        compose.press(Key.DirectionLeft)
        assertFocused("Ember")

        // While it changes several times a second
        repeat(20) { library.downloads.value = listOf(ember.copy(progress = it / 20f), harbor, lantern) }
        compose.waitForIdle()
        assertFocused("Ember")

        save("Ember", at = 2)
        library.downloads.value = listOf(harbor, lantern)
        library.waitForFocus("Harbor")

        // The last row of the queue
        compose.press(Key.DirectionDown)
        assertFocused("Lantern")
        save("Lantern", at = 3)
        library.downloads.value = listOf(harbor)
        library.waitForFocus("Harbor")

        // Not the newest one
        save("Harbor", at = 1).setLastModified(1_500_000)
        library.downloads.value = emptyList()
        waitFor("Nothing is downloading")
        library.waitForFocus("Harbor")
        library.favorites.value = listOf(library.favorite("Harbor"))
        compose.waitForIdle()
        assertFocused("Harbor")
    }

    @Test
    fun free_up_space() {
        save("Ember", at = 5)
        val watched = listOf("Harbor", "Lantern", "Orchard").mapIndexed { index, show -> save(show, at = 4L - index) }
        markWatched("Harbor", "Lantern", "Orchard")
        show("Ember")
        openFreeUpSpace()

        assertFocused("Delete 3 episodes, 1.2 GB")
        listOf("Harbor", "Lantern", "Orchard").forEach { inPanel(it).assertIsOn() }
        inPanel("Ember").assertIsOff()
        assertTrue(inPanel("Orchard").getBoundsInRoot().top < inPanel("Ember").getBoundsInRoot().top)

        compose.press(Key.DirectionDown)
        ok()
        control("Delete 2 episodes, 800 MB").assertExists()
        inPanel("Harbor").assertIsOff().assert(isFocused())
        compose.press(Key.DirectionDown)
        ok()
        control("Delete 1 episode, 400 MB").assertExists()
        compose.press(Key.DirectionDown)
        ok()
        compose.press(Key.DirectionUp, times = 3)
        assertFocused("Choose what to delete")
        ok()
        assertFocused("Choose what to delete")

        compose.press(Key.DirectionDown)
        ok()
        compose.press(Key.DirectionUp)
        assertFocused("Delete 1 episode, 400 MB")
        ok()
        waitUntil { !watched[0].exists() }
        waitForNo("Harbor")
        assertFocused("Free up space")
        assertEquals(setOf("Ember", "Lantern", "Orchard"), videos())
    }

    /** The show's row in the open panel. */
    private fun inPanel(show: String) =
        compose.onNode(hasText(show) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))

    private fun videos(drive: File = drives.own) =
        drives.names(drive).filter { it.endsWith(".mp4") }.map { it.substringBefore(" - ") }.toSet()

    @Test
    fun a_second_ok_deletes_nothing() {
        save("Ember", at = 1)
        markWatched("Ember")
        show("Ember")
        compose.press(Key.DirectionUp)
        assertFocused("Free up space")
        compose.mainClock.autoAdvance = false
        ok()
        compose.mainClock.advanceTimeBy(200)
        ok()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertFocused("Delete 1 episode, 400 MB")
        assertEquals(setOf("Ember"), videos())
    }

    @Test
    fun a_second_ok_cancels_nothing() {
        WorkManagerTestInitHelper.initializeTestWorkManager(drives.context)
        library.downloadQueue = DownloadQueueSource(drives.context)
        enqueue("Ember")
        show("Ember")
        assertFocused("Ember")
        compose.mainClock.autoAdvance = false
        ok()
        compose.mainClock.advanceTimeBy(200)
        ok()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertFocused("Cancel download")
        assertEquals(1, episodeDownloadsDir(drives.context).list().orEmpty().size)
    }

    @Test
    fun changes_while_choosing_what_to_delete() {
        save("Ember", at = 4)
        save("Harbor", at = 3)
        save("Lantern", at = 2, drive = drives.usb)
        save("Orchard", at = 1)
        markWatched("Harbor", "Lantern", "Quarry")
        show("Ember")
        openFreeUpSpace()
        assertFocused("Delete 2 episodes, 800 MB")
        compose.press(Key.DirectionDown, times = 2)
        inPanel("Lantern").assert(isFocused())

        pullOutUsb()
        waitUntil { compose.onAllNodes(hasText("Delete 1 episode, 400 MB")).fetchSemanticsNodes().isNotEmpty() }
        // Not the row that deletes
        inPanel("Ember").assert(isFocused())

        // Counts as watched, and is the newest
        save("Quarry", at = 9)
        library.downloads.value = listOf(download("Tide"))
        waitUntil { compose.onAllNodes(hasText("Quarry") and hasText("400 MB, Watched, Part 1")).fetchSemanticsNodes().isNotEmpty() }
        inPanel("Quarry").assertIsOff()
        assertTrue(inPanel("Orchard").getBoundsInRoot().top < inPanel("Quarry").getBoundsInRoot().top)
        inPanel("Ember").assert(isFocused())
        control("Delete 1 episode, 400 MB").assertExists()

        compose.press(Key.DirectionUp, times = 2)
        ok()
        waitUntil { videos() == setOf("Ember", "Orchard", "Quarry") }
        assertEquals(setOf("Lantern"), videos(drives.usb))
    }

    @Test
    fun panels_close_with_what_they_are_about() {
        save("Ember", at = 1, drive = drives.usb)
        markWatched("Ember")
        show("Ember")
        openFreeUpSpace()
        assertFocused("Delete 1 episode, 400 MB")

        pullOutUsb()
        library.waitForFocus("Open Library")
        plugInUsb()
        waitFor("Ember")
        compose.waitForIdle()
        control("Delete 1 episode, 400 MB").assertDoesNotExist()
        goDownTo("Ember")

        compose.hold(Key.DirectionCenter)
        assertFocused("Play")
        pullOutUsb()
        library.waitForFocus("Open Library")
        plugInUsb()
        waitFor("Ember")
        compose.waitForIdle()
        control("Play").assertDoesNotExist()
    }

    @Test
    fun save_to() {
        drives.setSpace(drives.own, freeBytes = 6_800_100_000)
        drives.setSpace(drives.usb, freeBytes = 2_000_100_000)
        show("Open Library")
        goUpTo("Save to: This TV")
        ok()
        assertFocused("This TV")
        control("This TV").assertIsSelected().assert(hasText("6.8 GB free of 8 GB"))
        control("SanDisk USB drive").assert(hasText("2 GB free of 8 GB"))
        compose.press(Key.DirectionDown)
        ok()
        library.waitForFocus("Save to: SanDisk USB drive")
        waitFor("2 GB free of 8 GB on SanDisk USB drive")
        assertEquals(TestDrives.USB, runBlocking { DataStoreHandling().tvDownloadDrive.get() })
        ok()
        control("SanDisk USB drive").assertIsSelected()
    }

    private fun goUpTo(text: String) {
        compose.press(Key.DirectionUp)
        assertFocused(text)
    }

    @Test
    fun without_a_usb_drive() {
        drives.pullOutUsb()
        show("Open Library")
        goUpTo("Save to: This TV")
        ok()
        assertFocused("This TV")
        compose.onNodeWithText("No USB drive found. Some TVs don't let apps use them.").assertExists()
    }

    @Test
    fun the_chosen_drive_is_missing() {
        save("Ember", at = 1)
        save("Harbor", at = 2, drive = drives.usb)
        show("Ember")
        runBlocking { DataStoreHandling().tvDownloadDrive.set(TestDrives.USB) }
        waitFor("Save to: SanDisk USB drive")
        assertFocused("Harbor")

        pullOutUsb()
        waitFor("The USB drive isn't connected")
        library.waitForFocus("Ember")
        waitForNo("Harbor")
        control("Save to: USB drive").assertExists()

        // An empty one is noticed too
        drives.names(drives.usb).forEach { File(drives.usb, "Episodes/$it").delete() }
        plugInUsb()
        waitFor("Save to: SanDisk USB drive")
        assertFocused("Ember")
    }

    @Test
    fun nothing_downloaded() {
        show("Open Library")
        compose.onNodeWithText("Hold OK on an episode to download it").assertExists()
        control("Free up space").assertDoesNotExist()
        assertFocused("Open Library")

        library.downloads.value = listOf(download("Ember"))
        library.waitForFocus("Ember")
        library.downloads.value = emptyList()
        library.waitForFocus("Open Library")
        ok()
        assertEquals(TvDestination.Library.key, library.navigation.backStack.last())
    }
}
