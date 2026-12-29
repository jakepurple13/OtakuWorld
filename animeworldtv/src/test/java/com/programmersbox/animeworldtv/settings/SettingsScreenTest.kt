package com.programmersbox.animeworldtv.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.about.testUpdates
import com.programmersbox.animeworldtv.account.testSignIn
import com.programmersbox.animeworldtv.ai.TvAi
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.link.LinkedPhone
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.link.LinkedPhonesKey
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.ignoreSslSetting
import com.programmersbox.animeworldtv.player.testUpscaling
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.shell.TvShell
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.domain.TranslationModel
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.kmpuiviews.domain.aimodel.DeviceSpecs
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class SettingsScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val restoration = StateRestorationTester(compose)
    private val actions = Navigation3Actions(TvHome)
    private val phones = LinkedPhones(TestPreferences().let { store -> { store } })
    private val itemDao = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ItemDao::class.java)) { self, method, args ->
        when (method.name) {
            "getAllIncognitoSources" -> flowOf(emptyList<Any>())
            "equals" -> self === args[0]
            else -> error(method.name)
        }
    } as ItemDao
    private val koin by lazy {
        koinApplication {
            modules(
                module {
                    single<InAppNotifier> { DefaultInAppNotifier() }
                    single { DataStoreHandling() }
                    single { testUpscaling() }
                    single { TvAi(DeviceSpecs(0, runsLocalModels = false)) {} }
                    single<TranslationModelHandler> {
                        object : TranslationModelHandler {
                            override val isAvailable = false
                            override val models = MutableStateFlow(emptyList<TranslationModel>())
                            override suspend fun refresh() = Unit
                            override fun download(code: String) = Unit
                            override fun cancelDownload(code: String) = Unit
                            override suspend fun delete(codes: Set<String>) = Unit
                        }
                    }
                    single { SourceRepository() }
                    single { testUpdates { null } }
                    single {
                        NewSettingsHandling(object : DataStore<Settings> {
                            override val data = flowOf(SettingsSerializer().defaultValue)
                            override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
                        })
                    }
                    single { phones }
                    single { testSignIn() }
                    single { itemDao }
                    single { testFavorites(itemDao, get(), compose.activity) }
                }
            )
        }
    }

    /** The rows of the sections, by the name of each. */
    private val names = mutableStateMapOf(
        SettingsSection.Account to listOf("Sync", "Phones"),
        SettingsSection.Sources to List(15) { "Source $it" },
        SettingsSection.Player to listOf("Style"),
        SettingsSection.Data to listOf("Back up", "Restore"),
    )
    private var size by mutableStateOf("Large")

    /** Opens the panel of the Data section, as work that ends does. */
    private var askLater by mutableStateOf(false)
    private var status by mutableStateOf("fine")

    /** Every section whose rows were made. */
    private val opened = mutableListOf<SettingsSection>()
    private val closed = mutableListOf<SettingsSection>()
    private val calls = mutableListOf<String>()

    private inner class TestSection(private val section: SettingsSection) : SectionContent {
        @Composable
        override fun state() = "${section.name} is $status"

        @Composable
        override fun Content(modifier: Modifier) {
            var asked by remember { mutableStateOf<String?>(null) }
            DisposableEffect(Unit) {
                opened += section
                onDispose { closed += section }
            }
            SettingsRows(
                names.getValue(section).map { name ->
                    if (name == "Size") {
                        return@map ChoiceRow(name, name, options = listOf("Small", "Normal", "Large"), selected = size, label = { it }) { size = it }
                    }
                    OpenRow(name, name) {
                        calls += name
                        if (name == "Restore") asked = name
                        if (name == "Phones") actions.navigate(LinkedPhonesKey)
                    }
                },
                modifier,
            )
            if (section == SettingsSection.Data) {
                TvPanel(
                    visible = askLater,
                    title = "Done",
                    subtitle = null,
                    items = listOf(TvPanelItem("keep", "Keep") {}, TvPanelItem("replace", "Replace", selected = true) {}),
                    onDismiss = { askLater = false },
                )
            }
            TvPanel(
                visible = asked != null,
                title = "Restore?",
                subtitle = null,
                items = listOf(TvPanelItem("no", "Cancel") {}),
                onDismiss = { asked = null },
            )
        }
    }

    private fun testSections(): Map<SettingsSection, SectionContent> = names.keys.associateWith { TestSection(it) }

    @Before
    fun newPreferences() {
        otakuDataStore = TestPreferences()
    }

    @Composable
    private fun Page(name: String) {
        val memory = rememberTvFocusMemory()
        TvButton(name, onClick = {}, modifier = Modifier.focusMemory(memory, name))
        RestoreFocus(memory, listOf(name), name)
    }

    // Without the menu, which would take focus when nothing else has it
    @Test
    fun android_does_not_move_focus_to_the_left_when_the_rows_go() {
        val sections = testSections()
        compose.setContent { KoinIsolatedContext(koin) { TvTheme { SettingsScreen(sections) } } }
        compose.press(Key.DirectionDown, times = 3)
        compose.press(Key.DirectionRight)
        row("Back up").assertIsFocused()
        names[SettingsSection.Data] = emptyList()
        settle()
        section(SettingsSection.Data).assertIsSelected()
        SettingsSection.entries.filter { it in sections }.forEach { section(it).assertIsNotFocused() }

        // Nor when something asks for it
        section(SettingsSection.Account).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        section(SettingsSection.Data).assertIsSelected()
        names[SettingsSection.Data] = listOf("Restore")
        settle()
        row("Restore").assertIsFocused()
    }

    @Test
    fun a_section_that_is_no_longer_there() {
        var sections by mutableStateOf(testSections())
        restoration.setContent { KoinIsolatedContext(koin) { TvTheme { SettingsScreen(sections) } } }
        compose.press(Key.DirectionDown, times = 3)
        compose.press(Key.DirectionRight)
        row("Back up").assertIsFocused()
        sections = sections - SettingsSection.Data
        settle()
        row("Sync").assertIsFocused()
        restoration.emulateSavedInstanceStateRestore()
        settle()
        row("Sync").assertIsFocused()
        compose.press(Key.DirectionLeft)
        section(SettingsSection.Account).assertIsFocused()
    }

    private fun show(sections: Map<SettingsSection, SectionContent> = testSections()) {
        actions.homeScreenNavigate(Screen.Settings)
        val pages = entryProvider<NavKey> {
            entry<TvHome> { Page("Home page") }
            entry<Screen.Settings> { SettingsScreen(sections) }
            entry<LinkedPhonesKey> { Page("Phones page") }
            entry<SubtitleStyleKey> { Page("Subtitles page") }
        }
        restoration.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNav3Actions provides actions) {
                    TvTheme { TvShell(actions, EpisodeLoader(), pages) }
                }
            }
        }
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun section(section: SettingsSection) = row(section.title)
    private fun waitForFocus(text: String) = compose.runUntil {
        compose.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().isNotEmpty()
    }

    /** Until the rows of the section with focus are there. */
    private fun settle() {
        compose.mainClock.advanceTimeBy(150)
        compose.waitForIdle()
    }

    // region Two panes

    @Test
    fun only_sections_with_rows_are_shown() {
        show()
        section(SettingsSection.Account).assertIsFocused().assert(hasText("Account is fine"))
        section(SettingsSection.Data).assertExists()
        section(SettingsSection.Privacy).assertDoesNotExist()
        section(SettingsSection.About).assertDoesNotExist()
    }

    @Test
    fun the_right_pane_follows_the_left() {
        show()
        row("Sync").assertExists()
        compose.press(Key.DirectionDown)
        section(SettingsSection.Sources).assertIsFocused()
        settle()
        row("Source 0").assertExists()
        row("Sync").assertDoesNotExist()
        compose.press(Key.DirectionDown)
        settle()
        row("Style").assertExists()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun right_and_left_move_between_panes() {
        show()
        compose.press(Key.DirectionRight)
        row("Sync").assertIsFocused()
        compose.press(Key.DirectionDown)
        row("Phones").assertIsFocused()
        compose.press(Key.DirectionLeft)
        section(SettingsSection.Account).assertIsFocused()

        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)
        row("Source 0").assertIsFocused()
        // To its own section, not to the one that is beside the row
        compose.press(Key.DirectionDown, times = 12)
        compose.press(Key.DirectionLeft)
        section(SettingsSection.Sources).assertIsFocused()

        compose.press(Key.DirectionUp)
        // OK steps into the rows too
        compose.press(Key.DirectionCenter)
        row("Phones").assertIsFocused()
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)
        row("Source 12").assertIsFocused()
    }

    @Test
    fun up_and_down_stay_in_their_pane() {
        show()
        compose.press(Key.DirectionDown, times = 6)
        section(SettingsSection.Data).assertIsFocused()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionUp, times = 3)
        row("Back up").assertIsFocused()
        compose.press(Key.DirectionDown, times = 5)
        row("Restore").assertIsFocused()
    }

    @Test
    fun down_from_the_last_section_does_not_go_to_a_row() {
        show(mapOf(SettingsSection.Sources to TestSection(SettingsSection.Sources)))
        compose.press(Key.DirectionDown, times = 3)
        section(SettingsSection.Sources).assertIsFocused()
    }

    @Test
    fun rows_that_are_read_again_do_not_move_to_another_section() {
        show()
        compose.press(Key.DirectionDown, times = 3)
        compose.press(Key.DirectionRight)
        names[SettingsSection.Data] = emptyList()
        settle()
        names[SettingsSection.Data] = listOf("Restore")
        settle()
        row("Restore").assertIsFocused()
    }

    @Test
    fun back_goes_left_first() {
        show()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)
        compose.pressBack()
        section(SettingsSection.Sources).assertIsFocused()
        assertEquals(listOf(TvHome, Screen.Settings), actions.backStack.toList())
        compose.pressBack()
        assertEquals(listOf(TvHome), actions.backStack.toList())
        row("Home page").assertIsFocused()
    }

    @Test
    fun left_from_a_section_opens_the_menu_and_right_returns() {
        show()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionLeft)
        row("Settings").assertIsFocused()
        compose.press(Key.DirectionRight)
        section(SettingsSection.Sources).assertIsFocused()
    }

    // endregion

    @Test
    fun the_key_that_leads_into_the_rows_changes_nothing() {
        var steps = 0
        val section = object : SectionContent {
            @Composable
            override fun state() = null

            @Composable
            override fun Content(modifier: Modifier) = SettingsRows(listOf(StepRow("step", "Size", value = "$steps") { steps++ }), modifier)
        }
        show(mapOf(SettingsSection.Player to section))
        compose.onNode(isRoot()).performKeyInput { keyDown(Key.DirectionRight) }
        compose.waitForIdle()
        row("Size").assertIsFocused()
        compose.onNode(isRoot()).performKeyInput {
            advanceEventTime(1_000)
            keyUp(Key.DirectionRight)
        }
        compose.waitForIdle()
        assertEquals(0, steps)
        compose.press(Key.DirectionRight)
        assertEquals(1, steps)
        // Back leaves a row that keeps Left
        compose.pressBack()
        section(SettingsSection.Player).assertIsFocused()
    }

    // region Panels while focus is on the left

    private fun assertFocused(text: String) = compose.onNode(isFocused()).assertTextEquals(text)

    @Test
    fun a_choice_pressed_by_a_screen_reader() = pressWithoutFocus { performSemanticsAction(SemanticsActions.OnClick) }

    @Test
    fun a_choice_pressed_by_an_air_mouse() = pressWithoutFocus { performMouseInput { click() } }

    private fun pressWithoutFocus(press: SemanticsNodeInteraction.() -> Unit) {
        names[SettingsSection.Account] = listOf("Sync", "Size")
        show()
        section(SettingsSection.Account).assertIsFocused()
        row("Size").press()
        compose.waitForIdle()
        assertFocused("Large")
        compose.press(Key.DirectionLeft)
        assertFocused("Large")
        compose.press(Key.DirectionUp)
        assertFocused("Normal")
        compose.pressBack()
        row("Size").assertIsFocused()
        assertEquals("Large", size)
        compose.press(Key.DirectionLeft)
        section(SettingsSection.Account).assertIsFocused()
    }

    @Test
    fun a_panel_that_opens_after_the_user_went_left() {
        show()
        compose.press(Key.DirectionDown, times = 3)
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionLeft)
        section(SettingsSection.Data).assertIsFocused()
        askLater = true
        compose.waitForIdle()
        assertFocused("Replace")
        compose.press(Key.DirectionLeft)
        assertFocused("Replace")
        compose.pressBack()
        section(SettingsSection.Data).assertIsFocused()
        assertEquals(listOf(TvHome, Screen.Settings), actions.backStack.toList())
    }

    // endregion

    // region Work

    @Test
    fun a_fast_way_through_the_sections_opens_none_of_them() {
        show()
        compose.mainClock.autoAdvance = false
        repeat(3) {
            compose.onNode(isRoot()).performKeyInput { pressKey(Key.DirectionDown) }
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.autoAdvance = true
        settle()
        section(SettingsSection.Data).assertIsFocused()
        row("Restore").assertExists()
        assertEquals(listOf(SettingsSection.Account, SettingsSection.Data), opened)
        assertEquals(listOf(SettingsSection.Account), closed)
    }

    @Test
    fun right_does_not_wait_for_the_section_to_open() {
        show()
        compose.mainClock.autoAdvance = false
        listOf(Key.DirectionDown, Key.DirectionRight).forEach { key ->
            compose.onNode(isRoot()).performKeyInput { pressKey(key) }
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        row("Source 0").assertIsFocused()
    }

    @Test
    fun a_page_above_stops_the_section() {
        show()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        row("Phones page").assertIsFocused()
        assertEquals(opened, closed)
    }

    // endregion

    // region Coming back

    @Test
    fun opening_a_page_and_back() {
        show()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        row("Phones page").assertIsFocused()
        compose.pressBack()
        row("Phones").assertIsFocused()
        compose.pressBack()
        section(SettingsSection.Account).assertIsFocused()
    }

    @Test
    fun a_panel_and_back() {
        show()
        compose.press(Key.DirectionDown, times = 3)
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        row("Cancel").assertIsFocused()
        compose.press(Key.DirectionLeft)
        row("Cancel").assertIsFocused()
        compose.pressBack()
        row("Restore").assertIsFocused()
        compose.press(Key.DirectionLeft)
        section(SettingsSection.Data).assertIsFocused()
    }

    @Test
    fun the_page_is_built_again() {
        show()
        compose.press(Key.DirectionDown)
        settle()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        section(SettingsSection.Sources).assertIsFocused()
        row("Source 0").assertExists()

        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionDown, times = 12)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        row("Source 12").assertIsFocused()
        compose.press(Key.DirectionLeft)
        section(SettingsSection.Sources).assertIsFocused()
    }

    // endregion

    // region Rows that change

    @Test
    fun the_focused_row_goes_away() {
        show()
        compose.press(Key.DirectionDown, times = 3)
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionDown)
        names[SettingsSection.Data] = listOf("Back up")
        settle()
        row("Back up").assertIsFocused()
        compose.press(Key.DirectionLeft)
        section(SettingsSection.Data).assertIsFocused()
    }

    @Test
    fun rows_that_change_leave_focus_in_the_left_pane() {
        show()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionLeft)
        names[SettingsSection.Account] = listOf("Phones", "Tracking")
        status = "new"
        compose.waitForIdle()
        section(SettingsSection.Account).assertIsFocused().assert(hasText("Account is new"))
        names[SettingsSection.Account] = emptyList()
        compose.waitForIdle()
        section(SettingsSection.Account).assertIsFocused()

        // They are being read when the user goes on
        compose.press(Key.DirectionRight)
        section(SettingsSection.Account).assertIsFocused()
        names[SettingsSection.Account] = listOf("Phones", "Tracking")
        compose.waitForIdle()
        row("Phones").assertIsFocused()
    }

    @Test
    fun somebody_who_goes_on_is_not_pulled_into_late_rows() {
        names[SettingsSection.Account] = emptyList()
        show()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionDown)
        section(SettingsSection.Sources).assertIsFocused()
        compose.press(Key.DirectionUp)
        names[SettingsSection.Account] = listOf("Sync")
        compose.waitForIdle()
        section(SettingsSection.Account).assertIsFocused()
    }

    // endregion

    // region The player's section

    private fun autoplays() = runBlocking { DataStoreHandling().autoplayNextEpisode.get() }

    private fun showPlayer() {
        show(SettingsSections)
        compose.press(Key.DirectionDown, times = 2)
        waitForFocus("Player")
        compose.press(Key.DirectionRight)
        waitForFocus("Player style")
        compose.press(Key.DirectionDown, times = 2)
        waitForFocus("Autoplay next episode")
    }

    @Test
    fun a_value_from_sync_shows() {
        showPlayer()
        row("Autoplay next episode").assertIsOn()
        section(SettingsSection.Player).assert(hasText("Classic"))
        row("Player style").assert(hasText("Classic"))
        runBlocking {
            DataStoreHandling().autoplayNextEpisode.set(false)
            videoPlayerStyle.set(PlayerStyle.Theater)
        }
        compose.runUntil { compose.onAllNodes(hasText("Cinematic")).fetchSemanticsNodes().size == 2 }
        row("Autoplay next episode").assertIsOff().assertIsFocused()
    }

    @Test
    fun subtitles_open_their_page() {
        showPlayer()
        compose.press(Key.DirectionUp)
        row("Subtitles").assertIsFocused()
        compose.press(Key.DirectionCenter)
        assertEquals(SubtitleStyleKey, actions.backStack.last())
        row("Subtitles page").assertIsFocused()
        compose.pressBack()
        row("Subtitles").assertIsFocused()
    }

    @Test
    fun the_switches_change_the_stored_values() {
        showPlayer()
        compose.press(Key.DirectionCenter)
        compose.runUntil { !autoplays() }
        row("Autoplay next episode").assertIsOff()
        compose.press(Key.DirectionCenter, times = 2)
        compose.runUntil { !autoplays() }
        row("Autoplay next episode").assertIsOff()

        compose.press(Key.DirectionDown)
        row("Ignore SSL errors").assertIsFocused().assertIsOn()
        compose.press(Key.DirectionCenter)
        compose.runUntil { runBlocking { !ignoreSslSetting().get() } }
        row("Ignore SSL errors").assertIsOff()
    }

    @Test
    fun leaving_right_after_a_press_still_stores_it() {
        val disk = CompletableDeferred<Unit>()
        val stored = TestPreferences()
        otakuDataStore = object : DataStore<Preferences> by stored {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                disk.await()
                return stored.updateData(transform)
            }
        }
        showPlayer()
        compose.press(Key.DirectionCenter)
        compose.pressBack()
        compose.pressBack()
        row("Home page").assertExists()
        disk.complete(Unit)
        compose.runUntil { !autoplays() }
    }

    // endregion

    @Test
    fun account_and_sources_say_how_many() {
        show(SettingsSections)
        waitForFocus("No linked devices")
        runBlocking { phones.add(LinkedPhone("a", "Pixel 9", "token", "secret", 0)) }
        waitForFocus("1 linked device")
        runBlocking { phones.add(LinkedPhone("b", "Fold", "token", "secret", 0)) }
        waitForFocus("2 linked devices")
        compose.onNodeWithText("No extensions").assertExists()
        assertEquals(Screen.Settings, actions.backStack.last())
    }
}
