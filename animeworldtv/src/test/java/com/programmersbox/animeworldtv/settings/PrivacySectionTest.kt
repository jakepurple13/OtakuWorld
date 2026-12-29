package com.programmersbox.animeworldtv.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.programmersbox.animeworldtv.extensions.FakeSource
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.testUpscaling
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.sections.PlayerSection
import com.programmersbox.animeworldtv.settings.sections.PrivacySection
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.DatabaseBuilder
import com.programmersbox.favoritesdatabase.HistoryDatabase
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.AnalyticsEvent
import com.programmersbox.telemetry.CrashReporter
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.NoOpCrashReporter
import com.programmersbox.telemetry.events.HistoryCleared
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class PrivacySectionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val navigation = Navigation3Actions(TvHome)
    private val notifier = DefaultInAppNotifier()
    private val events = CopyOnWriteArrayList<AnalyticsEvent>()

    /** Whether this build can send anything. */
    private var hasTelemetry = false
    private val settings = NewSettingsHandling(object : DataStore<Settings> {
        override val data = MutableStateFlow(SettingsSerializer().defaultValue)
        override suspend fun updateData(transform: suspend (Settings) -> Settings) = transform(data.value).also { data.value = it }
    })
    private val sources = SourceRepository().apply { setSources(emptyList()) }
    private val incognito = MutableStateFlow(emptyList<IncognitoSource>())
    private val itemDao = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ItemDao::class.java)) { self, method, args ->
        when (method.name) {
            "getAllIncognitoSources" -> incognito
            "equals" -> self === args[0]
            else -> error(method.name)
        }
    } as ItemDao
    private val database by lazy { HistoryDatabase.getInstance(DatabaseBuilder(compose.activity)) }
    private val history by lazy { database.historyDao() }

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
    }

    @After
    fun close() = database.close()

    private fun show(section: SettingsSection = SettingsSection.Privacy) {
        val koin = koinApplication {
            modules(module {
                single { DataStoreHandling() }
                single { settings }
                single { itemDao }
                single { sources }
                single { testFavorites(itemDao, sources, compose.activity) }
                single { history }
                single { testUpscaling() }
                single<InAppNotifier> { notifier }
                single<Analytics> {
                    object : Analytics by NoOpAnalytics {
                        override val isAvailable = hasTelemetry
                        override fun log(event: AnalyticsEvent) {
                            events += event
                        }
                    }
                }
                single<CrashReporter> {
                    object : CrashReporter by NoOpCrashReporter {
                        override val isAvailable = hasTelemetry
                    }
                }
            })
        }
        val content = if (section == SettingsSection.Player) PlayerSection else PrivacySection
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNav3Actions provides navigation) {
                    TvTheme { SettingsScreen(mapOf(section to content)) }
                }
            }
        }
        waitForFocus(section.title)
        compose.press(Key.DirectionRight)
        waitForFocus(if (section == SettingsSection.Player) "Player style" else "Incognito")
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun isFocused(text: String) = compose.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().isNotEmpty()
    private fun waitForFocus(text: String) = compose.runUntil { isFocused(text) }

    private fun goDownTo(text: String) {
        repeat(10) { if (!isFocused(text)) compose.press(Key.DirectionDown) }
        row(text).assertIsFocused()
    }

    private fun waitForValue(title: String, value: String) = compose.runUntil {
        compose.onAllNodes(hasText(title) and hasText(value) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun limit() = runBlocking { DataStoreHandling().historySave.get() }

    @Test
    fun incognito_has_its_page() {
        show()
        // The lock comes later, so nothing speaks of it
        assertEquals("Privacy", SettingsSection.Privacy.title)
        compose.onNode(hasText("lock", substring = true, ignoreCase = true)).assertDoesNotExist()
        row("Privacy").assert(hasText("Nothing is incognito"))
        incognito.value = listOf(
            IncognitoSource("package.ame", "Ame", isIncognito = true),
            IncognitoSource("package.beni", "Beni", isIncognito = false),
            IncognitoSource("https://ame.example/1", "Show", isIncognito = true),
        )
        waitForValue("Privacy", "2 incognito")
        waitForValue("Incognito", "2 incognito")

        // Two that share a switch, which is off while only the second is marked
        fun source(name: String) = KmpSourceInformation(FakeSource("ame"), name, null, "package.$name")
        sources.setSources(listOf(source("ame"), source("other")))
        incognito.value = listOf(IncognitoSource("package.other", "Ame", isIncognito = true))
        waitForValue("Privacy", "Nothing is incognito")
        incognito.update { it + IncognitoSource("package.ame", "Ame", isIncognito = true) }
        waitForValue("Privacy", "1 incognito")
        waitForValue("Incognito", "1 incognito")
        ok()
        assertEquals(Screen.IncognitoScreen, navigation.backStack.last())
    }

    private fun focused() = compose.onNode(isFocused()).fetchSemanticsNode().config[SemanticsProperties.Text].first().text

    /** The rows of the open panel, from the first one. Focus is on the last one afterwards. */
    private fun choices(): List<String> {
        compose.press(Key.DirectionUp, times = 8)
        return generateSequence(focused()) { last ->
            compose.press(Key.DirectionDown)
            focused().takeIf { it != last }
        }.toList()
    }

    @Test
    fun history_limit() {
        show()
        goDownTo("Keep in History")
        // The phone's default
        waitForValue("Keep in History", "50 titles")
        row("Keep in History").assert(hasText("Older titles go the next time you watch something"))
        // Nothing is deleted on the way to another number
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionLeft)
        assertEquals(50, limit())
        compose.press(Key.DirectionRight)
        goDownTo("Keep in History")

        ok()
        waitForFocus("50 titles")
        assertEquals(listOf("No limit", "100 titles", "50 titles", "20 titles", "10 titles", "Nothing"), choices())
        compose.press(Key.DirectionUp, times = 5)
        ok()
        compose.runUntil { limit() == -1 }
        waitForValue("Keep in History", "No limit")
        waitForFocus("Keep in History")
        row("Keep in History").assert(hasText("Older titles stay"))

        ok()
        waitForFocus("No limit")
        compose.press(Key.DirectionDown, times = 5)
        ok()
        compose.runUntil { limit() == 0 }
        waitForValue("Keep in History", "Nothing")
        row("Keep in History").assert(hasText("All of them go the next time you watch something. Continue watching stays."))
    }

    @Test
    fun a_history_limit_of_the_phone_is_one_of_the_choices() {
        runBlocking { DataStoreHandling().historySave.set(37) }
        show()
        goDownTo("Keep in History")
        waitForValue("Keep in History", "37 titles")
        ok()
        waitForFocus("37 titles")
        assertEquals(listOf("No limit", "100 titles", "50 titles", "37 titles", "20 titles", "10 titles", "Nothing"), choices())
    }

    @Test
    fun clear_history() {
        fun recent() = runBlocking { history.getAllRecentlyViewedSync().size }
        fun continuing() = runBlocking { history.getNewestContinueWatching(10).size }
        runBlocking {
            history.insertRecentlyViewed(RecentModel("Lantern", "", "/lantern", "", "ame"))
            history.saveContinueWatching(ContinueWatching("/lantern", "ame", "Lantern", "", "/lantern/1", "Part 1", 1, 10, 0))
            // What was searched for, which the phone's History doesn't have either
            history.insertHistory(HistoryItem(0, "lantern"))
        }
        show()
        goDownTo("Clear history")
        ok()
        waitForFocus("Cancel")
        compose.onNode(hasText("History and Continue watching", substring = true)).assertExists()
        ok()
        waitForFocus("Clear history")
        ok()
        waitForFocus("Cancel")
        compose.pressBack()
        waitForFocus("Clear history")
        assertEquals(listOf(1, 1), listOf(recent(), continuing()))
        assertTrue(events.isEmpty())

        ok()
        waitForFocus("Cancel")
        compose.press(Key.DirectionDown)
        waitForFocus("Clear")
        ok()
        compose.runUntil { notifier.banners.value.map { it.title } == listOf("History was cleared") }
        assertEquals(listOf(0, 0), listOf(recent(), continuing()))
        assertEquals(1, runBlocking { history.getAllHistorySync().size })
        assertEquals(listOf<AnalyticsEvent>(HistoryCleared(HistoryCleared.ALL)), events.toList())
        waitForFocus("Clear history")
    }

    @Test
    fun sharing_is_a_choice() {
        hasTelemetry = true
        runBlocking { DataStoreHandling().sendCrashReports.set(false) }
        show()
        goDownTo("Usage")
        // The phone's default
        row("Usage").assertIsOn()
        ok()
        compose.runUntil { runBlocking { !DataStoreHandling().shareUsageAnalytics.get() } }
        compose.waitForIdle()
        row("Usage").assertIsOff()

        goDownTo("Crash reports")
        val nextStart = hasText("the next time the app starts", substring = true)
        row("Crash reports").assertIsOff().assert(nextStart)
        ok()
        compose.runUntil { runBlocking { DataStoreHandling().sendCrashReports.get() } }
        compose.waitForIdle()
        row("Crash reports").assertIsOn()
        compose.onNode(nextStart).assertDoesNotExist()
        goDownTo("Never sent")
        row("Never sent").assert(hasText("Titles, links, searches", substring = true))
    }

    @Test
    fun a_setting_that_cannot_be_stored_says_so_and_can_be_pressed_again() {
        hasTelemetry = true
        var isFull = true
        val works = otakuDataStore
        otakuDataStore = object : DataStore<Preferences> by works {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                if (isFull) throw IOException("No space left on device") else works.updateData(transform)
        }
        show()
        goDownTo("Usage")
        ok()
        compose.runUntil { notifier.banners.value.isNotEmpty() }
        assertEquals(listOf("Couldn't save that"), notifier.banners.value.map { it.title })
        row("Usage").assertIsOn()

        // At once, and it asks for the same again
        isFull = false
        ok()
        compose.runUntil { runBlocking { !DataStoreHandling().shareUsageAnalytics.get() } }
        compose.waitForIdle()
        row("Usage").assertIsOff()
    }

    @Test
    fun a_build_that_sends_nothing_has_no_such_rows() {
        show()
        compose.press(Key.DirectionDown, times = 5)
        waitForFocus("Clear history")
        listOf("Usage", "Crash reports", "Never sent").forEach { row(it).assertDoesNotExist() }
    }

    @Test
    fun mark_when_downloaded() {
        fun marks() = runBlocking { settings.markReadOnDownload.get() }
        show(SettingsSection.Player)
        goDownTo("Mark as watched when downloaded")
        row("Mark as watched when downloaded").assertIsOff()
        assertFalse(marks())
        ok()
        compose.runUntil(::marks)
        compose.waitForIdle()
        row("Mark as watched when downloaded").assertIsOn()
    }
}
