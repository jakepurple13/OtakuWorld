package com.programmersbox.animeworldtv.extensions

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.text.InputType
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceScreen
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import com.programmersbox.animeworldtv.WithNotifier
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.aniyomi.AniyomiApiService
import com.programmersbox.aniyomi.ConfigurableAniyomiApiService
import com.programmersbox.cloudstream.preferences.CloudstreamSettingsActivity
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class SourcePreferencesTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Lets a preference screen that hangs end with the test. */
    private val hanging = CountDownLatch(1)
    private val sources = SourceRepository()
    private val navigation = Navigation3Actions(TvHome)

    @After
    fun tearDown() = hanging.countDown()

    /** Where the phone's fragment stores it. */
    private val stored: SharedPreferences
        get() = compose.activity.getSharedPreferences("source_42", Context.MODE_PRIVATE)

    private fun source(setUp: (PreferenceScreen) -> Unit): AniyomiApiService {
        val source = Proxy.newProxyInstance(
            javaClass.classLoader, arrayOf(AnimeCatalogueSource::class.java, ConfigurableAnimeSource::class.java),
        ) { self, method, args ->
            when (method.name) {
                "getId" -> 42L
                "getName" -> "Hoshi"
                "getLang" -> "en"
                "getSupportsLatest" -> true
                "setupPreferenceScreen" -> setUp(args[0] as PreferenceScreen)
                "equals" -> self === args[0]
                "hashCode" -> 42
                else -> error(method.name)
            }
        } as AnimeCatalogueSource
        return ConfigurableAniyomiApiService(source, 16.0)
    }

    private fun show(api: KmpApiService, patience: Duration = 10.seconds) {
        sources.setSources(listOf(KmpSourceInformation(api, "Hoshi", null, "package.hoshi")))
        navigation.navigate(Screen.SourcePreferences(api.serviceName))
        compose.setContent {
            CompositionLocalProvider(LocalNavActions provides navigation) {
                WithNotifier { TvTheme { SourcePreferencesScreen(api.serviceName, sources, patience) } }
            }
        }
    }

    private fun show(patience: Duration = 10.seconds, setUp: (PreferenceScreen) -> Unit) {
        show(source(setUp), patience)
        compose.runUntil { compose.onAllNodes(isFocused() and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun waitFor(text: String) =
        compose.runUntil { compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun assertGone(text: String) = compose.onNodeWithText(text, substring = true, useUnmergedTree = true).assertDoesNotExist()
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun down(times: Int = 1) = compose.press(Key.DirectionDown, times)

    private fun PreferenceScreen.switch(key: String, title: String, change: SwitchPreferenceCompat.() -> Unit = {}) =
        SwitchPreferenceCompat(context).apply {
            this.key = key
            this.title = title
            change()
        }.also(::addPreference)

    private fun PreferenceScreen.text(key: String, title: String, change: EditTextPreference.() -> Unit = {}) =
        EditTextPreference(context).apply {
            this.key = key
            this.title = title
            change()
        }.also(::addPreference)

    private fun PreferenceScreen.list(key: String, title: String, change: ListPreference.() -> Unit = {}) =
        ListPreference(context).apply {
            this.key = key
            this.title = title
            entries = arrayOf("360p", "720p", "1080p")
            entryValues = arrayOf("360", "720", "1080")
            change()
        }.also(::addPreference)

    @Test
    fun aniyomi_preferences() {
        show { screen ->
            screen.switch("subs", "Subtitles") {
                setDefaultValue(true)
                summaryOn = "Shown"
                summaryOff = "Hidden"
            }
            screen.list("quality", "Quality") {
                setDefaultValue("720")
                summary = "%s"
                dialogTitle = "Preferred quality"
            }
            screen.addPreference(MultiSelectListPreference(screen.context).apply {
                key = "servers"
                title = "Servers"
                entries = arrayOf("Alpha", "Beta", "Gamma")
                entryValues = arrayOf("a", "b", "c")
                setDefaultValue(setOf("a", "b"))
            })
            screen.text("domain", "Domain") {
                setDefaultValue("hoshi.example")
                dialogTitle = "Its address"
                dialogMessage = "Without https"
            }
        }
        control("Subtitles").assertIsFocused().assertIsOn()
        waitFor("Shown")
        // As on the phone, the defaults are stored
        assertTrue(stored.getBoolean("subs", false))

        ok()
        waitFor("Hidden")
        control("Subtitles").assertIsOff()
        assertFalse(stored.getBoolean("subs", true))

        down()
        waitFor("720p")
        ok()
        compose.onNodeWithText("Preferred quality").assertExists()
        down()
        ok()
        compose.runUntil { stored.getString("quality", null) == "1080" }
        waitFor("1080p")
        control("Quality").assertIsFocused()

        down()
        waitFor("Alpha, Beta")
        ok()
        ok()
        compose.runUntil { stored.getStringSet("servers", null) == setOf("b") }
        down(2)
        ok()
        compose.runUntil { stored.getStringSet("servers", null) == setOf("b", "c") }
        compose.pressBack()
        control("Servers").assertIsFocused()
        waitFor("Beta, Gamma")

        down()
        ok()
        compose.onNodeWithText("Its address").assertExists()
        compose.onNodeWithText("Without https").assertExists()
        compose.onNode(hasSetTextAction() and hasText("hoshi.example")).assertIsFocused()
        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement("hoshi.test")
        field.performImeAction()
        compose.runUntil { stored.getString("domain", null) == "hoshi.test" }
        waitFor("hoshi.test")
        compose.runUntil { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
        control("Domain").assertIsFocused()
    }

    @Test
    fun the_extension_can_refuse_a_change() {
        val seen = mutableListOf<Any?>()
        fun Preference.refuse() = setOnPreferenceChangeListener { _, value ->
            synchronized(seen) { seen += value }
            false
        }
        show { screen ->
            screen.switch("subs", "Subtitles") { refuse() }
            screen.list("quality", "Quality") {
                setDefaultValue("720")
                refuse()
            }
            screen.text("domain", "Domain") { refuse() }
        }
        ok()
        compose.runUntil { seen.size == 1 }
        control("Subtitles").assertIsOff()
        down()
        ok()
        down()
        ok()
        compose.runUntil { seen.size == 2 }
        waitFor("720p")
        down()
        ok()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("bad")
        field.performImeAction()
        waitFor("The extension doesn't accept this.")
        assertEquals(listOf(true, "1080", "bad"), seen)
        assertEquals(mapOf("quality" to "720"), stored.all)
    }

    @Test
    fun what_the_extension_hides_or_switches_off() {
        show { screen ->
            val own = screen.switch("own", "Own server")
            val address = screen.text("address", "Address") {
                summary = "Only with your own server"
                isEnabled = false
            }
            own.setOnPreferenceChangeListener { _, value ->
                address.isEnabled = value as Boolean
                true
            }
            screen.switch("hidden", "Hidden one") { isVisible = false }
            val group = PreferenceCategory(screen.context).apply { title = "More" }
            screen.addPreference(group)
            group.addPreference(SwitchPreferenceCompat(screen.context).apply { key = "in"; title = "In a group"; isEnabled = false })
            val hidden = PreferenceCategory(screen.context).apply { title = "Hidden group"; isVisible = false }
            screen.addPreference(hidden)
            hidden.addPreference(SwitchPreferenceCompat(screen.context).apply { key = "in2"; title = "In hidden" })
        }
        listOf("Hidden one", "Hidden group", "In hidden").forEach(::assertGone)
        control("More").assertExists()
        compose.onNode(hasText("Address") and hasClickAction()).assertIsNotEnabled()
        down()
        ok()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()

        compose.press(Key.DirectionUp)
        ok()
        // The row follows the listener a moment after the value is stored
        compose.runUntil { compose.onAllNodes(hasText("Address") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(stored.getBoolean("own", false))
        down()
        ok()
        compose.onNode(hasSetTextAction()).assertExists()
        compose.pressBack()
        down(2)
        control("In a group").assertIsFocused()
        ok()
        assertFalse(stored.getBoolean("in", false))
    }

    @Test
    fun a_password_is_not_shown() {
        show { screen ->
            listOf("login_password" to "Password", "field" to "Second field").forEach { (key, title) ->
                screen.text(key, title) {
                    setDefaultValue("hunter2")
                    summary = "Now hunter2"
                    if (key == "field") setOnBindEditTextListener {
                        it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    }
                }
            }
        }
        waitFor("Set")
        assertGone("hunter2")
        repeat(2) {
            ok()
            compose.onNode(hasSetTextAction() and hasText("")).assertIsFocused()
            assertGone("hunter2")
            compose.pressBack()
            down()
        }
        ok()
        compose.onNode(hasSetTextAction()).performTextInput("new")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.runUntil { stored.getString("field", null) == "new" }
    }

    @Test
    fun what_the_tv_cannot_show_says_so() {
        show { screen ->
            screen.addPreference(SeekBarPreference(screen.context).apply { key = "volume"; title = "Volume" })
            screen.addPreference(Preference(screen.context).apply { title = "Clear"; setOnPreferenceClickListener { true } })
            screen.addPreference(Preference(screen.context).apply { title = "About"; summary = "Made by nobody" })
        }
        control("Volume").assertExists()
        compose.onAllNodes(hasText("on your phone", substring = true), useUnmergedTree = true).let {
            assertEquals(2, it.fetchSemanticsNodes().size)
        }
        waitFor("Made by nobody")
    }

    @Test
    fun a_hundred_preferences() {
        show { screen -> repeat(150) { screen.switch("key$it", "Switch $it") } }
        down(149)
        control("Switch 149").assertIsFocused()
    }

    @Test
    fun an_extension_that_throws_does_not_take_the_page_down() {
        show { throw NoSuchMethodError("extension of another time") }
        waitFor("can't be shown")
        control("Go back").assertIsFocused()
        ok()
        assertEquals(listOf(TvHome), navigation.backStack.toList())
    }

    @Test
    fun a_listener_or_a_summary_that_throws() {
        show { screen ->
            screen.switch("subs", "Subtitles") { setOnPreferenceChangeListener { _, _ -> error("no") } }
            screen.switch("broken", "Broken") { setSummaryProvider(Preference.SummaryProvider<Preference> { error("no") }) }
        }
        ok()
        down()
        ok()
        control("Subtitles").assertIsOff()
        assertFalse(stored.contains("subs"))
    }

    @Test
    fun what_an_extension_does_later_does_not_end_the_app() {
        var failure: Throwable? = null
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> failure = e }
        val hasRun = CountDownLatch(1)
        try {
            show { screen ->
                screen.switch("subs", "Subtitles") {
                    setOnPreferenceChangeListener { _, _ ->
                        Handler(checkNotNull(Looper.myLooper())).post {
                            hasRun.countDown()
                            error("too late")
                        }
                    }
                }
            }
            ok()
            assertTrue(hasRun.await(5, TimeUnit.SECONDS))
            // Nothing of it answers anymore
            waitFor("can't be shown")
            control("Go back").assertIsFocused()
            assertNull(failure)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }

    @Test
    fun an_extension_that_hangs_leaves_a_way_out() {
        show(source { hanging.await() }, patience = 50.milliseconds)
        compose.mainClock.advanceTimeBy(1_000)
        waitFor("doesn't answer")
        control("Go back").assertIsFocused()
        // It answers after all
        hanging.countDown()
        waitFor("has no preferences")
    }

    @Test
    fun it_says_that_it_loads() {
        show(source { hanging.await() })
        waitFor("Loading the preferences of Hoshi")
        // Not on something that a second OK would press
        compose.onNode(isFocused()).assertExists()
        ok()
        assertEquals(2, navigation.backStack.size)
        compose.pressBack()
        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun a_listener_that_hangs_leaves_a_way_out() {
        show(patience = 1.seconds) { screen ->
            screen.switch("subs", "Subtitles") {
                setOnPreferenceChangeListener { _, _ ->
                    hanging.await()
                    true
                }
            }
        }
        ok()
        waitFor("doesn't answer")
        control("Go back").assertIsFocused()
        // It answers after all
        hanging.countDown()
        waitFor("Subtitles")
        compose.runUntil { stored.getBoolean("subs", false) }
    }

    @Test
    fun a_text_that_is_never_accepted_nor_refused() {
        show(patience = 1.seconds) { screen ->
            screen.text("domain", "Domain") {
                setOnPreferenceChangeListener { _, _ ->
                    hanging.await()
                    true
                }
            }
        }
        ok()
        compose.onNode(hasSetTextAction()).performTextInput("new")
        compose.onNode(hasSetTextAction()).performImeAction()
        waitFor("doesn't answer")
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        control("Go back").assertIsFocused()
    }

    @Test
    fun focus_stays_when_one_above_goes() {
        show { screen ->
            val above = screen.switch("above", "Above")
            screen.switch("same", "First of two")
            screen.switch("same", "Second of two") {
                setOnPreferenceChangeListener { _, value ->
                    above.isVisible = value == false
                    true
                }
            }
            screen.switch("below", "Below")
        }
        down(2)
        ok()
        compose.runUntil { compose.onAllNodes(hasText("Above")).fetchSemanticsNodes().isEmpty() }
        control("Second of two").assertIsFocused()
        ok()
        waitFor("Above")
        control("Second of two").assertIsFocused()
    }

    @Test
    fun a_plugins_own_window() {
        val api = object : KmpApiService by FakeSource("cloudstream:Hoshi") {}
        show(api)
        compose.waitForIdle()
        waitFor("may be hard to use with a remote")
        control("Open").assertIsFocused()
        ok()
        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(CloudstreamSettingsActivity::class.java.name, intent.component?.className)
        assertEquals("cloudstream:Hoshi", intent.getStringExtra(CloudstreamSettingsActivity.EXTRA_SERVICE_NAME))
        // Back on the row that opened this
        assertEquals(listOf(TvHome), navigation.backStack.toList())
    }
}
