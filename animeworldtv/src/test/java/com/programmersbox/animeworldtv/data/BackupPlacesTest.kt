package com.programmersbox.animeworldtv.data

import android.app.Application
import com.programmersbox.animeworldtv.downloads.TestDrives
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.NoteItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class BackupPlacesTest {

    private val test by lazy { TestBackups() }
    private val drives get() = test.drives
    private val places get() = test.places

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
    }

    @After
    fun tearDown() = test.close()

    private fun place(id: String) = places.drives().first { it.drive.id == id }
    private fun save(place: BackupPlace = place(""), keys: Set<String> = BackupParts.keys) = runBlocking { places.save(place, keys) }
    private fun problem(result: Result<SavedBackup>) = (result.exceptionOrNull() as BackupException).message
    private fun backups() = runBlocking { places.backups() }

    @Test
    fun backup_to_a_place() = runBlocking {
        val phone = BackupPlace.Phone("pixel", "Pixel 9")
        test.phones.value = listOf(phone)
        assertEquals(listOf("This TV", "SanDisk USB drive", "Pixel 9"), places.places.first { it.size == 3 }.map { it.name })

        test.tv.items.insertFavorite(DbModel("Title", "", "show", "", "source"))
        val saved = save().getOrThrow()
        assertEquals("animeworld-tv-2026-12-26.zip", saved.name)
        assertEquals(setOf(saved.name), test.names())
        assertEquals(BackupParts.keys, test.entries(saved.file!!))
        assertEquals(File(test.folder(), saved.name).length(), saved.sizeBytes)

        // Never over one that is there
        assertEquals("animeworld-tv-2026-12-26 (2).zip", save().getOrThrow().name)
        test.today = LocalDate.of(2027, 1, 2)
        assertEquals("animeworld-tv-2027-01-02.zip", save(place(TestDrives.USB), setOf("lists.json")).getOrThrow().name)
        assertEquals(setOf("lists.json"), test.entries(File(test.folder(drives.usb), "animeworld-tv-2027-01-02.zip")))

        assertEquals("animeworld-tv-2027-01-02.zip", save(phone).getOrThrow().name)
        assertEquals(listOf("animeworld-tv-2027-01-02.zip" to BackupParts.keys), test.sent)
        assertEquals(3, backups().size)
        // Nothing is left of what was made on the way
        assertEquals(emptyList<String>(), File(test.cache, "places").list().orEmpty().toList())
    }

    @Test
    fun the_drives_do_not_wait_for_the_phones() = runBlocking {
        val places = BackupPlaces(
            test.files, test.tv.backup, test.cache, CoroutineScope(Dispatchers.Default), { _, _ -> emptySet() }, flow { awaitCancellation() }, { _, _, _ -> },
        )
        assertEquals(2, places.places.first { it.isNotEmpty() }.size)
    }

    @Test
    fun the_newest_comes_first() {
        listOf("b.zip" to 3L, "a.ZIP" to 1L, "c.zip" to 2L).forEach { (name, time) ->
            val drive = if (name == "c.zip") drives.usb else drives.own
            test.write(name, "lists.json" to "[]", drive = drive).setLastModified(time * 1_000_000)
        }
        // Lists that were exported, and a backup that was never finished
        File(test.folder(), "Rainy days.json").writeText("[]")
        File(test.folder(), "d.zip.part").writeText("x")
        assertEquals(listOf("b.zip", "c.zip", "a.ZIP"), backups().map { it.name })
        assertEquals(listOf("This TV", "SanDisk USB drive", "This TV"), backups().map { it.place.name })
        // The downloads don't know them
        assertEquals(emptyList<Any>(), runBlocking { test.files.observe().first() })
    }

    @Test
    fun an_unfinished_backup_is_no_backup() {
        val usb = place(TestDrives.USB)
        // Full
        drives.setSpace(drives.usb, freeBytes = 4096)
        assertEquals("There isn't enough space on SanDisk USB drive", problem(save(usb)))
        assertEquals(emptySet<String>(), test.names(drives.usb))
        drives.setSpace(drives.usb, freeBytes = 6_800_000_000)

        // What was left when the TV was switched off
        File(test.folder(drives.usb).apply { mkdirs() }, "old.zip.part").writeText("half")
        assertEquals(emptyList<SavedBackup>(), backups())
        save(usb).getOrThrow()
        assertEquals(setOf("animeworld-tv-2026-12-26.zip"), test.names(drives.usb))

        // Nothing can be written there
        test.folder().writeText("not a folder")
        assertEquals("Couldn't write to This TV", problem(save()))
        test.folder().delete()

        // Pulled out while the backup was made
        test.whileSaving = { drives.pullOutUsb() }
        assertEquals("SanDisk USB drive isn't connected", problem(save(usb)))
        assertEquals(emptyList<SavedBackup>(), backups())
    }

    @Test
    fun a_part_that_cannot_be_read_is_not_left_out_in_silence() {
        test.whileSaving = { error("a broken table") }
        assertEquals("“Searches” couldn't be read, so nothing was saved", problem(save()))
        assertEquals(emptySet<String>(), test.names())
    }

    @Test
    fun a_part_that_could_not_be_restored_is_not_saved() {
        test.searches = """[{"time":1,"searchText":"${"x".repeat(17 * 1024 * 1024)}"}]"""
        assertEquals("“Searches” is too big for a backup, so nothing was saved", problem(save()))
        assertEquals(emptySet<String>(), test.names())
    }

    @Test
    fun what_was_deleted_is_not_in_it() = runBlocking {
        val tv = test.tv
        listOf("here", "deleted").forEach { tv.items.insertFavorite(DbModel("Title $it", "", it, "", "source")) }
        tv.items.softDeleteFavorite("deleted", 5)
        listOf("here", "deleted").forEach { tv.notes.upsertNote(NoteItem(it, "Title", "Note $it", timestamp = 1)) }
        tv.notes.softDeleteNote("deleted", 5)
        val file = save().getOrThrow().file!!
        ZipFile(file).use { zip ->
            BackupParts.keys.forEach { part ->
                val text = zip.getInputStream(zip.getEntry(part)).readBytes().decodeToString()
                assertTrue(part, "deleted\"" !in text && "Note deleted" !in text)
            }
        }
        assertEquals(1, test.restore.contents(file).counts["notes.json"])
        assertEquals(1, test.restore.contents(file).counts["favorites.json"])
    }

    @Test
    fun one_file_at_a_time_to_a_phone() = runBlocking(Dispatchers.Default) {
        val pixel = BackupPlace.Phone("pixel", "Pixel 9")
        val other = BackupPlace.Phone("other", "Galaxy")
        val arrived = Channel<BackupPlace.Phone>(Channel.UNLIMITED)
        val answers = CompletableDeferred<Unit>()
        test.whileSending = {
            arrived.send(it)
            answers.await()
        }
        val first = async { places.save(pixel, setOf("lists.json")) }
        assertEquals(pixel, arrived.receive())
        // Also of another kind
        val second = async { places.save(pixel, "Rainy days", "json") { it.writeText("[]") } }
        assertEquals("A file is still being sent to Pixel 9", problem(withTimeout(20_000) { second.await() }))
        // Another phone has a connection of its own
        val third = async { places.save(other, setOf("lists.json")) }
        assertEquals(other, withTimeout(20_000) { arrived.receive() })
        answers.complete(Unit)
        listOf(first, third).forEach { it.await().getOrThrow() }
        places.save(pixel, setOf("lists.json")).getOrThrow()
        assertEquals(3, test.sent.size)
    }

    @Test
    fun a_drive_that_is_pulled_out_during_the_copy() {
        val usb = place(TestDrives.USB)
        test.whileSaving = {
            // The copy asks whether the drive is there, and then it goes
            drives.whenAsked = {
                drives.whenAsked = {}
                drives.pullOutUsb()
                drives.usb.parentFile!!.writeText("nothing is mounted here")
            }
        }
        assertEquals("SanDisk USB drive isn't connected", problem(save(usb)))
        assertEquals(emptyList<SavedBackup>(), backups())
    }

    @Test
    fun links_that_may_have_a_login_stay_here() = runBlocking {
        listOf(
            "https://repo.example/index.json#token", "https://me:hidden@repo.example/index.json", "https://repo.example/index.json?key=hidden",
        ).forEach { test.tv.settings.addCustomUrl(it) }
        val file = save().getOrThrow().file!!
        val text = ZipFile(file).use { zip -> zip.getInputStream(zip.getEntry(TV_SETTINGS_KEY)).readBytes().decodeToString() }
        assertTrue(text, "https://repo.example/index.json" in text)
        listOf("token", "hidden").forEach { assertTrue(text, it !in text) }
    }

    @Test
    fun only_backups_can_be_deleted() = runBlocking {
        val file = save().getOrThrow().file!!
        val other = File(test.cache, "other.zip").apply { parentFile!!.mkdirs(); writeText("x") }
        assertFalse(places.delete(other.path))
        assertTrue(other.exists())
        assertTrue(places.delete(file.path))
        assertFalse(file.exists())
    }

    @Test
    fun the_phone_says_no() {
        test.phoneProblem = "The phone didn't save it"
        assertEquals("The phone didn't save it", problem(save(BackupPlace.Phone("pixel", "Pixel 9"))))
    }

    @Test
    fun a_backup_holds_no_secrets_and_nothing_of_this_tv() = runBlocking {
        val settings = DataStoreHandling()
        settings.tvDownloadDrive.set("ABCD-1234")
        settings.hasGoneThroughOnboarding.set(true)
        settings.dailyOverviewCache.set("What was watched")
        settings.historySave.set(70)
        test.tv.settings.addTrustedMihonExtension("trusted")
        test.tv.lists.createList(CustomListItem("list", "Private", useBiometric = true))
        val saved = save().getOrThrow()
        assertTrue("encrypted_backupsettings.json" !in BackupParts)
        val text = ZipFile(saved.file!!).use { zip ->
            zip.getInputStream(zip.getEntry(TV_SETTINGS_KEY)).readBytes().decodeToString()
        }
        assertTrue(text, "70" in text)
        listOf("ABCD-1234", "nboarding", "What was watched", "trusted").forEach { assertTrue(it, it !in text) }
    }
}
