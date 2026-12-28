package com.programmersbox.animeworldtv.data

import android.app.Application
import com.programmersbox.anime.shared.link.forBackup
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.setup.BackupContents
import com.programmersbox.animeworldtv.setup.TestDevice
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvThemeColor
import com.programmersbox.animeworldtv.ui.tvCardSize
import com.programmersbox.animeworldtv.ui.tvThemeColor
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.SystemThemeMode
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.NoteItem
import com.programmersbox.favoritesdatabase.SourceOrder
import com.programmersbox.kmpuiviews.utils.backupproccesor.BackupSettingsProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.NewSettingsBackupProcessor
import java.util.zip.ZipFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipInputStream

/** A backup that the user restores on purpose. What a phone sends in a setup is in `SetupReceiverTest`. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class RestoreTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val test by lazy { TestBackups() }
    private val tv get() = test.tv

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
    }

    @After
    fun tearDown() = test.close()

    private suspend fun save() = test.places.save(test.places.drives().first(), BackupParts.keys).getOrThrow().file!!
    private suspend fun restore(file: File, keys: Set<String> = BackupParts.keys) =
        test.restore.backup(file, keys, work = File(test.cache, "restore").apply { mkdirs() }, onPurpose = true, tablesRead = test.tablesRead)

    private fun favorite(url: String, updatedAt: Long = 0) = DbModel("Title $url", "", url, "", "source", createdAt = 5, updatedAt = updatedAt)

    @Test
    fun what_was_deleted_since_then_comes_back() = runBlocking {
        test.isSignedIn = true
        val began = System.currentTimeMillis()
        listOf("deleted", "sent", "newer", "same").forEach { tv.items.insertFavorite(favorite(it, updatedAt = 10)) }
        tv.notes.upsertNote(NoteItem("show", "Title", "Good", timestamp = 1))
        tv.lists.createList(CustomListItem("gone", "Rainy days", time = 1))
        tv.lists.createList(CustomListItem("here", "Sunny days", time = 1))
        tv.lists.addItem(CustomListInfo("a", "gone", "One", "", "one", "", "source"))
        tv.lists.addItem(CustomListInfo("b", "here", "Two", "", "two", "", "source"))
        tv.lists.addItem(CustomListInfo("c", "here", "Three", "", "three", "", "source"))
        val file = save()

        // Deleted here, and one of them is gone for good because the account knows already
        val deletedAt = began - 1_000
        tv.items.softDeleteFavorite("deleted", deletedAt)
        tv.items.deleteFavorite(favorite("sent"))
        tv.items.insertFavorite(favorite("newer", updatedAt = 20).copy(numChapters = 12))
        tv.notes.softDeleteNote("show", deletedAt)
        tv.lists.softDeleteCustomListItem("gone", deletedAt)
        tv.lists.softDeleteCustomListInfo("a", deletedAt)
        tv.lists.softDeleteCustomListInfo("b", deletedAt)
        tv.lists.updateBiometric("gone", true)

        assertEquals(emptyList<String>(), restore(file))
        val favorites = tv.items.getAllFavoritesSync().associateBy { it.url }
        // The next sync reads first. Only what is newer than the deletion in the account survives that.
        listOf("deleted", "sent").forEach {
            val row = favorites.getValue(it)
            assertTrue(it, !row.isDeleted && row.isDirty && row.updatedAt >= began)
        }
        assertEquals(12, favorites.getValue("newer").numChapters)
        assertEquals(20L, favorites.getValue("newer").updatedAt)
        assertEquals(10L, favorites.getValue("same").updatedAt)
        tv.notes.getNoteByUrl("show")!!.let { assertTrue(!it.isDeleted && it.isDirty && it.updatedAt >= began) }
        val list = tv.lists.getCustomListItem("gone")!!
        assertTrue(!list.item.isDeleted && list.item.isDirty && list.item.updatedAt >= began)
        assertTrue(list.list.single().let { it.isDirty && it.updatedAt >= began })
        // It was locked after the backup, and nobody unlocked it
        assertTrue(list.item.useBiometric)
        assertEquals(setOf("two", "three"), tv.lists.getCustomListItem("here")!!.list.map { it.url }.toSet())
        assertTrue(tv.lists.getCustomListInfoByUniqueId("b")!!.updatedAt >= began)
    }

    // The incognito rows have names of titles, and the locks say which of them may be shown
    @Test
    fun the_lists_come_before_what_is_incognito_and_that_before_the_rest() = runBlocking {
        val keys = listOf("favorites.json", "incognito_sources.json", "history.json", "lists.json")
        val file = test.write("mine.zip", *keys.map { it to "[]" }.toTypedArray())
        val work = File(test.cache, "restore").apply { mkdirs() }
        listOf(true, false).forEach { onPurpose ->
            assertEquals(emptyList<String>(), test.restore.backup(file, keys.toSet(), work, onPurpose))
            // They are restored in the order of this file
            val order = ZipInputStream(File(work, "checked.zip").inputStream()).use { zip -> generateSequence { zip.nextEntry?.name }.toList() }
            assertEquals(listOf("lists.json", "incognito_sources.json", "favorites.json", "history.json"), order)
        }
    }

    // Restoring only adds rows to these tables
    @Test
    fun what_was_deleted_from_the_other_tables() = runBlocking {
        test.isSignedIn = true
        tv.items.insertSourceOrder(SourceOrder("deleted", "Deleted", 1))
        tv.items.insertSourceOrder(SourceOrder("older", "Older", 2, updatedAt = 20))
        tv.items.insertIncognitoSource(IncognitoSource("secret", "Secret", isIncognito = true))
        val file = save()
        tv.items.updateSourceOrder(SourceOrder("deleted", "Deleted", 1, updatedAt = 30, isDeleted = true))
        tv.items.updateSourceOrder(SourceOrder("older", "Older", 9, updatedAt = 10))
        tv.items.updateIncognitoSource(IncognitoSource("secret", "Secret", isIncognito = false, updatedAt = 30, isDeleted = true))
        assertEquals(emptyList<String>(), restore(file))
        assertEquals(listOf(1 to false, 2 to false), tv.items.getSourceOrderSync().map { it.order to it.isDeleted })
        tv.items.getAllIncognitoSourcesSync().single().let { assertTrue(it.isIncognito && !it.isDeleted && it.updatedAt > 30) }
    }

    /** The account may have a newer one, or gets it later. */
    @Test
    fun what_is_restored_is_marked_with_its_own_time() = runBlocking {
        tv.items.insertFavorite(favorite("show", updatedAt = 10).copy(isDirty = false))
        tv.notes.upsertNote(NoteItem("show", "Title", "Good", timestamp = 1, updatedAt = 10, isDirty = false))
        tv.lists.createList(CustomListItem("list", "Rainy days", time = 1, updatedAt = 10, isDirty = false))
        tv.lists.addItem(CustomListInfo("a", "list", "One", "", "one", "", "source", updatedAt = 10, isDirty = false))
        val file = save()
        for (onPurpose in listOf(true, false)) {
            tv.items.deleteFavorite(favorite("show"))
            tv.notes.deleteNote("show")
            tv.lists.removeList(tv.lists.getCustomListItem("list")!!)
            val work = File(test.cache, "restore").apply { mkdirs() }
            assertEquals(emptyList<String>(), test.restore.backup(file, BackupParts.keys - TV_SETTINGS_KEY, work, onPurpose))
            tv.items.getAllFavoritesSync().single().let { assertEquals(10L to true, it.updatedAt to it.isDirty) }
            tv.notes.getAllNotesSync().single().let { assertEquals(10L to true, it.updatedAt to it.isDirty) }
            tv.lists.getCustomListItem("list")!!.let { list ->
                assertEquals(10L to true, list.item.updatedAt to list.item.isDirty)
                assertEquals(10L to true, list.list.single().let { it.updatedAt to it.isDirty })
            }
        }
    }

    @Test
    fun only_the_tables_that_were_read_get_the_present_time() = runBlocking {
        val began = System.currentTimeMillis()
        tv.items.insertFavorite(favorite("show", updatedAt = 10))
        tv.notes.upsertNote(NoteItem("show", "Title", "Good", timestamp = 1, updatedAt = 10))
        tv.items.insertSourceOrder(SourceOrder("source", "Source", 1, updatedAt = 10))
        tv.lists.createList(CustomListItem("list", "Rainy days", time = 1, updatedAt = 10))
        tv.lists.addItem(CustomListInfo("a", "list", "One", "", "one", "", "source", updatedAt = 10))
        val file = save()
        for (read in listOf(setOf("favorite_items", "custom_list_info"), setOf("notes", "custom_list_items"))) {
            tv.items.deleteFavorite(favorite("show"))
            tv.notes.deleteNote("show")
            tv.items.deleteSourceOrder("source")
            tv.lists.removeList(tv.lists.getCustomListItem("list")!!)
            test.restore.backup(file, BackupParts.keys, File(test.cache, "restore").apply { mkdirs() }, onPurpose = true, read)
            val list = tv.lists.getCustomListItem("list")!!
            val times = mapOf(
                "favorite_items" to tv.items.getAllFavoritesSync().single().updatedAt,
                "notes" to tv.notes.getAllNotesSync().single().updatedAt,
                "custom_list_items" to list.item.updatedAt,
                "custom_list_info" to list.list.single().updatedAt,
            )
            assertEquals(read, times.filterValues { it >= began }.keys)
            assertEquals(times.keys - read, times.filterValues { it == 10L }.keys)
            // No account ever has it
            assertEquals(10L, tv.items.getSourceOrderSync().single().updatedAt)
        }
    }

    /** It wins over the deletion, but not over what another device changed after that. */
    @Test
    fun what_was_deleted_here_when_the_account_was_not_read() = runBlocking {
        listOf("show", "later").forEach { tv.items.insertFavorite(favorite(it, updatedAt = 10)) }
        tv.items.insertFavorite(favorite("later", updatedAt = 30))
        tv.lists.createList(CustomListItem("list", "Rainy days", time = 1, updatedAt = 10))
        listOf("deleted", "there").forEach { tv.lists.addItem(CustomListInfo(it, "list", it, "", it, "", "source", updatedAt = 10)) }
        val file = save()
        listOf("show", "later").forEach { tv.items.softDeleteFavorite(it, 20) }
        tv.lists.softDeleteCustomListInfo("deleted", 15)
        tv.lists.softDeleteCustomListItem("list", 20)
        assertEquals(emptyList<String>(), restore(file))
        val favorites = tv.items.getAllFavoritesSync()
        assertEquals(mapOf("show" to 21L, "later" to 30L), favorites.associate { it.url to it.updatedAt })
        assertTrue(favorites.all { it.isDirty && !it.isDeleted })
        val list = tv.lists.getCustomListItem("list")!!
        assertEquals(21L, list.item.updatedAt)
        assertEquals(mapOf("deleted" to 16L, "there" to 11L), list.list.associate { it.uniqueId to it.updatedAt })
    }

    /** Only the title that was deleted on this TV is newer than in the backup. */
    @Test
    fun a_list_whose_account_was_not_read() = runBlocking {
        tv.lists.createList(CustomListItem("list", "Rainy days", time = 1, useBiometric = true, updatedAt = 10))
        listOf("deleted", "gone").forEach { tv.lists.addItem(CustomListInfo(it, "list", it, "", it, "", "source", updatedAt = 10)) }
        val file = save()
        tv.lists.updateCustomListItem(CustomListItem("list", "Rainy days", time = 1, updatedAt = 5))
        tv.lists.softDeleteCustomListInfo("deleted", 20)
        tv.lists.removeItem(tv.lists.getCustomListInfoByUniqueId("gone")!!)
        assertEquals(emptyList<String>(), restore(file))
        assertTrue(tv.lists.getCustomListInfoByUniqueId("deleted")!!.let { !it.isDeleted && it.updatedAt == 21L })
        assertEquals(10L, tv.lists.getCustomListInfoByUniqueId("gone")!!.updatedAt)
        tv.lists.getCustomListItem("list")!!.item.let { assertTrue(it.useBiometric && it.isDirty && it.updatedAt == 10L) }
    }

    @Test
    fun what_was_changed_here_after_the_backup_is_never_replaced() = runBlocking {
        tv.items.insertFavorite(favorite("show", updatedAt = 10))
        tv.notes.upsertNote(NoteItem("show", "Title", "Good", timestamp = 1, updatedAt = 10))
        val file = save()
        tv.items.insertFavorite(favorite("show", updatedAt = 20).copy(numChapters = 12))
        tv.notes.upsertNote(NoteItem("show", "Title", "Better", timestamp = 1, updatedAt = 20))
        val before = tv.rows()
        for (isSignedIn in listOf(true, false)) for (onPurpose in listOf(true, false)) {
            test.isSignedIn = isSignedIn
            val work = File(test.cache, "restore").apply { mkdirs() }
            test.restore.backup(file, BackupParts.keys - TV_SETTINGS_KEY, work, onPurpose, test.tablesRead)
            assertEquals(before, tv.rows())
        }
    }

    @Test
    fun without_an_account_the_times_stay() = runBlocking {
        tv.items.insertFavorite(favorite("show", updatedAt = 10))
        val file = save()
        tv.items.deleteFavorite(favorite("show"))
        restore(file)
        // Or it would win over a newer one of an account that signs in later
        assertEquals(10L, tv.items.getAllFavoritesSync().single().updatedAt)
    }

    @Test
    fun restore_keeps_tv_settings() = runBlocking {
        val settings = DataStoreHandling()
        settings.historySave.set(70)
        settings.autoplayNextEpisode.set(false)
        settings.dailyOverviewTime.set(600)
        tv.settings.addCustomUrl("https://repo.example/index.json")
        tv.settings.addCustomUrl("Https://typed.example/index.json")
        tv.settings.markReadOnDownload.set(true)
        val file = save()

        otakuDataStore = TestPreferences()
        tvThemeColor.set(TvThemeColor.entries.last())
        tvCardSize.set(TvCardSize.Small)
        settings.tvDownloadDrive.set("ABCD-1234")
        settings.hasGoneThroughOnboarding.set(true)
        tv.settings.preferences.updateData {
            it.copy(themeSetting = SystemThemeMode.Night, customUrls = listOf("https://other.example/index.json"), markReadOnDownload = false)
        }
        assertEquals(emptyList<String>(), restore(file))

        assertEquals(70, settings.historySave.get())
        assertFalse(settings.autoplayNextEpisode.get())
        assertEquals(600, settings.dailyOverviewTime.get())
        assertTrue(tv.settings.markReadOnDownload.get())
        assertEquals(listOf("https://repo.example/index.json", "Https://typed.example/index.json"), test.restore.repoLinks(file))
        assertEquals(TvThemeColor.entries.last(), tvThemeColor.get())
        assertEquals(TvCardSize.Small, tvCardSize.get())
        assertEquals("ABCD-1234", settings.tvDownloadDrive.get())
        assertTrue(settings.hasGoneThroughOnboarding.get())
        assertEquals(SystemThemeMode.Night, tv.settings.preferences.data.first().themeSetting)
    }

    @Test
    fun settings_that_nobody_can_have_chosen() = runBlocking {
        val settings = DataStoreHandling()
        val file = test.write(
            "bad.zip",
            TV_SETTINGS_KEY to """{"numbers":{"history_save":-500,"dailyOverviewTime":99999},
                "switches":{"hasGoneThroughOnboarding":true,"autoplayNextEpisode":false},
                "repos":["file:///data/secret","https://repo.example/index.json","https://repo.example/index.json"]}""",
        )
        assertEquals(emptyList<String>(), restore(file, setOf(TV_SETTINGS_KEY)))
        assertEquals(50, settings.historySave.get())
        assertEquals(480, settings.dailyOverviewTime.get())
        assertFalse(settings.hasGoneThroughOnboarding.get())
        assertFalse(settings.autoplayNextEpisode.get())
        assertEquals(listOf("https://repo.example/index.json"), test.restore.repoLinks(file))
    }

    @Test
    fun what_was_unlocked_since_then_stays_unlocked() = runBlocking {
        test.isSignedIn = true
        val began = System.currentTimeMillis()
        listOf("open", "deleted", "later").forEach { tv.lists.createList(CustomListItem(it, "List $it", time = 1, useBiometric = true, updatedAt = 10)) }
        val file = save()
        listOf("open", "deleted").forEach { tv.lists.updateBiometric(it, false) }
        tv.lists.softDeleteCustomListItem("deleted", System.currentTimeMillis())
        // Here it is older than in the backup
        tv.lists.updateCustomListItem(CustomListItem("later", "List later", time = 1, updatedAt = 5, isDirty = false))
        assertEquals(emptyList<String>(), restore(file))
        assertEquals(
            mapOf("open" to false, "deleted" to false, "later" to true),
            tv.lists.getAllCustomListItemsSync().associate { it.uuid to it.useBiometric },
        )
        tv.lists.getCustomListItem("later")!!.item.let { assertTrue(it.isDirty && it.updatedAt >= began) }
    }

    @Test
    fun a_source_that_is_not_incognito_since_then_stays_so() = runBlocking {
        test.isSignedIn = true
        listOf("open", "later").forEach { tv.items.insertIncognitoSource(IncognitoSource(it, it, isIncognito = true, updatedAt = 10)) }
        val file = save()
        tv.items.updateIncognitoSource("open", false)
        tv.items.updateIncognitoSource(IncognitoSource("later", "later", isIncognito = false, supabaseId = "row", updatedAt = 5, isDirty = false))
        assertEquals(emptyList<String>(), restore(file))
        val sources = tv.items.getAllIncognitoSourcesSync().associateBy { it.source }
        assertFalse(sources.getValue("open").isIncognito)
        sources.getValue("later").let { assertTrue(it.isIncognito && it.isDirty && it.updatedAt == 10L && it.supabaseId == "row") }
    }

    // What comes before the broken place was read, but it must not change anything
    @Test
    fun a_part_that_breaks_after_some_rows() = runBlocking {
        test.isSignedIn = true
        tv.lists.createList(CustomListItem("gone", "Rainy days", time = 1))
        tv.lists.addItem(CustomListInfo("a", "gone", "One", "", "one", "", "source"))
        tv.lists.createList(CustomListItem("here", "Sunny days", time = 1, useBiometric = true, updatedAt = 10))
        tv.lists.addItem(CustomListInfo("b", "here", "Two", "", "two", "", "source"))
        tv.items.insertSourceOrder(SourceOrder("order", "Order", 1))
        tv.items.insertIncognitoSource(IncognitoSource("secret", "Secret", isIncognito = true, updatedAt = 10))
        val parts = ZipFile(save()).use { zip ->
            listOf("lists.json", "source_order.json", "incognito_sources.json").map { part ->
                part to zip.getInputStream(zip.getEntry(part)).readBytes().decodeToString().dropLast(1) + """,{"broken":"""
            }
        }
        val file = test.write("broken.zip", *parts.toTypedArray())
        tv.lists.softDeleteCustomListItem("gone", 20)
        tv.lists.softDeleteCustomListInfo("a", 20)
        tv.lists.updateCustomListItem(CustomListItem("here", "Sunny days", time = 1, updatedAt = 5))
        tv.lists.softDeleteCustomListInfo("b", 20)
        tv.items.updateSourceOrder(SourceOrder("order", "Order", 1, updatedAt = 20, isDeleted = true))
        tv.items.updateIncognitoSource(IncognitoSource("secret", "Secret", isIncognito = false, updatedAt = 5))
        val before = tv.rows()
        assertEquals(setOf("Lists", "Source order", "Incognito sources"), restore(file, parts.map { it.first }.toSet()).toSet())
        assertEquals(before, tv.rows())
    }

    @Test
    fun the_same_file_twice() = runBlocking {
        test.isSignedIn = true
        tv.items.insertFavorite(favorite("show", updatedAt = 10))
        tv.items.insertIncognitoSource(IncognitoSource("secret", "Secret", isIncognito = true, updatedAt = 10))
        tv.lists.createList(CustomListItem("list", "Rainy days", time = 1))
        tv.lists.addItem(CustomListInfo("a", "list", "One", "", "one", "", "source"))
        tv.lists.addItem(CustomListInfo("b", "list", "Two", "", "two", "", "source"))
        val file = save()
        tv.items.softDeleteFavorite("show", 20)
        tv.lists.softDeleteCustomListInfo("a", 20)
        tv.items.deleteIncognitoSource("secret")
        assertEquals(emptyList<String>(), restore(file))
        val once = tv.rows()
        assertEquals(2, once.getValue("titles in lists").size)
        assertEquals(emptyList<String>(), restore(file))
        assertEquals(once, tv.rows())
    }

    @Test
    fun from_a_phone_backup() = runBlocking {
        val phone = TestDevice(
            temporary.newFolder("phone"),
            extra = { listOf(BackupSettingsProcessor(), NewSettingsBackupProcessor(it.settings)) },
        )
        try {
            phone.items.insertFavorite(favorite("show"))
            phone.notes.upsertNote(NoteItem("show", "Title", "Good", timestamp = 1))
            phone.settings.preferences.updateData { it.copy(themeSetting = SystemThemeMode.Day) }
            val file = File(test.folder().apply { mkdirs() }, "backup.zip")
            phone.backup.createBackup(file.forBackup(), setOf("favorites.json", "notes.json", "lists.json", "settings", "backupsettings.json")) {}

            val contents = test.restore.contents(file)
            assertEquals(mapOf("favorites.json" to 1, "notes.json" to 1, "lists.json" to 0), contents.counts)
            assertTrue(contents.hasOthers)
            assertEquals(emptyList<String>(), restore(file, contents.counts.keys + "settings" + "backupsettings.json"))
            assertEquals(listOf("show"), tv.items.getAllFavoritesSync().map { it.url })
            assertEquals("Good", tv.notes.getNoteByUrl("show")!!.content)
            assertEquals(0, tv.forbidden.restored)
            assertEquals(SystemThemeMode.FollowSystem, tv.settings.preferences.data.first().themeSetting)
        } finally {
            phone.close()
        }
    }

    @Test
    fun what_is_in_a_file() = runBlocking {
        val file = test.write(
            "a.zip",
            "favorites.json" to """[{"title":"T","description":"","url":"u","imageUrl":"","source":"s"},
                {"title":"T","description":"","url":"v","imageUrl":"","source":"s","isDeleted":true}]""",
            "lists.json" to """[{"item":{"uuid":"a","name":"A"},"list":[]},{"item":{"uuid":"b","name":"B","isDeleted":true},"list":[]}]""",
            "notes.json" to "not a list",
            TV_SETTINGS_KEY to "{}",
        )
        val contents = test.restore.contents(file)
        assertEquals(1, contents.counts["favorites.json"])
        assertEquals(1, contents.counts["lists.json"])
        assertTrue("notes.json" in contents.counts)
        assertNull(contents.counts["notes.json"])
        assertTrue(TV_SETTINGS_KEY in contents.counts)
        assertFalse(contents.hasOthers)

        file.writeText("not a zip")
        assertEquals(BackupContents(emptyMap(), hasOthers = false), test.restore.contents(file))
        file.delete()
        assertEquals(BackupContents(emptyMap(), hasOthers = false), test.restore.contents(file))
    }

    @Test
    fun one_bad_part() = runBlocking {
        val file = test.write(
            "a.zip",
            "notes.json" to """[{"itemUrl":"u","itemTitle":"T","content":"cut o""",
            "favorites.json" to """[{"title":"T","description":"","url":"u","imageUrl":"","source":"s"}]""",
        )
        assertEquals(listOf("Notes"), restore(file, setOf("notes.json", "favorites.json")))
        assertEquals(listOf("u"), tv.items.getAllFavoritesSync().map { it.url })
        assertEquals(emptyList<NoteItem>(), tv.notes.getAllNotesSync())
    }
}
