package com.programmersbox.animeworldtv.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.ai.TestAi
import com.programmersbox.animeworldtv.data.BackupPlace
import com.programmersbox.animeworldtv.downloads.TestDrives
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.moodtags.Moods
import com.programmersbox.kmpuiviews.presentation.Screen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
class ListScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val library by lazy { LibraryFixture(compose) }
    private val lists get() = library.lists

    private fun control(text: String) = library.control(text)
    private fun assertFocused(text: String) = library.assertFocused(text)
    private fun ok() = compose.press(Key.DirectionCenter)

    /** Shows the page of "Rainy days", opened from its card. */
    private fun open(vararg titles: String, installed: Boolean = true) {
        if (installed) library.install(library.hoshi, library.kitsune)
        lists.put("Rainy days", *titles)
        library.show()
        library.openLists()
        compose.press(Key.DirectionDown)
        ok()
    }

    /** Goes to one of the page's buttons and presses it. */
    private fun openAction(text: String) {
        control(text).requestFocus()
        ok()
    }

    private fun goDownTo(text: String) {
        repeat(40) {
            if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()) return
            compose.press(Key.DirectionDown)
        }
        assertFocused(text)
    }

    private val drives by lazy { TestDrives() }

    private fun waitForBanner(title: String) =
        compose.runUntil { library.notifier.banners.value.any { it.title == title } }

    private fun assertOnlyLibraryIsOpen() {
        assertEquals(TvDestination.Library.key, library.navigation.backStack.last())
        library.control("Lists").assertExists()
    }

    private fun assertNothingShows(vararg texts: String) = texts.forEach {
        compose.onNode(hasText(it, substring = true)).assertDoesNotExist()
    }

    @Test
    fun a_list_shows_all_of_its_titles() {
        open(*Array(25) { "Show ${"%02d".format(it)}" })
        compose.onNodeWithText("Rainy days").assertIsDisplayed()
        compose.onNodeWithText("25 titles").assertIsDisplayed()
        assertTrue(compose.onNodeWithText("25 titles").getBoundsInRoot().right <= 912.dp)
        // The newest comes first
        assertFocused("Show 24")
        compose.press(Key.DirectionDown, times = 3)
        assertFocused("Show 03")
        compose.press(Key.DirectionRight)
        assertFocused("Show 02")

        ok()
        assertEquals(listOf("Show 02 from Hoshi Stream"), library.opened)
        compose.pressBack()
        assertFocused("Show 02")

        compose.hold(Key.DirectionCenter)
        listOf("Details", "Add to favorites", "Add to list").forEach { control(it).assertExists() }
        goDownTo("Remove from this list")
        ok()
        assertEquals(24, lists.urls("Rainy days").size)
        assertFalse("Show 02" in lists.urls("Rainy days"))
        compose.onNodeWithText("24 titles").assertExists()
        assertFocused("Show 01")
    }

    @Test
    fun a_list_with_covers_of_another_size() {
        open(*Array(25) { "Show ${"%02d".format(it)}" })
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Show 10")
        listOf(TvCardSize.Large to "Show 04", TvCardSize.Small to "Show 02").forEach { (size, below) ->
            library.cardSize = size
            compose.waitForIdle()
            assertFocused("Show 10")
            compose.press(Key.DirectionDown)
            assertFocused(below)
            compose.press(Key.DirectionUp)
            assertFocused("Show 10")
        }
    }

    @Test
    fun a_title_that_is_on_the_list_twice_shows_once() {
        open("Ember", "Ember", "Harbor")
        compose.onNodeWithText("2 titles").assertExists()
        assertFocused("Harbor")
        compose.press(Key.DirectionRight)
        compose.hold(Key.DirectionCenter)
        goDownTo("Remove from this list")
        ok()
        assertEquals(listOf("Harbor"), lists.urls("Rainy days"))
        assertFocused("Harbor")
    }

    @Test
    fun a_list_is_exported() {
        library.storage = drives.context
        library.phones.value = listOf(BackupPlace.Phone("a", "Pixel 9"))
        open("Ember", "Harbor")
        openAction("Export")
        compose.onNodeWithText("Export “Rainy days”").assertExists()
        goDownTo("SanDisk USB drive")
        ok()
        waitForBanner("The list was exported")
        assertFocused("Export")
        // As the phone's own files
        val file = File(drives.usb, "Backups/Rainy days.json")
        val exported = Json.decodeFromString<List<CustomList>>(file.readText()).single()
        assertEquals("Rainy days" to listOf("Ember", "Harbor"), exported.item.name to exported.list.map { it.url })

        openAction("Export")
        goDownTo("Pixel 9")
        ok()
        compose.runUntil { library.sent.isNotEmpty() }
        assertEquals("Rainy days.json", library.sent.single().first)

        // Locked while the page still shows it: nothing of it leaves the TV
        val before = File(drives.usb, "Backups").list()!!.toList()
        lists.lock("Rainy days")
        compose.waitForIdle()
        assertOnlyLibraryIsOpen()
        assertEquals(before, File(drives.usb, "Backups").list()!!.toList())
    }

    @Test
    fun a_title_gives_the_list_its_cover() {
        library.install(library.hoshi)
        lists.all.update {
            listOf(CustomList(CustomListItem("id", "Rainy days"), listOf("Ember", "Harbor").map {
                CustomListInfo(uuid = "id", title = it, description = "", url = it, imageUrl = "https://hoshi.example/$it.jpg", source = "hoshi")
            }))
        }
        library.show()
        library.openLists()
        compose.press(Key.DirectionDown)
        ok()
        control("Harbor").requestFocus()
        compose.hold(Key.DirectionCenter)
        goDownTo("Use as the list's cover")
        ok()
        compose.waitForIdle()
        assertEquals("https://hoshi.example/Harbor.jpg", lists.all.value.single().item.coverImageUrl)
        assertFocused("Harbor")

        compose.hold(Key.DirectionCenter)
        goDownTo("Don't use as the list's cover")
        ok()
        compose.waitForIdle()
        assertEquals("", lists.all.value.single().item.coverImageUrl)
    }

    @Test
    fun removing_the_last_title_keeps_focus() {
        open("Ember")
        compose.hold(Key.DirectionCenter)
        goDownTo("Remove from this list")
        ok()
        compose.onNodeWithText("Nothing on this list yet").assertIsDisplayed()
        assertFocused("Browse titles")
        ok()
        assertEquals(TvDestination.Browse.key, library.navigation.backStack.last())
    }

    @Test
    fun list_actions() {
        library.install(library.hoshi, library.kitsune)
        fun title(name: String, source: String, added: Long) = CustomListInfo(
            uuid = "id", title = name, description = "", url = name, imageUrl = "", source = source, createdAt = added,
        )
        val titles = listOf(title("Birch", "kitsune", 3), title("Cedar", "hoshi", 2), title("Amber", "kitsune", 1))
        lists.all.update { listOf(CustomList(CustomListItem("id", "Rainy days", description = "For the couch"), titles)) }
        library.show()
        library.openLists()
        compose.press(Key.DirectionDown)
        ok()
        fun order() = titles.map { it.title }.sortedBy { control(it).getBoundsInRoot().left }
        assertEquals(listOf("Birch", "Cedar", "Amber"), order())

        openAction("Rename")
        val field = compose.onNode(hasSetTextAction())
        field.assert(hasText("Rainy days"))
        field.performTextReplacement(" ")
        field.performImeAction()
        compose.waitForIdle()
        compose.onNodeWithText("Type a name first.").assertExists()
        field.performTextReplacement("Stormy days")
        field.performImeAction()
        compose.waitForIdle()
        compose.onNodeWithText("Stormy days").assertIsDisplayed()
        lists.all.value.single().item.run { assertEquals("Stormy days" to "For the couch", name to description) }
        assertFocused("Rename")

        openAction("Sort: Recently added")
        assertFocused("Recently added")
        compose.press(Key.DirectionDown)
        assertFocused("Title")
        ok()
        assertFocused("Sort: Title")
        assertEquals(listOf("Amber", "Birch", "Cedar"), order())
        ok()
        goDownTo("Source")
        ok()
        assertEquals(listOf("Cedar", "Amber", "Birch"), order())

        openAction("Moods")
        assertFocused("cozy")
        ok()
        control("cozy").assertIsOn()
        compose.press(Key.DirectionDown)
        control("wholesome").assertIsOff()
        ok()
        compose.pressBack()
        assertFocused("Moods: 2")
        ok()
        assertFocused("cozy")
        ok()
        control("cozy").assertIsOff()
        compose.pressBack()
        assertEquals("""["wholesome"]""", library.listMoods.value.single().moods)

        openAction("Delete list")
        compose.onNodeWithText("Delete “Stormy days”?").assertExists()
        assertFocused("Cancel")
        ok()
        assertEquals(1, lists.all.value.size)
        assertFocused("Delete list")
        ok()
        goDownTo("Delete")
        ok()
        assertEquals(emptyList<CustomList>(), lists.all.value)
        assertEquals(0, library.listMoods.value.size)
        assertOnlyLibraryIsOpen()
        assertFocused("Lists")
    }

    @Test
    fun a_list_that_gets_locked_closes() {
        open("Ember")
        lists.lock("Rainy days")
        compose.waitForIdle()
        assertOnlyLibraryIsOpen()
        assertNothingShows("Rainy days", "Ember")
        assertFocused("Lists")
    }

    @Test
    fun a_list_that_gets_deleted_closes() {
        open("Ember")
        lists.delete("Rainy days")
        compose.waitForIdle()
        assertOnlyLibraryIsOpen()
        assertFocused("Lists")
    }

    /** Opens each of the page's panels, locks the list, and looks at the very next frames. */
    private fun lockUnder(openPanel: () -> Unit, vararg texts: String) {
        openPanel()
        texts.forEach { assertTrue(it, compose.onAllNodes(hasText(it, substring = true)).fetchSemanticsNodes().isNotEmpty()) }
        val before = lists.all.value.single()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { lists.lock("Rainy days") }
        compose.waitForIdle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        // Not even while the panel would slide away and the page would fade
        assertNothingShows("Rainy days", "Ember", *texts)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertOnlyLibraryIsOpen()
        assertFocused("Lists")
        assertEquals(before.copy(item = before.item.copy(useBiometric = true)), lists.all.value.single())
    }

    @Test
    fun locking_closes_the_name_panel() {
        open("Ember")
        lockUnder({ openAction("Rename") }, "Rename list")
    }

    @Test
    fun locking_closes_the_moods_panel() {
        open("Ember")
        lockUnder({ openAction("Moods") }, "cozy")
    }

    @Test
    fun locking_closes_the_delete_panel() {
        open("Ember")
        lockUnder({ openAction("Delete list") }, "Delete “Rainy days”?")
    }

    @Test
    fun locking_closes_the_menu_of_a_title() {
        open("Ember")
        lockUnder({ compose.hold(Key.DirectionCenter) }, "Remove from this list")
    }

    @Test
    fun locking_closes_add_to_list() {
        open("Ember")
        lockUnder({
            compose.hold(Key.DirectionCenter)
            goDownTo("Add to list")
            ok()
        }, "Add to list")
    }

    @Test
    fun locking_closes_the_code_of_a_title() {
        open("Ember")
        lockUnder({
            compose.hold(Key.DirectionCenter)
            goDownTo("Open on phone")
            ok()
        }, "Open on phone", "Scan with AnimeWorld")
    }

    // The source is still loading, so its title waits on a page of its own
    @Test
    fun locking_stops_a_title_that_is_opening() {
        open("Ember", installed = false)
        lockUnder({ ok() }, "Cancel")
        library.install(library.hoshi)
        compose.waitForIdle()
        assertEquals(emptyList<String>(), library.opened)
    }

    @Test
    fun a_list_that_gets_locked_under_details_closes_on_the_way_back() {
        open("Ember")
        ok()
        lists.lock("Rainy days")
        compose.waitForIdle()
        // The title was opened by the user, so it stays
        assertEquals(Screen.DetailsScreen.Details::class, library.navigation.backStack.last()::class)

        compose.pressBack()
        assertOnlyLibraryIsOpen()
        assertNothingShows("Rainy days", "Ember")
        assertFocused("Lists")
    }

    @Test
    fun the_key_of_a_locked_or_missing_list_shows_nothing() {
        lists.put("Private", "Ember", locked = true)
        library.favorites.value = library.shows(1)
        library.show()
        compose.mainClock.autoAdvance = false
        listOf("Private", "missing").forEach { uuid ->
            compose.runOnUiThread { library.navigation.navigate(Screen.CustomListScreen.CustomListItem(uuid)) }
            repeat(40) {
                compose.mainClock.advanceTimeByFrame()
                assertNothingShows("Private", "Ember", "Rename", "Delete list")
            }
            assertEquals(TvDestination.Library.key, library.navigation.backStack.last())
        }
        compose.mainClock.autoAdvance = true
        assertFocused("Favorites")
    }

    // A panel acts on what the database has, because the page hears about a change a moment later
    @Test
    fun nothing_changes_a_locked_or_deleted_list() {
        lists.put("Rainy days", "Ember")
        lists.lock("Rainy days")
        val before = lists.all.value
        fun edit(change: suspend ListEditor.() -> Unit) = runBlocking { ListEditor("Rainy days", lists.repository, library.moodsOfLists).change() }
        edit { rename("Other") }
        edit { remove("Ember") }
        edit { toggleMood("cozy") }
        edit { delete() }
        assertEquals(before, lists.all.value)
        assertEquals(0, library.listMoods.value.size)

        lists.delete("Rainy days")
        edit { rename("Other") }
        assertEquals(emptyList<CustomList>(), lists.all.value)
    }

    @Test
    fun names_from_a_model() {
        val ai = TestAi(AiFeature.ListNames to "Storm watch\nWet boots\nGrey skies")
        ai.gate = CompletableDeferred()
        library.aiText = ai
        open("Ember", "Harbor", "Lantern")
        openAction("Rename")
        assertTrue(ai.prompts.isEmpty())
        goDownTo("Suggest names")
        ok()
        compose.runUntil { ai.prompts.isNotEmpty() }
        assertFocused("Thinking…")
        ai.gate!!.complete(Unit)
        library.waitFor(hasText("Wet boots"))
        assertFocused("Suggest names")
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Wet boots")
        ok()
        compose.onNode(hasSetTextAction()).assert(hasText("Wet boots"))
        assertEquals("Rainy days", lists.all.value.single().item.name)
        compose.press(Key.DirectionUp, times = 3)
        library.waitForFocus("Rename")
        ok()
        compose.runUntil { lists.all.value.single().item.name == "Wet boots" }
    }

    @Test
    fun closing_the_panel_stops_the_names() {
        val ai = TestAi()
        ai.gate = CompletableDeferred()
        library.aiText = ai
        open("Ember", "Harbor", "Lantern")
        openAction("Rename")
        goDownTo("Suggest names")
        ok()
        compose.runUntil { ai.prompts.isNotEmpty() }
        compose.pressBack()
        compose.runUntil { ai.stopped.get() == 1 }
        assertFocused("Rename")
    }

    @Test
    fun moods_from_a_model() {
        val ai = TestAi(AiFeature.ListMoods to Moods.builtIn.first())
        library.aiText = ai
        open("Ember", "Harbor", "Lantern")
        openAction("Moods")
        goDownTo("Suggest moods")
        ok()
        compose.runUntil { library.listMoods.value.isNotEmpty() }
        library.waitFor(hasText("Moods: 1"))
        library.waitForFocus("Added: ${Moods.builtIn.first()}")
        // Another OK changes nothing
        ok()
        compose.waitForIdle()
        assertEquals(listOf(Moods.builtIn.first()), library.moodsOf("Rainy days"))
    }

    @Test
    fun closing_the_panel_stops_the_moods() {
        val ai = TestAi()
        ai.gate = CompletableDeferred()
        library.aiText = ai
        open("Ember", "Harbor", "Lantern")
        openAction("Moods")
        goDownTo("Suggest moods")
        ok()
        compose.runUntil { ai.prompts.isNotEmpty() }
        compose.pressBack()
        compose.runUntil { ai.stopped.get() == 1 }
        assertFocused("Moods")
    }

    @Test
    fun moods_that_a_model_does_not_find() {
        library.aiText = TestAi(AiFeature.ListMoods to "nothing of the kind")
        open("Ember", "Harbor", "Lantern")
        openAction("Moods")
        goDownTo("Suggest moods")
        ok()
        waitForBanner("Couldn't suggest moods")
        assertFocused("Suggest moods")
    }

    @Test
    fun a_list_with_an_incognito_title_is_not_sent_to_a_model() {
        val ai = TestAi()
        library.aiText = ai
        library.hide("Harbor")
        lists.put("Rainy days", *listOf("Ember", "Harbor", "Lantern").map { "https://hoshi.example/$it" }.toTypedArray())
        library.install(library.hoshi, library.kitsune)
        library.show()
        library.openLists()
        compose.press(Key.DirectionDown)
        ok()
        assertNoAiPanels()
        assertEquals(emptyList<String>(), ai.prompts)
    }

    @Test
    fun without_a_model_there_is_nothing_of_it() {
        open("Ember", "Harbor", "Lantern")
        assertNoAiPanels()
    }

    private fun assertNoAiPanels() {
        openAction("Rename")
        compose.waitForIdle()
        assertNothingShows("Suggest names")
        compose.pressBack()
        openAction("Moods")
        compose.press(Key.DirectionDown, times = 40)
        assertNothingShows("Suggest moods")
    }
}
