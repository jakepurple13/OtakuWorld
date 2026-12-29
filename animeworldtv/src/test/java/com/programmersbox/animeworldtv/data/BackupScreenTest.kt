package com.programmersbox.animeworldtv.data

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.datastore.otakuDataStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class BackupScreenTest {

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

    private fun show() {
        page.show { BackupScreen(test.places, test.work, test.tv.settings) }
        page.waitForFocus("Save to This TV")
    }

    @Test
    fun backup_to_a_place() {
        show()
        page.row("Save to SanDisk USB drive").assertExists()
        // Without a phone that is connected
        assertTrue(page.isShown("On your phone", "choose “TV” in its settings"))
        BackupParts.values.forEach {
            page.goTo(it)
            page.row(it).assertIsOn()
        }
        page.goTo("Favorites", Key.DirectionUp)
        page.ok()
        page.row("Favorites").assertIsOff()
        page.goTo("Save to SanDisk USB drive", Key.DirectionUp)
        page.ok()
        page.waitFor("Save to SanDisk USB drive", "Saved as animeworld-tv-2026-12-26.zip")
        page.waitForFocus("Save to SanDisk USB drive")
        val file = test.folder(test.drives.usb).listFiles()!!.single()
        assertEquals(BackupParts.keys - "favorites.json", test.entries(file))
    }

    @Test
    fun a_phone_comes_and_goes() {
        show()
        test.phones.value = listOf(BackupPlace.Phone("pixel", "Pixel 9"))
        page.waitFor("Save to Pixel 9")
        page.goTo("Save to Pixel 9")
        page.ok()
        page.waitFor("Save to Pixel 9", "Saved as animeworld-tv-2026-12-26.zip")
        test.phoneProblem = "The phone didn't save it"
        page.ok()
        page.waitFor("Save to Pixel 9", "The phone didn't save it")
        test.phones.value = emptyList()
        compose.runUntil { !page.isShown("Save to Pixel 9") }
        page.waitFor("On your phone")
    }

    @Test
    fun nothing_to_save() {
        show()
        BackupParts.values.forEach {
            page.goTo(it)
            page.ok()
        }
        page.goTo("Save to This TV", Key.DirectionUp)
        page.ok()
        compose.waitForIdle()
        assertEquals(emptySet<String>(), test.names())
        assertTrue(page.isShown("Save to This TV", "Turn on what to save"))
    }

    @Test
    fun an_unfinished_backup_is_no_backup() {
        test.drives.setSpace(test.drives.own, freeBytes = 4096)
        show()
        page.ok()
        page.waitFor("Save to This TV", "There isn't enough space on This TV")
        assertEquals(emptySet<String>(), test.names())
    }

    @Test
    fun it_says_what_others_can_read() {
        listOf("https://repo.example/index.json", "https://me:hidden@repo.example/index.json", "https://repo.example/index.json?key=hidden")
            .forEach { runBlocking { test.tv.settings.addCustomUrl(it) } }
        show()
        assertTrue(page.isShown("Anybody who can open the file sees your lists and what you watched"))
        page.goTo("Settings")
        page.waitFor("Settings", "Your repo links are included")
        page.waitFor("Settings", "2 are left out, because they may have a login")
    }

    @Test
    fun uninstalling_deletes_them() {
        show()
        assertTrue(page.isShown("Uninstalling the app deletes the backups on this TV"))
    }

    @Test
    fun it_goes_on_when_the_page_closes() {
        show()
        page.ok()
        compose.pressBack()
        compose.runUntil { test.names() == setOf("animeworld-tv-2026-12-26.zip") }
    }
}
