package com.programmersbox.animeworldtv.settings

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import android.provider.Settings.System
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.datastore.core.DataStore
import androidx.navigation3.runtime.NavKey
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.library.TestWork
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.sections.UpdatesSection
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.allowChannel
import com.programmersbox.animeworldtv.ui.allowNotifications
import com.programmersbox.animeworldtv.ui.answerNotifications
import com.programmersbox.animeworldtv.ui.askedForNotifications
import com.programmersbox.animeworldtv.ui.whileAway
import com.programmersbox.animeworldtv.updates.OverviewOptionsKey
import com.programmersbox.animeworldtv.updates.OverviewOptionsPage
import com.programmersbox.animeworldtv.updates.stepTime
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.MediaCheckerNetworkType
import com.programmersbox.datastore.MediaCheckerSettings
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.SkippedUpdateSource
import com.programmersbox.favoritesdatabase.SourceCount
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.DateTimeFormatHandler
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewPrefs
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.dailyoverview.settings.DailyOverviewSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.settings.notifications.NotificationSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.updatesources.UpdateSourcesViewModel
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportStore
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.NotificationChannels
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class UpdatesSectionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Source(name: String) : KmpApiService {
        override val baseUrl = "https://$name.example"
        override val serviceName = name
    }

    private val stored = MutableStateFlow(SettingsSerializer().defaultValue)
    private val settings = NewSettingsHandling(object : DataStore<Settings> {
        override val data = stored
        override suspend fun updateData(transform: suspend (Settings) -> Settings) = transform(stored.value).also {
            if (it.mediaCheckerSettings?.shouldRun == true) onChecksOn.await()
            stored.value = it
        }
    })
    /** Until then the store takes its time to turn the checks on. */
    private var onChecksOn = CompletableDeferred(Unit)
    private val sources = SourceRepository()
    private val skipped = MutableStateFlow(emptySet<String>())
    private val navigation = Navigation3Actions(TvHome)
    private var prunes = 0
    private val notifier = DefaultInAppNotifier()
    private val overview by lazy { DailyOverviewSettings(DataStoreHandling()) }

    private val reports = object : UpdateCheckReportStore {
        override val report = MutableStateFlow<UpdateCheckReport?>(null)
        override suspend fun current() = report.value
        override suspend fun save(report: UpdateCheckReport) = error("unused")
    }

    private val itemDao = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ItemDao::class.java)) { self, method, args ->
        when (method.name) {
            "getSkippedUpdateSources" -> skipped.map { it.toList() }
            "getFavoriteCountsBySource" -> MutableStateFlow(listOf(SourceCount("Ame", 12), SourceCount("Beni", 1)))
            "insertSkippedUpdateSources" -> skipped.update { old -> old + (args[0] as List<*>).map { (it as SkippedUpdateSource).source } }
            "deleteSkippedUpdateSources" -> skipped.update { old -> old - (args[0] as List<*>).map { it as String }.toSet() }
            "equals" -> self === args[0]
            else -> error(method.name)
        }
    } as ItemDao

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
        sources.setSources(listOf("Ame", "Beni", "Cha").map { KmpSourceInformation(Source(it), it, null, "package.$it") })
    }

    private val work = object : TestWork() {
        override fun pruneWork() {
            prunes++
        }
    }

    private fun show(key: NavKey? = null) {
        val koin = koinApplication {
            modules(module {
                single { settings }
                single { itemDao }
                single { sources }
                single { overview }
                single<InAppNotifier> { notifier }
                viewModel {
                    NotificationSettingsViewModel(DataStoreHandling(), settings, DateTimeFormatHandler(compose.activity), work, reports)
                }
                viewModel { UpdateSourcesViewModel(itemDao, sources, reports) }
                viewModel { DailyOverviewSettingsViewModel(overview) }
            })
        }
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNav3Actions provides navigation) {
                    TvTheme {
                        when (key) {
                            SkippedSourcesKey -> SkippedSourcesPage()
                            OverviewOptionsKey -> OverviewOptionsPage()
                            else -> SettingsScreen(mapOf(SettingsSection.Updates to UpdatesSection))
                        }
                    }
                }
            }
        }
        if (key != null) return
        waitForFocus("Updates")
        compose.press(Key.DirectionRight)
        waitForFocus("Check for new episodes")
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun exists(text: String) = compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
    private fun waitForFocus(text: String) = compose.runUntil {
        compose.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForRow(title: String, value: String) = compose.runUntil {
        compose.onAllNodes(hasText(title) and hasText(value) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun messages() = notifier.banners.value.map { it.title }
    private fun checks(): MediaCheckerSettings = runBlocking { settings.mediaCheckerSettings.get() }
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun down(times: Int = 1) = compose.press(Key.DirectionDown, times)

    @Test
    fun check_interval() {
        runBlocking { settings.mediaCheckerSettings.set(checks().copy(shouldRun = true, interval = 4, networkType = MediaCheckerNetworkType.Connected)) }
        show()
        compose.onAllNodes(hasText("Every 4 hours")).fetchSemanticsNodes().also { assertEquals(1, it.size) }
        down(2)
        waitForFocus("Check every")
        compose.press(Key.DirectionRight)
        waitForRow("Check every", "6 hours")
        compose.press(Key.DirectionRight)
        waitForRow("Check every", "8 hours")
        compose.press(Key.DirectionLeft, times = 4)
        waitForRow("Check every", "2 hours")
        compose.press(Key.DirectionLeft, times = 2)
        waitForRow("Check every", "1 hour")
        assertEquals(1L, checks().interval)

        down()
        waitForFocus("Network")
        ok()
        down()
        waitForFocus("On Wi-Fi or Ethernet")
        // It is no choice for a TV
        assertFalse(exists("On mobile data"))
        ok()
        waitForRow("Network", "On Wi-Fi or Ethernet")
        assertEquals(MediaCheckerNetworkType.Unmetered, checks().networkType)

        compose.press(Key.DirectionUp, times = 3)
        waitForFocus("Check for new episodes")
        row("Check for new episodes").assertIsOn()
        ok()
        compose.runUntil { !exists("Check every") }
        assertFalse(exists("Network"))
        // Check now in Updates goes by it too
        assertEquals(true, exists("Skipped sources"))
        row("Check for new episodes").assertIsOff()
        assertFalse(checks().shouldRun)
        // Kept for the next time
        assertEquals(1L, checks().interval)
    }

    @Test
    fun only_the_notifications_of_new_episodes_are_off() {
        runBlocking { settings.mediaCheckerSettings.set(checks().copy(shouldRun = true)) }
        compose.allowNotifications(true)
        show()
        // Before the app has made any
        waitForRow("Show notifications", "Allowed")
        compose.whileAway { compose.allowChannel(NotificationChannels.DailyOverview, false) }
        waitForRow("Show notifications", "Allowed")
        compose.whileAway { compose.allowChannel(NotificationChannels.Otaku, false) }
        waitForRow("Show notifications", "Not allowed")
        down()
        waitForFocus("Show notifications")
        ok()
        // Android has no question for this
        assertNull(compose.askedForNotifications())
        assertEquals(ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(compose.activity).nextStartedActivity.action)
        compose.whileAway { compose.allowChannel(NotificationChannels.Otaku, true) }
        waitForRow("Show notifications", "Allowed")
    }

    @Test
    fun the_summary_has_a_channel_of_its_own() {
        runBlocking {
            overview.setEnabled(true)
            overview.setNotify(true)
        }
        compose.allowNotifications(true)
        compose.allowChannel(NotificationChannels.Otaku, false)
        show(OverviewOptionsKey)
        waitForFocus("Use daily overview")
        assertEquals(true, exists("Send a morning summary"))
        assertFalse(exists(notAllowed))
    }

    @Test
    fun also_in_settings() {
        runBlocking { settings.mediaCheckerSettings.set(checks().copy(shouldRun = true)) }
        compose.allowNotifications(false)
        show()
        down()
        waitForFocus("Show notifications")
        row("Show notifications").assert(hasText("Not allowed"))
        ok()
        compose.answerNotifications(isAllowed = false)
        ok()
        assertEquals(ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(compose.activity).nextStartedActivity.action)
        compose.whileAway { compose.allowNotifications(true) }
        waitForRow("Show notifications", "Allowed")
        waitForFocus("Show notifications")

        // A TV without its page
        shadowOf(compose.activity.application).checkActivities(true)
        ok()
        waitForFocus("Close")
        ok()
        waitForFocus("Show notifications")

        compose.press(Key.DirectionUp)
        ok()
        compose.runUntil { !exists("Show notifications") }
        waitForFocus("Check for new episodes")
    }

    @Test
    fun the_pages_behind_the_rows() {
        skipped.value = setOf("package.Cha", "package.of another app")
        show()
        waitForRow("Skipped sources", "1")
        fun open(title: String) {
            repeat(9) { if (compose.onAllNodes(hasText(title) and isFocused()).fetchSemanticsNodes().isEmpty()) down() }
            waitForFocus(title)
            ok()
        }
        open("Skipped sources")
        assertEquals(SkippedSourcesKey, navigation.backStack.last())
        open("Update check errors")
        assertEquals(Screen.UpdateCheckErrors, navigation.backStack.last())
        open("Daily overview")
        assertEquals(OverviewOptionsKey, navigation.backStack.last())
    }

    @Test
    fun a_reset_says_that_it_is_done() {
        runBlocking { settings.mediaCheckerSettings.set(checks().copy(shouldRun = true)) }
        show()
        down(7)
        waitForFocus("Reset update checks")
        onChecksOn = CompletableDeferred()
        ok()
        compose.runUntil { !checks().shouldRun }
        compose.waitForIdle()
        // Its row doesn't go while the checks are off for a moment. A second OK does nothing.
        compose.onNode(isFocused() and hasText("Reset update checks")).assertExists()
        ok()
        assertEquals(emptyList<String>(), messages())
        onChecksOn.complete(Unit)
        compose.runUntil { messages().isNotEmpty() }
        assertEquals(listOf("Update checks were reset"), messages())
        assertEquals(1, prunes)
        assertEquals(true, checks().shouldRun)
        waitForFocus("Reset update checks")
    }

    @Test
    fun a_reset_that_does_not_end_can_be_pressed_again() {
        runBlocking { settings.mediaCheckerSettings.set(checks().copy(shouldRun = true)) }
        show()
        down(7)
        waitForFocus("Reset update checks")
        onChecksOn = CompletableDeferred()
        ok()
        compose.runUntil { !checks().shouldRun }
        // What it waits for never comes
        compose.mainClock.advanceTimeBy(20_000)
        compose.runUntil { messages().isNotEmpty() }
        assertEquals(listOf("Couldn't reset the update checks"), messages())
        row("Check for new episodes").assertIsOff()
        waitForFocus("Reset update checks")

        onChecksOn = CompletableDeferred(Unit)
        ok()
        compose.runUntil { messages().size == 2 }
        assertEquals("Update checks were reset", messages().first())
        assertEquals(true, checks().shouldRun)
        waitForFocus("Reset update checks")
    }

    @Test
    fun skipped_sources() {
        skipped.value = setOf("package.Beni")
        show(SkippedSourcesKey)
        waitForFocus("Ame")
        row("Ame").assert(hasText("12 favorites")).assertIsOn()
        row("Beni").assert(hasText("1 favorite")).assertIsOff()
        row("Cha").assert(hasText("No favorites")).assertIsOn()
        ok()
        compose.runUntil { skipped.value == setOf("package.Ame", "package.Beni") }
        down()
        ok()
        compose.runUntil { skipped.value == setOf("package.Ame") }
        waitForFocus("Beni")
        row("Beni").assertIsOn()
    }

    private fun prefs(): DailyOverviewPrefs = runBlocking { overview.prefs.first() }

    @Test
    fun overview_options() {
        runBlocking {
            overview.setEnabled(true)
            overview.setNotify(false)
            overview.setMinuteOfDay(8 * 60 + 10)
            overview.setSkipQuiet(false)
        }
        System.putString(compose.activity.contentResolver, System.TIME_12_24, "24")
        // As on Android 13 before the question
        shadowOf(compose.activity.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        show(OverviewOptionsKey)
        waitForFocus("Use daily overview")
        assertFalse(exists("Time"))
        down()
        waitForFocus("Send a morning summary")
        ok()
        compose.runUntil { prefs().notify && exists("Time") }
        // Nothing would arrive without it
        assertEquals(
            listOf(Manifest.permission.POST_NOTIFICATIONS),
            shadowOf(compose.activity).lastRequestedPermission?.requestedPermissions?.toList(),
        )
        assertEquals(true, exists("Android doesn't let AnimeWorld show notifications"))
        down()
        waitForFocus("Time")
        row("Time").assert(hasText("08:10"))
        compose.press(Key.DirectionRight)
        waitForRow("Time", "08:15")
        compose.press(Key.DirectionRight)
        waitForRow("Time", "08:30")
        compose.press(Key.DirectionLeft, times = 3)
        waitForRow("Time", "07:45")
        assertEquals(7 * 60 + 45, prefs().minuteOfDay)
        down()
        waitForFocus("Skip quiet days")
        ok()
        compose.runUntil { prefs().skipQuiet }

        compose.press(Key.DirectionUp, times = 3)
        waitForFocus("Use daily overview")
        ok()
        compose.runUntil { !prefs().enabled && !exists("Send a morning summary") }
        waitForFocus("Use daily overview")
    }

    private fun allowNotifications(isAllowed: Boolean) =
        shadowOf(compose.activity.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(isAllowed)

    /** Turns the summary on while Android doesn't allow notifications. */
    private fun askForSummary() {
        runBlocking {
            overview.setEnabled(true)
            overview.setNotify(false)
        }
        allowNotifications(false)
        show(OverviewOptionsKey)
        waitForFocus("Use daily overview")
        down()
        ok()
        compose.runUntil { prefs().notify && exists("Time") }
    }

    /** What the activity gets from Android. For one that was refused for good it comes without a question to the user. */
    private fun answerPermission(isAllowed: Boolean) {
        val request = shadowOf(compose.activity).lastRequestedPermission
        allowNotifications(isAllowed)
        val result = if (isAllowed) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        compose.runOnUiThread {
            compose.activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, intArrayOf(result))
        }
        compose.waitForIdle()
    }

    private val notAllowed = "Android doesn't let AnimeWorld show notifications"

    @Test
    fun notifications_are_allowed() {
        askForSummary()
        assertEquals(true, exists(notAllowed))
        answerPermission(isAllowed = true)
        assertFalse(exists(notAllowed))
        row("Send a morning summary").assertIsOn()
        waitForFocus("Send a morning summary")
    }

    @Test
    fun notifications_are_refused_and_then_for_good() {
        askForSummary()
        val first = shadowOf(compose.activity).lastRequestedPermission
        answerPermission(isAllowed = false)
        assertEquals(true, exists(notAllowed))
        row("Send a morning summary").assertIsOn()

        // Off and on asks again, and now Android says no by itself
        ok()
        compose.runUntil { !prefs().notify }
        assertFalse(exists(notAllowed))
        ok()
        compose.runUntil { prefs().notify && exists(notAllowed) }
        assertNotSame(first, shadowOf(compose.activity).lastRequestedPermission)
        answerPermission(isAllowed = false)
        assertEquals(true, exists(notAllowed))
        waitForFocus("Send a morning summary")
    }

    @Test
    fun the_summary_never_opens_the_settings_of_the_tv() {
        askForSummary()
        answerPermission(isAllowed = false)
        // Android's question is a page too
        while (shadowOf(compose.activity).peekNextStartedActivity() != null) shadowOf(compose.activity).nextStartedActivity
        repeat(2) {
            val last = shadowOf(compose.activity).lastRequestedPermission
            ok()
            compose.runUntil { !prefs().notify }
            ok()
            compose.runUntil { prefs().notify && exists(notAllowed) }
            assertNotSame(last, shadowOf(compose.activity).lastRequestedPermission)
            answerPermission(isAllowed = false)
            val started = generateSequence { shadowOf(compose.activity).nextStartedActivity }.map { it.action }.toList()
            assertFalse("$started", ACTION_APP_NOTIFICATION_SETTINGS in started || ACTION_APPLICATION_DETAILS_SETTINGS in started)
        }
        compose.onNodeWithText("Notifications are in the TV's settings").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [31])
    fun android_12_has_no_question() {
        askForSummary()
        assertNull(shadowOf(compose.activity).lastRequestedPermission)
        assertEquals(true, exists(notAllowed))
    }

    @Test
    fun the_time_goes_around_midnight() {
        assertEquals(0, stepTime(23 * 60 + 50, up = true))
        assertEquals(23 * 60 + 45, stepTime(0, up = false))
        assertEquals(480, stepTime(481, up = false))
    }
}
