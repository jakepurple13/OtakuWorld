package com.programmersbox.animeworldtv.data

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.programmersbox.animeworldtv.WithNotifier
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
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
    fun a_restore_that_waits_for_the_sync_says_so() {
        test.write("a.zip", "favorites.json" to favorite)
        val sync = CompletableDeferred<Unit>().also { test.syncGate = it }
        showContents("a.zip")
        page.waitForFocus("Restore")
        page.ok()
        page.waitForFocus("Cancel")
        compose.press(Key.DirectionDown)
        page.ok()
        page.waitFor("Waiting for the sync to finish…")
        assertEquals(0, runBlocking { test.tv.items.getAllFavoritesSync().size })
        sync.complete(Unit)
        page.waitFor("Restored")
        assertFalse(page.isShown("Waiting for the sync"))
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
        page.waitFor("Couldn't restore: Notes")
        assertEquals(1, runBlocking { test.tv.items.getAllFavoritesSync().size })
        assertTrue(page.isShown("Notes", "Can't be read"))
        test.work.forgetLast()
        // One that only turns out to be bad while it is restored
        test.work.restore(File(test.folder(), "a.zip").path, setOf("favorites.json", "notes.json"))
        page.waitFor("Couldn't restore: Notes")
    }

    /** Both pages, as in the app. */
    private fun showBoth(isSetup: Boolean = false) = page.show { Both(isSetup) }

    @Composable
    private fun Both(isSetup: Boolean) {
        val pages = rememberSaveableStateHolder()
        val top = page.navigation.backStack.last()
        pages.SaveableStateProvider(top.toString()) {
            if (top is RestoreContentsKey) RestoreContentsScreen(top.path, test.places, test.restore, test.work, top.isSetup)
            else RestoreScreen(test.places, isSetup)
        }
    }

    private fun delete(name: String) {
        page.goTo(name)
        page.ok()
        page.waitFor("Favorites")
        page.goTo("Delete this backup")
        page.ok()
        page.waitFor("Delete “$name”?")
        page.waitForFocus("Cancel")
        page.ok()
        page.waitForFocus("Delete this backup")
        assertTrue(name in test.names())
        page.ok()
        page.waitForFocus("Cancel")
        compose.press(Key.DirectionDown)
        page.ok()
        page.waitFor("Backups on this TV")
    }

    @Test
    fun a_backup_is_deleted() {
        listOf("c.zip", "b.zip", "a.zip").forEachIndexed { index, name ->
            test.write(name, "favorites.json" to favorite).setLastModified((index + 1) * 1_000_000L)
        }
        showBoth()
        page.waitForFocus("a.zip")
        delete("b.zip")
        page.waitForFocus("c.zip")
        assertEquals(setOf("a.zip", "c.zip"), test.names())
        delete("c.zip")
        page.waitForFocus("a.zip")
        delete("a.zip")
        page.waitForFocus("No backups found")
        assertEquals(emptySet<String>(), test.names())
    }

    @Test
    fun a_backup_that_cannot_be_deleted() {
        test.write("a.zip", "favorites.json" to favorite)
        showBoth()
        page.waitForFocus("a.zip")
        page.ok()
        page.waitForFocus("Restore")
        assertTrue(test.folder().setWritable(false))
        try {
            page.goTo("Delete this backup")
            page.ok()
            page.waitForFocus("Cancel")
            compose.press(Key.DirectionDown)
            page.ok()
            page.waitFor("Delete this backup", "Couldn't delete it")
        } finally {
            test.folder().setWritable(true)
        }
    }

    @Test
    fun repos_are_checked_first() {
        runBlocking { test.tv.settings.addCustomUrl("https://here.example") }
        test.write(
            "a.zip",
            TV_SETTINGS_KEY to """{"repos":["file:///data/secret","https://HERE.example/index.min.json",
                "https://gone.example/index.json","https://new.example/index.json"]}""",
        )
        showContents("a.zip")
        page.waitForFocus("Restore")
        assertTrue(page.isShown("Settings", "Replaces those on this TV"))
        page.ok()
        page.waitForFocus("Cancel")
        compose.press(Key.DirectionDown)
        page.ok()
        page.waitFor("Couldn't restore: 1 repo link")
        assertEquals(listOf("https://here.example", "https://new.example/index.json"), runBlocking { test.tv.settings.customUrls.first() })
        assertEquals(listOf("https://gone.example/index.json", "https://new.example/index.json"), test.askedRepos)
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

    private fun writeWithSettings() =
        test.write("a.zip", "favorites.json" to favorite, TV_SETTINGS_KEY to """{"switches":{"autoplayNextEpisode":false}}""")

    @Test
    fun settings_are_off_in_a_setup() {
        writeWithSettings()
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalNavActions provides page.navigation, LocalNav3Actions provides page.navigation) {
                WithNotifier { TvTheme { Both(isSetup = true) } }
            }
        }
        page.waitForFocus("a.zip")
        page.ok()
        page.waitForFocus("Restore")
        page.row("Settings").assertIsOff()
        assertTrue(page.isShown("Settings", "Also adds the repo links of the backup"))
        page.row("Favorites").assertIsOn()
        page.goTo("Favorites")
        page.ok()
        page.goTo("Settings")
        page.ok()

        // The user's own choice, also after Android has ended the activity
        restoration.emulateSavedInstanceStateRestore()
        page.waitFor("Settings")
        page.row("Settings").assertIsOn()
        page.row("Favorites").assertIsOff()
    }

    @Test
    fun a_backup_is_deleted_in_a_setup() {
        writeWithSettings()
        showBoth(isSetup = true)
        page.waitForFocus("a.zip")
        delete("a.zip")
        page.waitForFocus("No backups found")
    }

    @Test
    fun settings_are_on_elsewhere() {
        writeWithSettings()
        showBoth()
        page.waitForFocus("a.zip")
        page.ok()
        page.waitForFocus("Restore")
        page.row("Settings").assertIsOn()
        page.row("Favorites").assertIsOn()
        assertFalse(page.isShown("repo links"))
    }

    /** At the end of a part nothing is wrong yet, but the rest is missing. */
    @Test
    fun a_file_that_breaks_off() {
        val whole = test.write("a.zip", "favorites.json" to favorite, "notes.json" to "[]")
        val bytes = whole.readBytes()
        val second = String(bytes, Charsets.ISO_8859_1).indexOf("notes.json") - 30
        for (length in listOf(second, second + 35)) {
            whole.writeBytes(bytes.copyOf(length))
            test.work.restore(whole.path, setOf("favorites.json"))
            compose.runUntil { test.work.state.value.last != null }
            assertEquals(
                BackupResult("Couldn't restore: the rest of the file", listOf("Favorites"), isComplete = false),
                test.work.lastRestore.value,
            )
            test.work.forgetLast()
        }
        showContents("a.zip")
        page.waitForFocus("Restore")
        assertTrue(page.isShown("The rest of this backup can't be read"))
        assertTrue(page.isShown("Favorites", "1 entry"))
    }

    @Test
    fun how_the_last_restore_went_is_kept() {
        val good = test.write("good.zip", "favorites.json" to favorite, "lists.json" to "[]").path
        val path = test.write("a.zip", "favorites.json" to favorite, "notes.json" to "not a list").path
        fun restore(path: String, vararg keys: String): BackupResult? {
            test.work.restore(path, keys.toSet())
            compose.runUntil { test.work.state.value.last != null }
            // The page does this when the user changes a switch
            test.work.forgetLast()
            return test.work.lastRestore.value
        }
        assertEquals(null, test.work.lastRestore.value)
        assertEquals(
            // There are no lists in it
            BackupResult("Restored", listOf("Favorites"), isComplete = true),
            restore(good, "favorites.json", "lists.json"),
        )
        assertEquals(
            BackupResult("Couldn't restore: Notes", listOf("Favorites"), isComplete = false),
            restore(path, "favorites.json", "notes.json"),
        )
        // What came in before is still here
        assertEquals(BackupResult("This backup isn't there any more", listOf("Favorites")), restore("$path.gone", "favorites.json"))
        // One that has just failed isn't among them, also if it came in before
        val bad = test.write("bad.zip", "favorites.json" to "not a list").path
        assertEquals(BackupResult("Couldn't restore: Favorites"), restore(bad, "favorites.json"))
        // It is about restoring
        test.work.save(test.places.drives().first(), setOf("favorites.json"))
        compose.runUntil { test.work.state.value.last is BackupTask.Save }
        assertEquals("Couldn't restore: Favorites", test.work.lastRestore.value?.message)
    }
}
