package com.programmersbox.animeworldtv.data

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.datastore.otakuDataStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class RestoreScreenTest {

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

    private val favorite = """[{"title":"Hidden name","description":"","url":"u","imageUrl":"","source":"s"}]"""

    private fun showContents(name: String) {
        val path = File(test.folder(), name).path
        page.show { RestoreContentsScreen(path, test.places, test.restore, test.work) }
    }

    @Test
    fun the_list_of_backups() {
        page.show { RestoreScreen(test.places) }
        page.waitForFocus("No backups found")
        test.write("mine.zip", "favorites.json" to favorite, drive = test.drives.usb)
        test.files.refresh()
        page.waitForFocus("mine.zip")
        assertTrue(page.isShown("mine.zip", "SanDisk USB drive"))
        page.ok()
        val key = page.navigation.backStack.last() as RestoreContentsKey
        assertEquals(File(test.folder(test.drives.usb), "mine.zip").path, key.path)
    }

    @Test
    fun restore_shows_whats_inside() {
        test.write(
            "a.zip",
            "favorites.json" to favorite,
            "lists.json" to """[{"item":{"uuid":"a","name":"Secret list","useBiometric":true},"list":[]}]""",
            "settings" to "of a phone",
        )
        showContents("a.zip")
        page.waitForFocus("Restore")
        assertTrue(page.isShown("Favorites", "1"))
        assertTrue(page.isShown("Lists", "1"))
        assertFalse(page.isShown("Notes"))
        assertFalse(page.isShown("Secret list"))
        assertTrue(page.isShown("can't restore on a TV"))
        page.goTo("Lists")
        page.ok()
        page.row("Lists").assertIsOff()
        page.goTo("Restore", Key.DirectionUp)

        // It asks first, and the first answer is no
        page.ok()
        page.waitForFocus("Cancel")
        page.ok()
        page.waitForFocus("Restore")
        assertEquals(0, runBlocking { test.tv.items.getAllFavoritesSync().size })
        page.ok()
        page.waitForFocus("Cancel")
        compose.press(Key.DirectionDown)
        page.ok()
        page.waitFor("Restored")
        page.waitForFocus("Restore")
        assertEquals(1, runBlocking { test.tv.items.getAllFavoritesSync().size })
        assertEquals(0, runBlocking { test.tv.lists.getAllListsSync().size })
        assertEquals(1, test.synced)
        assertEquals(1, test.rowsWhenSending)
    }

    @Test
    fun one_bad_part() {
        test.write("a.zip", "favorites.json" to favorite, "notes.json" to "not a list")
        showContents("a.zip")
        page.waitForFocus("Restore")
        assertTrue(page.isShown("Notes", "Can't be read"))
        page.ok()
        page.waitForFocus("Cancel")
        compose.press(Key.DirectionDown)
        page.ok()
        page.waitFor("Restored")
        assertEquals(1, runBlocking { test.tv.items.getAllFavoritesSync().size })
        assertTrue(page.isShown("Notes", "Can't be read"))
        // One that only turns out to be bad while it is restored
        test.work.restore(File(test.folder(), "a.zip").path, setOf("favorites.json", "notes.json"))
        page.waitFor("Couldn't restore: Notes")
    }

    @Test
    fun a_file_that_is_no_backup() {
        File(test.folder().apply { mkdirs() }, "a.zip").writeText("something else")
        showContents("a.zip")
        page.waitForFocus("This file isn't a backup")
        // One whose drive was pulled out, or that never was one of them
        val path = File(test.cache, "b.zip").path
        assertEquals(null, runBlocking { test.places.find(path) })
    }
}
