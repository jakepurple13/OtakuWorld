package com.programmersbox.animeworldtv.ui

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.tv.material3.MaterialTheme
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.runDefaultDispatcher
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalColorSweep
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException
import java.time.Duration

/** How a look that the user picks gets to the screen and to the store. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class TvAppearanceTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Writes wait for [gate], and then fail while [isFull]. */
    private class Disk<T>(private val store: DataStore<T>) : DataStore<T> by store {
        var gate = CompletableDeferred(Unit)
        var isFull = false
        var writes = 0

        override suspend fun updateData(transform: suspend (T) -> T): T {
            gate.await()
            if (isFull) throw IOException("No space left on device")
            writes++
            return store.updateData(transform)
        }
    }

    private val stored = MutableStateFlow(SettingsSerializer().defaultValue)
    private val settingsDisk = Disk(
        object : DataStore<Settings> {
            override val data = stored
            override suspend fun updateData(transform: suspend (Settings) -> Settings) = transform(stored.value).also { stored.value = it }
        }
    )
    private val disk = Disk<Preferences>(TestPreferences())
    private val notifier = DefaultInAppNotifier()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var appearance: TvAppearance
    private lateinit var start: TvLook

    @Before
    fun newPreferences() {
        otakuDataStore = disk
        appearance = TvAppearance(NewSettingsHandling(settingsDisk))
        compose.runUntil { appearance.isKnown }
        start = appearance.look
        assertEquals(TvLook(TvThemeColor.Crimson, TvCustomColor.Orange, amoled = false), start)
    }

    @After
    fun stop() = scope.cancel()

    private fun change(look: TvLook, sweep: ((Offset, () -> Unit) -> Unit)? = null): Deferred<Result<Unit>> = compose.runOnUiThread<Deferred<Result<Unit>>> {
        scope.async(start = CoroutineStart.UNDISPATCHED) { runCatching { appearance.change(look, Offset(10f, 10f), sweep) } }
    }

    private fun Deferred<Result<Unit>>.result(): Result<Unit> {
        compose.runUntil { isCompleted }
        return runBlocking { await() }
    }

    private fun colorsOf(look: TvLook) = tvColors(look.theme, look.custom.color, look.amoled)
    private fun assertShown(look: TvLook) {
        assertEquals(look, appearance.look)
        assertEquals(colorsOf(look).primary, appearance.colors.primary)
        assertEquals(colorsOf(look).background, appearance.colors.background)
    }

    private fun storedLook() = runBlocking { TvLook(tvThemeColor.get(), tvCustomColor.get(), stored.value.amoledMode) }

    /** Lets the look do what it shouldn't. Twice, because one look can lead to another. */
    private fun settle() {
        // Not `waitForIdle`, which waits two seconds for content: these tests show none
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        repeat(2) {
            runDefaultDispatcher()
            main.idle()
        }
    }

    @Test
    fun the_new_colors_are_there_when_the_sweep_starts() {
        disk.gate = CompletableDeferred()
        val green = start.copy(theme = TvThemeColor.Green)
        var apply: (() -> Unit)? = null
        val change = change(green) { from, it ->
            assertEquals(Offset(10f, 10f), from)
            apply = it
        }
        compose.runUntil { apply != null }
        // The picture of the old ones is taken now
        assertSame(TvColors, appearance.colors)

        compose.runOnUiThread {
            apply!!()
            assertShown(green)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertShown(green)
        assertEquals(start, storedLook())
        disk.gate.complete(Unit)
        assertTrue(change.result().isSuccess)
        assertEquals(green, storedLook())
    }

    @Test
    fun the_store_follows() {
        val look = TvLook(TvThemeColor.Custom, TvCustomColor.Sky, amoled = true)
        var shown = TvColors
        val change = change(look) { _, apply ->
            apply()
            shown = appearance.colors
        }
        assertTrue(change.result().isSuccess)
        assertEquals(look, storedLook())
        settle()
        assertShown(look)
        assertSame(shown, appearance.colors)
        // Only what is new
        assertTrue(change(look.copy(theme = TvThemeColor.Blue)).result().isSuccess)
        assertEquals(3, disk.writes)
        assertEquals(1, settingsDisk.writes)

        // The phone's sync, or a restore
        stored.value = stored.value.copy(amoledMode = false)
        compose.runUntil { appearance.colors.background != Color.Black }
        assertShown(look.copy(theme = TvThemeColor.Blue, amoled = false))
    }

    @Test
    fun a_failed_write_shows_what_is_stored() {
        settingsDisk.isFull = true
        assertTrue(change(start.copy(theme = TvThemeColor.Green, amoled = true)).result().exceptionOrNull() is IOException)
        val green = start.copy(theme = TvThemeColor.Green)
        compose.runUntil { appearance.look == green && appearance.colors.background == colorsOf(green).background }
        assertShown(green)
        assertEquals(green, storedLook())

        disk.isFull = true
        assertTrue(change(start.copy(theme = TvThemeColor.Blue)).result().isFailure)
        compose.runUntil { appearance.colors.primary == colorsOf(green).primary }
        assertShown(green)
    }

    @Test
    fun looks_in_quick_succession_never_bring_an_old_one_back() {
        val firstWrite = CompletableDeferred<Unit>()
        disk.gate = firstWrite
        val first = change(start.copy(theme = TvThemeColor.Green))
        compose.runUntil { appearance.colors !== TvColors }
        val blue = start.copy(theme = TvThemeColor.Blue)
        val second = change(blue)
        // Made from the one before, although nothing of that is on the screen yet
        assertEquals(blue, appearance.look)
        val last = appearance.look.copy(amoled = true)
        val third = change(last)
        compose.runUntil { appearance.colors.background == Color.Black }
        assertShown(last)

        // Green is stored now, and the others aren't
        disk.gate = CompletableDeferred()
        firstWrite.complete(Unit)
        assertTrue(first.result().isSuccess)
        assertEquals(TvThemeColor.Green, storedLook().theme)
        settle()
        assertShown(last)
        disk.gate.complete(Unit)
        listOf(second, third).forEach { assertTrue(it.result().isSuccess) }
        settle()
        assertShown(last)
        assertEquals(last, storedLook())
    }

    @Test
    fun a_sweep_that_starts_late_does_not_bring_its_look_back() {
        var applyGreen: (() -> Unit)? = null
        val first = change(start.copy(theme = TvThemeColor.Green)) { _, apply -> applyGreen = apply }
        compose.runUntil { applyGreen != null }
        val blue = start.copy(theme = TvThemeColor.Blue)
        assertTrue(change(blue).result().isSuccess)
        // At once: what is stored would bring blue back a moment later
        compose.runOnUiThread {
            applyGreen!!()
            assertShown(blue)
        }
        assertTrue(first.result().isSuccess)
        settle()
        assertShown(blue)
        assertEquals(blue, storedLook())
    }

    @Test
    fun a_sweep_that_never_starts_does_not_hold_up_the_look() {
        val green = start.copy(theme = TvThemeColor.Green)
        var isAsked = false
        val change = change(green) { _, _ -> isAsked = true }
        compose.runUntil { isAsked }
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            change.isCompleted
        }
        assertShown(green)
        assertEquals(green, storedLook())
    }

    @Test
    fun a_sweep_that_starts_after_the_limit_changes_nothing() {
        var applyGreen: (() -> Unit)? = null
        val change = change(start.copy(theme = TvThemeColor.Green)) { _, apply -> applyGreen = apply }
        compose.runUntil { applyGreen != null }
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            change.isCompleted
        }
        val stored = start.copy(theme = TvThemeColor.Blue)
        runBlocking { tvThemeColor.set(TvThemeColor.Blue) }
        compose.runUntil { appearance.look == stored && appearance.colors.primary == colorsOf(stored).primary }
        compose.runOnUiThread { applyGreen!!() }
        settle()
        assertShown(stored)
    }

    @Test
    fun one_store_that_fails_does_not_keep_the_others_from_storing() {
        disk.isFull = true
        assertTrue(change(TvLook(TvThemeColor.Custom, TvCustomColor.Sky, amoled = true)).result().exceptionOrNull() is IOException)
        val rest = start.copy(amoled = true)
        assertEquals(rest, storedLook())
        compose.runUntil { appearance.look == rest && appearance.colors.primary == TvColors.primary }
        assertShown(rest)
    }

    @Test
    fun a_failed_write_while_a_newer_look_waits() {
        val firstWrite = CompletableDeferred<Unit>()
        disk.gate = firstWrite
        val first = change(start.copy(theme = TvThemeColor.Green))
        compose.runUntil { appearance.colors !== TvColors }
        val blue = start.copy(theme = TvThemeColor.Blue)
        val second = change(blue)
        compose.runUntil { appearance.colors.primary == colorsOf(blue).primary }

        disk.gate = CompletableDeferred()
        disk.isFull = true
        firstWrite.complete(Unit)
        assertTrue(first.result().isFailure)
        settle()
        assertShown(blue)
        disk.isFull = false
        disk.gate.complete(Unit)
        assertTrue(second.result().isSuccess)
        settle()
        assertShown(blue)
        assertEquals(blue, storedLook())
    }

    @Test
    fun a_value_that_is_restored_during_a_write_shows_after_it() {
        disk.gate = CompletableDeferred()
        val green = start.copy(theme = TvThemeColor.Green)
        val change = change(green)
        compose.runUntil { appearance.colors !== TvColors }
        stored.value = stored.value.copy(amoledMode = true)
        settle()
        assertShown(green)
        disk.gate.complete(Unit)
        assertTrue(change.result().isSuccess)
        val both = green.copy(amoled = true)
        compose.runUntil { appearance.colors.background == Color.Black }
        assertShown(both)
        assertEquals(both, storedLook())
    }

    private lateinit var changeLook: (TvLook) -> Unit

    private fun show(content: @Composable () -> Unit) {
        val koin = koinApplication {
            modules(module {
                single { appearance }
                single<InAppNotifier> { notifier }
            })
        }
        compose.setContent {
            KoinIsolatedContext(koin) {
                TvTheme(appearance.colors) { content() }
            }
        }
        compose.waitForIdle()
    }

    /** A page in the color of the background, and one chip in the middle. */
    @Composable
    private fun Page(onClick: () -> Unit = {}) {
        val change = rememberLookChange()
        changeLook = change
        val memory = rememberTvFocusMemory()
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary)) {
            TvChip("Color", selected = false, onClick = onClick, modifier = Modifier.offset(x = 480.dp, y = 270.dp).focusMemory(memory, "color"))
        }
        RestoreFocus(memory, listOf("color"), "color")
    }

    @Test
    fun from_the_item_with_focus() {
        val origins = mutableListOf<Offset>()
        show {
            CompositionLocalProvider(LocalColorSweep provides { from, apply -> origins += from; apply() }) {
                Page { changeLook(start.copy(theme = TvThemeColor.Green)) }
            }
        }
        compose.press(Key.DirectionCenter)
        compose.runUntil { origins.isNotEmpty() }
        val middle = compose.onNode(hasText("Color") and isFocused()).fetchSemanticsNode().boundsInRoot.center
        assertEquals(1, origins.size)
        assertEquals(middle.x, origins.single().x, 1f)
        assertEquals(middle.y, origins.single().y, 1f)
        assertTrue(middle.x > 480 && middle.y > 270)
    }

    private fun picture() = compose.onNode(isRoot()).captureToImage().toPixelMap()
    private fun PixelMap.corner() = this[2, 2]
    private fun PixelMap.beforeChip() = this[width / 2 - 20, height / 2 - 10]
    private fun PixelMap.colors() = buildSet { for (x in 0 until width step 4) for (y in 0 until height step 4) add(this@colors[x, y]) }

    /** Until the colors change, with the clock stopped. A sweep waits for the app to be drawn, which only a picture does here. */
    private fun waitForColors(look: TvLook) = compose.waitUntil(5_000) {
        compose.passTime(16)
        picture()
        appearance.colors.primary == colorsOf(look).primary
    }

    @Test
    fun a_second_change_ends_the_first() {
        val green = start.copy(theme = TvThemeColor.Green)
        val blue = start.copy(theme = TvThemeColor.Blue)
        show { LookSweepHost({ true }) { Page() } }
        val crimson = picture().corner()
        assertEquals(TvColors.primary, crimson)
        compose.mainClock.autoAdvance = false

        compose.runOnUiThread { changeLook(green) }
        waitForColors(green)
        compose.passTime(240)
        picture().let {
            assertEquals(crimson, it.corner())
            assertEquals(colorsOf(green).primary, it.beforeChip())
        }

        compose.runOnUiThread { changeLook(blue) }
        waitForColors(blue)
        compose.passTime(240)
        picture().let {
            // What was there without the first sweep
            assertEquals(colorsOf(green).primary, it.corner())
            assertEquals(colorsOf(blue).primary, it.beforeChip())
            assertFalse(crimson in it.colors())
        }
        compose.passTime(1_000)
        picture().let {
            assertEquals(colorsOf(blue).primary, it.corner())
            assertFalse(colorsOf(green).primary in it.colors())
        }
        compose.mainClock.autoAdvance = true
        compose.runUntil { storedLook() == blue }
        assertShown(blue)
    }

    @Test
    fun reduced_motion() {
        var sweeps = 0
        show {
            CompositionLocalProvider(LocalReducedMotionOverride provides true, LocalColorSweep provides { _, apply -> sweeps++; apply() }) { Page() }
        }
        val green = start.copy(theme = TvThemeColor.Green)
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { changeLook(green) }
        waitForColors(green)
        // One frame to draw them. A sweep takes nine times as long.
        compose.passTime(16)
        assertFalse(TvColors.primary in picture().colors())
        assertEquals(0, sweeps)
    }

    @Test
    fun no_sweep_over_a_video() {
        var hasVideo by mutableStateOf(true)
        lateinit var sweep: (Offset, () -> Unit) -> Unit
        show {
            LookSweepHost({ !hasVideo }) {
                sweep = LocalColorSweep.current!!
                Page()
            }
        }
        var applied = 0
        compose.runOnUiThread {
            sweep(Offset.Zero) { applied++ }
            assertEquals(1, applied)
            hasVideo = false
            sweep(Offset.Zero) { applied++ }
            assertEquals(1, applied)
        }
        compose.runUntil {
            picture()
            applied == 2
        }
    }

    @Test
    fun the_user_hears_of_a_failed_write() {
        show { Page() }
        disk.isFull = true
        compose.runOnUiThread { changeLook(start.copy(theme = TvThemeColor.Green)) }
        compose.runUntil { notifier.banners.value.any { it.title == "Couldn't save that" } }
        compose.runUntil { appearance.colors.primary == TvColors.primary }
        assertShown(start)
        assertNotEquals(TvThemeColor.Green, storedLook().theme)
    }
}
