package com.programmersbox.animeworldtv.settings

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.MaterialTheme
import com.programmersbox.animeworldtv.details.DetailsContent
import com.programmersbox.animeworldtv.details.DetailsUi
import com.programmersbox.animeworldtv.details.IdleDetailsActions
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runDefaultDispatcher
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.sections.AppearanceSection
import com.programmersbox.animeworldtv.titles.TestLists
import com.programmersbox.animeworldtv.titles.noListFit
import com.programmersbox.animeworldtv.ui.ColorVisionBox
import com.programmersbox.animeworldtv.ui.LocalCardSize
import com.programmersbox.animeworldtv.ui.LocalColorVision
import com.programmersbox.animeworldtv.ui.LookSweepHost
import com.programmersbox.animeworldtv.ui.TvAppearance
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvColorVision
import com.programmersbox.animeworldtv.ui.TvCustomColor
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.TvThemeColor
import com.programmersbox.animeworldtv.ui.tvCardSize
import com.programmersbox.animeworldtv.ui.tvColors
import com.programmersbox.animeworldtv.ui.tvCustomColor
import com.programmersbox.animeworldtv.ui.tvThemeColor
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.ColorVisionMode
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.ScreensaverType
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalColorSweep
import com.programmersbox.kmpuiviews.theme.colorvision.ColorVisionMatrix
import com.programmersbox.kmpuiviews.utils.backupproccesor.BackupSettingsProcessor
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.compose.koinInject
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class AppearanceSectionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val stored = MutableStateFlow(SettingsSerializer().defaultValue)
    private var writeGate = CompletableDeferred(Unit)
    private val sharedStore = Shaky(
        object : DataStore<Settings> {
            override val data = stored
            override suspend fun updateData(transform: suspend (Settings) -> Settings): Settings {
                writeGate.await()
                return transform(stored.value).also { stored.value = it }
            }
        },
        isBroken = false,
    )
    private val settings = NewSettingsHandling(sharedStore)

    private lateinit var appearance: TvAppearance
    private lateinit var colors: ColorScheme
    private var size = TvCardSize.Normal
    private var isShown by mutableStateOf(true)
    private var sweep: ((Offset, () -> Unit) -> Unit)? = null

    @Before
    fun newPreferences() {
        otakuDataStore = TestPreferences()
    }

    /** @param sweeps with the real sweep, instead of [sweep] */
    private fun show(sweeps: Boolean = false) {
        val koin = koinApplication {
            modules(module {
                single { settings }
                single { TvAppearance(get()) }
                single { DataStoreHandling() }
                single<InAppNotifier> { DefaultInAppNotifier() }
            })
        }
        compose.setContent {
            KoinIsolatedContext(koin) {
                appearance = koinInject()
                TvTheme(appearance.colors, appearance.cardSize, appearance.colorVision) {
                    val nowColors = MaterialTheme.colorScheme
                    val nowSize = LocalCardSize.current
                    SideEffect {
                        colors = nowColors
                        size = nowSize
                    }
                    val page = @Composable { if (isShown) SettingsScreen(mapOf(SettingsSection.Appearance to AppearanceSection)) }
                    if (sweeps) LookSweepHost({ true }) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { page() }
                    } else CompositionLocalProvider(LocalColorSweep provides sweep, content = page)
                }
            }
        }
        waitForFocus("Appearance")
        compose.press(Key.DirectionRight)
        waitForFocus("Theme")
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun exists(text: String) = compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
    private fun waitForFocus(text: String) = compose.runUntil {
        compose.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun goTo(text: String) {
        if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()) return
        compose.press(Key.DirectionUp, times = 12)
        repeat(20) {
            if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()) return
            compose.press(Key.DirectionDown)
        }
        row(text).assertIsFocused()
    }

    /** Opens [row] and picks [option] there. */
    private fun choose(row: String, option: String) {
        goTo(row)
        compose.press(Key.DirectionCenter)
        goTo(option)
        compose.press(Key.DirectionCenter)
        waitForFocus(row)
    }

    private fun assertShown(expected: ColorScheme) {
        compose.runUntil { colors.primary == expected.primary && colors.background == expected.background }
        assertEquals(expected.tertiary, colors.tertiary)
        assertEquals(expected.surface, colors.surface)
    }

    @Test
    fun the_theme_changes_at_once_and_focus_stays() {
        show()
        assertShown(tvColors(TvThemeColor.Crimson, Color.Black, amoled = false))
        assertEquals(TvCardSize.Normal, size)
        assertFalse(exists("Custom color"))

        choose("Theme", "Green")
        assertShown(tvColors(TvThemeColor.Green, Color.Black, amoled = false))
        choose("Theme", "Custom")
        compose.runUntil { exists("Custom color") }
        val sky = TvCustomColor.Sky
        choose("Custom color", "Sky")
        assertShown(tvColors(TvThemeColor.Custom, sky.color, amoled = false))

        goTo("AMOLED black")
        row("AMOLED black").assertIsOff()
        compose.press(Key.DirectionCenter)
        assertShown(tvColors(TvThemeColor.Custom, sky.color, amoled = true))
        row("AMOLED black").assertIsFocused().assertIsOn()
        assertEquals(true, stored.value.amoledMode)
    }

    @Test
    fun settings_use_it() {
        val sweeps = mutableListOf<Pair<Offset, Boolean>>()
        sweep = { from, apply ->
            // The panel is gone by then, and its row has focus again
            sweeps += from to exists("Magenta")
            apply()
        }
        show()
        fun assertSwept(row: String) {
            compose.runUntil { sweeps.isNotEmpty() }
            val (from, hasPanel) = sweeps.single()
            val middle = row(row).assertIsFocused().fetchSemanticsNode().boundsInRoot.center
            assertEquals(middle.x, from.x, 1f)
            assertEquals(middle.y, from.y, 1f)
            assertFalse(hasPanel)
            sweeps.clear()
        }
        goTo("Theme")
        compose.press(Key.DirectionCenter)
        goTo("Custom")
        compose.mainClock.autoAdvance = false
        compose.press(Key.DirectionCenter)
        // The colors are ready by now, but not the panel
        compose.waitForIdle()
        runDefaultDispatcher()
        compose.waitForIdle()
        assertTrue(exists("Magenta"))
        assertEquals(0, sweeps.size)
        compose.mainClock.autoAdvance = true
        assertSwept("Theme")
        compose.runUntil { exists("Custom color") }
        choose("Custom color", "Pink")
        assertSwept("Custom color")
        goTo("AMOLED black")
        compose.press(Key.DirectionCenter)
        assertSwept("AMOLED black")
        assertShown(tvColors(TvThemeColor.Custom, TvCustomColor.Pink.color, amoled = true))
        compose.runUntil { stored.value.amoledMode }

        // What is set already
        choose("Theme", "Custom")
        runDefaultDispatcher()
        compose.waitForIdle()
        assertEquals(0, sweeps.size)
    }

    @Test
    fun leaving_the_page_does_not_lose_the_theme() {
        var sweeps = 0
        sweep = { _, apply -> sweeps++; apply() }
        show()
        goTo("Theme")
        compose.press(Key.DirectionCenter)
        goTo("Green")
        compose.mainClock.autoAdvance = false
        compose.onNode(isRoot()).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnUiThread { isShown = false }
        compose.mainClock.autoAdvance = true
        val green = tvColors(TvThemeColor.Green, Color.Black, amoled = false).primary
        compose.runUntil { appearance.colors.primary == green }
        assertEquals(0, sweeps)
        compose.runUntil { runBlocking { tvThemeColor.get() } == TvThemeColor.Green }
    }

    @Test
    fun a_panel_that_opens_again_does_not_hold_up_the_theme() {
        var sweeps = 0
        sweep = { _, apply -> sweeps++; apply() }
        show()
        goTo("Theme")
        compose.press(Key.DirectionCenter)
        goTo("Green")
        compose.mainClock.autoAdvance = false
        compose.press(Key.DirectionCenter)
        compose.passTime(80)
        compose.press(Key.DirectionCenter)
        val green = tvColors(TvThemeColor.Green, Color.Black, amoled = false).primary
        compose.waitUntil(5_000) {
            compose.passTime(80)
            appearance.colors.primary == green
        }
        assertTrue(exists("Magenta"))
        assertEquals(0, sweeps)
        compose.mainClock.autoAdvance = true
        compose.pressBack()
        waitForFocus("Theme")
        assertEquals(0, sweeps)
    }

    @Test
    fun two_presses_on_amoled_during_a_slow_write() {
        show()
        goTo("AMOLED black")
        writeGate = CompletableDeferred()
        compose.press(Key.DirectionCenter)
        row("AMOLED black").assertIsOn()
        // The row only counts quick presses itself
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        compose.press(Key.DirectionCenter)
        row("AMOLED black").assertIsOff()
        writeGate.complete(Unit)
        compose.waitForIdle()
        row("AMOLED black").assertIsOff().assertIsFocused()
        compose.runUntil { !stored.value.amoledMode }
        assertShown(tvColors(TvThemeColor.Crimson, Color.Black, amoled = false))
    }

    @Test
    fun keys_reach_the_page_during_a_sweep() {
        show(sweeps = true)
        fun corner() = compose.onNode(isRoot()).captureToImage().toPixelMap()[2, 2]
        goTo("AMOLED black")
        val before = corner()
        assertNotEquals(Color.Black, before)
        compose.mainClock.autoAdvance = false
        compose.press(Key.DirectionCenter)
        compose.waitUntil(5_000) {
            compose.passTime(16)
            corner()
            appearance.colors.background == Color.Black
        }
        fun assertSweeping() {
            compose.passTime(16)
            assertEquals(before, corner())
        }
        assertSweeping()
        compose.press(Key.DirectionDown)
        row("Color details from cover").assertIsFocused()
        assertSweeping()
        compose.pressBack()
        assertSweeping()
        compose.onNode(isFocused()).assert(hasText("Appearance"))

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(Color.Black, corner())
        compose.onNode(isFocused()).assert(hasText("Appearance"))
    }

    private fun startWith(preferences: DataStore<Preferences>) {
        otakuDataStore = preferences
        val koin = koinApplication { modules(module {
            single { settings }
            single { TvAppearance(get()) }
        }) }
        compose.setContent { KoinIsolatedContext(koin) { appearance = koinInject() } }
    }

    @Test
    fun the_start_waits_for_the_stored_colors() {
        runBlocking { tvThemeColor.set(TvThemeColor.Blue) }
        val saved = otakuDataStore
        val disk = CompletableDeferred<Unit>()
        startWith(object : DataStore<Preferences> by saved {
            override val data = flow {
                disk.await()
                emitAll(saved.data)
            }
        })
        compose.waitForIdle()
        assertFalse(appearance.isKnown)
        disk.complete(Unit)
        compose.runUntil { appearance.isKnown }
        assertEquals(tvColors(TvThemeColor.Blue, Color.Black, amoled = false).primary, appearance.colors.primary)
    }

    @Test
    fun a_disk_that_never_answers_does_not_hold_up_the_start() {
        startWith(object : DataStore<Preferences> by TestPreferences() {
            override val data = flow<Preferences> { awaitCancellation() }
        })
        compose.waitForIdle()
        assertFalse(appearance.isKnown)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        compose.runUntil { appearance.isKnown }
    }

    @Test
    fun a_disk_that_fails_does_not_hold_up_the_start() {
        startWith(object : DataStore<Preferences> by TestPreferences() {
            override val data = flow<Preferences> { throw IOException("broken") }
        })
        compose.runUntil { appearance.isKnown }
        assertEquals(tvColors(TvThemeColor.Crimson, Color.Black, amoled = false).primary, appearance.colors.primary)
    }

    /** Fails while [isBroken]. */
    private class Shaky<T>(private val store: DataStore<T>, var isBroken: Boolean) : DataStore<T> by store {
        override val data = store.data.map { if (isBroken) throw IOException("broken") else it }
    }

    @Test
    fun a_read_that_fails_does_not_end_the_changes() {
        val store = Shaky(otakuDataStore, isBroken = false)
        startWith(store)
        compose.runUntil { appearance.isKnown }
        store.isBroken = true
        runBlocking { tvThemeColor.set(TvThemeColor.Blue) }
        compose.waitForIdle()
        store.isBroken = false
        runBlocking { tvThemeColor.set(TvThemeColor.Green) }
        val green = tvColors(TvThemeColor.Green, Color.Black, amoled = false).primary
        waitForReads { appearance.colors.primary == green }
    }

    @Test
    fun settings_that_cannot_be_read_leave_the_theme_alone() {
        runBlocking {
            tvThemeColor.set(TvThemeColor.Blue)
            tvCardSize.set(TvCardSize.Large)
        }
        sharedStore.isBroken = true
        startWith(otakuDataStore)
        compose.runUntil { appearance.isKnown }
        assertEquals(TvCardSize.Large, appearance.cardSize)
        assertEquals(tvColors(TvThemeColor.Blue, Color.Black, amoled = false).primary, appearance.colors.primary)

        stored.value = stored.value.copy(amoledMode = true)
        sharedStore.isBroken = false
        waitForReads { appearance.colors.background == Color.Black }
    }

    /** Failed reads are tried again after a while. */
    private fun waitForReads(condition: () -> Boolean) = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        condition()
    }

    @Test
    fun a_stored_value_shows_once_it_can_be_read() {
        val store = Shaky(otakuDataStore, isBroken = true)
        var shown: Preferences? = null
        compose.setContent { shown = store.stored { data } }
        compose.waitForIdle()
        assertNull(shown)
        store.isBroken = false
        waitForReads { shown != null }
    }

    @Test
    fun card_size_and_cover_colors_are_stored() {
        show()
        choose("Card size", "Large")
        compose.runUntil { size == TvCardSize.Large }
        assertEquals(TvCardSize.Large, runBlocking { tvCardSize.get() })
        goTo("Color details from cover")
        row("Color details from cover").assertIsOn()
        compose.press(Key.DirectionCenter)
        compose.runUntil { !stored.value.usePalette }
    }

    @Test
    fun the_kind_of_screensaver_is_stored() {
        // Of the phone, and not on the TV
        stored.value = stored.value.copy(screensaverType = ScreensaverType.Dashboard)
        show()
        goTo("Screensaver")
        assertTrue(exists("Covers"))
        compose.press(Key.DirectionCenter)
        compose.runUntil { exists("New episodes, or your favorites") }
        compose.pressBack()
        waitForFocus("Screensaver")
        choose("Screensaver", "History")
        compose.runUntil { stored.value.screensaverType == ScreensaverType.HistoryFeed }
        choose("Screensaver", "Statistics")
        compose.runUntil { stored.value.screensaverType == ScreensaverType.StatsDashboard }
        choose("Screensaver", "Covers")
        compose.runUntil { stored.value.screensaverType == ScreensaverType.CoverCarousel }
    }

    @Test
    fun the_screensaver_is_set_on_a_page_of_the_tv() {
        show()
        goTo("Set as this TV's screensaver")
        compose.press(Key.DirectionCenter)
        assertEquals(android.provider.Settings.ACTION_DREAM_SETTINGS, shadowOf(compose.activity).nextStartedActivity.action)
        assertFalse(exists("System"))
        row("Set as this TV's screensaver").assertIsFocused()
    }

    @Test
    fun a_tv_without_that_page_says_where_to_look() {
        show()
        goTo("Set as this TV's screensaver")
        // Throws for what no app can open
        shadowOf(compose.activity.application).checkActivities(true)
        compose.press(Key.DirectionCenter)
        compose.runUntil { compose.onAllNodes(hasText("Ambient mode", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        row("Set as this TV's screensaver").assertIsFocused()
    }

    @Test
    fun color_vision_reaches_the_effect() {
        show()
        assertNull(appearance.colorVision.effect)
        assertFalse(exists("Strength"))

        choose("Color vision correction", "Deuteranopia")
        fun assertMatrix(mode: ColorVisionMode, strength: Float) {
            val expected = ColorVisionMatrix.of(ColorBlindnessType.Deuteranopia, mode, strength)!!
            compose.runUntil { appearance.colorVision.matrix?.contentEquals(expected) == true }
        }
        assertMatrix(ColorVisionMode.Correct, .7f)
        choose("Color vision mode", "Simulate")
        assertMatrix(ColorVisionMode.Simulate, .7f)
        goTo("Strength")
        compose.press(Key.DirectionRight, times = 4)
        assertMatrix(ColorVisionMode.Simulate, 1f)
        compose.press(Key.DirectionLeft)
        assertMatrix(ColorVisionMode.Simulate, .9f)
        row("Strength").assertIsFocused()

        choose("Color vision correction", "Off")
        compose.runUntil { appearance.colorVision.effect == null }
        assertEquals(ColorBlindnessType.None, stored.value.colorBlindnessType)
    }

    @Test
    @Config(sdk = [30])
    fun color_vision_needs_android_12() {
        stored.value = stored.value.copy(colorBlindnessType = ColorBlindnessType.Tritanopia)
        show()
        goTo("Card size")
        listOf("Color vision correction", "Color vision mode", "Strength").forEach { assertFalse(it, exists(it)) }
        assertNull(appearance.colorVision.effect)
    }

    /** Which boxes have the effect, with a video on the screen or without. */
    @Test
    fun the_effect_leaves_out_a_video() {
        val vision = TvColorVision()
        var video by mutableStateOf(false)
        compose.setContent {
            TvTheme(colorVision = vision) {
                ColorVisionBox(overVideo = false, modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().background(Color.Red))
                    if (video) LocalColorVision.current.LeaveOutVideo()
                    ColorVisionBox(overVideo = true) { Box(Modifier.fillMaxSize(.5f).background(Color.Red)) }
                }
            }
        }
        fun pixels() = compose.onNode(isRoot()).captureToImage().toPixelMap().let { it[10, 10] to it[it.width - 10, it.height - 10] }
        assertEquals(Color.Red to Color.Red, pixels())

        vision.update(ColorBlindnessType.Protanopia, ColorVisionMode.Simulate, 1f)
        compose.waitForIdle()
        val (bars, page) = pixels()
        assertNotEquals(Color.Red, page)
        // Once, not twice
        assertEquals(page, bars)

        video = true
        compose.waitForIdle()
        assertEquals(page to Color.Red, pixels())
        video = false
        compose.waitForIdle()
        assertEquals(page to page, pixels())
    }

    @Test
    fun details_with_and_without_the_colors_of_the_cover() {
        val source = object : KmpApiService {
            override val baseUrl = "https://hoshi.example"
            override val serviceName = "hoshi"
        }
        val cover = Bitmap.createBitmap(32, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF1040C0.toInt()) }.asImageBitmap()
        val lists = TestLists(compose.activity)
        val koin = koinApplication {
            modules(module {
                single { SharedCoverBitmaps() }
                single { lists.repository }
                single { noListFit() }
            })
        }
        var coverColors by mutableStateOf(false)
        val green = tvColors(TvThemeColor.Green, Color.Black, amoled = false)
        compose.setContent {
            KoinIsolatedContext(koin) {
                TvTheme(green) {
                    DetailsContent(DetailsUi(KmpItemModel("Lantern", "", "/1", "", source), cover = cover, coverColors = coverColors), IdleDetailsActions)
                }
            }
        }
        fun corner() = compose.onNode(isRoot()).captureToImage().toPixelMap().let { it[it.width * 11 / 20, 5] }
        compose.waitForIdle()
        assertEquals(green.background, corner())
        coverColors = true
        // The colors are found on another thread
        compose.runUntil { corner() != green.background }
        corner().let { assertTrue("$it", it.blue > it.green && it.blue > it.red) }
        coverColors = false
        compose.runUntil { corner() == green.background }
    }

    @Test
    fun the_values_of_the_tv_stay_here() = runBlocking {
        tvThemeColor.set(TvThemeColor.Custom)
        tvCustomColor.set(TvCustomColor.Pink)
        tvCardSize.set(TvCardSize.Large)
        val processor = BackupSettingsProcessor()
        val backup = Buffer().also { processor.backup(it) }.readUtf8()
        val keys = listOf(DataStoreHandling.TV_THEME_COLOR, DataStoreHandling.TV_CUSTOM_COLOR, DataStoreHandling.TV_CARD_SIZE)
        keys.forEach { assertFalse(it, it in backup) }

        // Nor do those of another TV come here
        val theirs = keys.zip(listOf("Blue", "Orange", "Small")).joinToString { (key, value) -> "\"$key\":\"$value\"" }
        processor.restore(
            """{"stringSettings":{$theirs},"intSettings":{},"longSettings":{},"booleanSettings":{},"doubleSettings":{},"byteArraySettings":{}}""",
            Buffer(),
        )
        assertEquals(TvThemeColor.Custom, tvThemeColor.get())
        assertEquals(TvCustomColor.Pink, tvCustomColor.get())
        assertEquals(TvCardSize.Large, tvCardSize.get())
    }
}
