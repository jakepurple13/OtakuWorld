package com.programmersbox.animeworldtv.onboarding

import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isNotFocusable
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.datastore.core.DataStore
import androidx.lifecycle.Lifecycle
import androidx.tv.material3.MaterialTheme
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.SettingsScreen
import com.programmersbox.animeworldtv.settings.SettingsSection
import com.programmersbox.animeworldtv.settings.sections.AppearanceSection
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.ui.LookSweepHost
import com.programmersbox.animeworldtv.ui.TvAppearance
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvCustomColor
import com.programmersbox.animeworldtv.ui.TvSizes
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
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalColorSweep
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val CARD_SIZE = "Card size"
private const val VISION = "Color vision correction"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class LookStepTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val navigation = Navigation3Actions(TvHome)
    private val installer = object : ExtensionInstaller {
        override suspend fun refresh() = Unit
        override val catalogs = emptyFlow<Nothing>()
        override suspend fun installed() = emptySet<String>()
        override fun canInstallApks() = true
        override suspend fun awaitFront() = true
        override fun install(remote: KmpRemoteSources) = emptyFlow<DownloadAndInstallStatus>()
    }
    private val stored = MutableStateFlow(SettingsSerializer().defaultValue)
    private val settings = NewSettingsHandling(
        object : DataStore<Settings> {
            override val data = stored
            override suspend fun updateData(transform: suspend (Settings) -> Settings) = transform(stored.value).also { stored.value = it }
        }
    )
    private lateinit var appearance: TvAppearance
    private lateinit var onboarding: TvOnboarding

    /** Where each sweep began. */
    private val sweeps = mutableListOf<Offset>()
    private var inSettings by mutableStateOf(false)

    @Before
    fun newTv() {
        otakuDataStore = TestPreferences()
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
    }

    /** @param sweeps with the real sweep, which only a picture starts here */
    private fun show(fontScale: Float = 1f, sweeps: Boolean = false) {
        appearance = TvAppearance(settings)
        compose.runUntil { appearance.isKnown }
        onboarding = TvOnboarding(
            navigation, DataStoreHandling(), MutableStateFlow(null), ExtensionSetup(installer), ExtensionInstalls(installer), SourceRepository(),
            setOf(OnboardingStep.Look),
        )
        onboarding.start(withPhone = false)
        val koin = koinApplication {
            modules(module {
                single { settings }
                single { appearance }
                single { DataStoreHandling() }
                single<InAppNotifier> { DefaultInAppNotifier() }
            })
        }
        val sweep: (Offset, () -> Unit) -> Unit = { from, apply ->
            this.sweeps += from
            apply()
        }
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    TvTheme(appearance.colors, appearance.cardSize, appearance.colorVision) {
                        val page = @Composable {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).focusGroup()) {
                                when {
                                    inSettings -> SettingsScreen(mapOf(SettingsSection.Appearance to AppearanceSection))
                                    OnboardingKey in navigation.backStack -> OnboardingScreen(onboarding, OnboardingSteps)
                                }
                            }
                        }
                        if (sweeps) LookSweepHost({ true }, page) else CompositionLocalProvider(LocalColorSweep provides sweep, content = page)
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.passTime(500)
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun exists(text: String) = compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
    private fun color(theme: TvThemeColor) =
        compose.onNode(hasContentDescription(theme.name) and hasClickAction() and hasAnyAncestor(hasContentDescription("Theme")))

    private fun ok() = compose.press(Key.DirectionCenter)
    private fun hasFocus(text: String) = compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun waitForFocus(text: String) = compose.runUntil { hasFocus(text) }

    private fun goTo(text: String) {
        repeat(12) { if (!hasFocus(text)) compose.press(Key.DirectionDown) }
        compose.onNode(isFocused()).assert(hasText(text))
    }

    /** Opens [row] and picks [option] there. */
    private fun choose(row: String, option: String) {
        goTo(row)
        ok()
        compose.runUntil { compose.onAllNodes(isFocused() and hasText(row)).fetchSemanticsNodes().isEmpty() }
        repeat(12) { if (!hasFocus(option)) compose.press(Key.DirectionUp) }
        goTo(option)
        ok()
        waitForFocus(row)
    }

    /** From now on only [passTime] moves the clock, so that nobody rests by accident. */
    private fun stopClock() {
        compose.mainClock.autoAdvance = false
    }

    private fun move(key: Key, times: Int = 1) = repeat(times) {
        compose.press(key)
        compose.passTime(20)
    }

    private fun storedTheme() = runBlocking { tvThemeColor.get() }
    private fun waitForTheme(theme: TvThemeColor) {
        compose.waitUntil(5_000) {
            compose.passTime(20)
            storedTheme() == theme
        }
        assertEquals(theme, appearance.look.theme)
        assertEquals(tvColors(theme, appearance.look.custom.color, appearance.look.amoled).primary, appearance.colors.primary)
    }

    /** Longer than any rest. */
    private fun assertNothingChanges(theme: TvThemeColor) {
        val count = sweeps.size
        compose.passTime(1_000)
        assertEquals(theme, appearance.look.theme)
        assertEquals(theme, storedTheme())
        assertEquals(count, sweeps.size)
    }

    private fun assertCameFrom(theme: TvThemeColor) {
        val middle = color(theme).fetchSemanticsNode().boundsInRoot.center
        assertEquals(middle.x, sweeps.last().x, 1f)
        assertEquals(middle.y, sweeps.last().y, 1f)
    }

    @Test
    fun resting_chooses() {
        show()
        compose.press(Key.DirectionUp)
        color(TvThemeColor.Crimson).assertIsFocused().assertIsSelected()
        stopClock()
        move(Key.DirectionRight, times = 5)
        color(TvThemeColor.Magenta).assertIsFocused()
        compose.passTime(320)
        assertEquals(TvThemeColor.Crimson, appearance.look.theme)
        waitForTheme(TvThemeColor.Magenta)
        assertEquals(1, sweeps.size)
        assertCameFrom(TvThemeColor.Magenta)
        color(TvThemeColor.Magenta).assertIsFocused().assertIsSelected()
        assertNothingChanges(TvThemeColor.Magenta)

        // At once, and the rest after it changes nothing more
        compose.press(Key.DirectionLeft)
        ok()
        assertEquals(TvThemeColor.Cyan, appearance.look.theme)
        waitForTheme(TvThemeColor.Cyan)
        assertEquals(2, sweeps.size)
        assertCameFrom(TvThemeColor.Cyan)
        assertNothingChanges(TvThemeColor.Cyan)
    }

    /** From the last color, as somebody with a remote does it. */
    @Test
    fun walking_back_to_next_chooses_nothing() {
        runBlocking { tvThemeColor.set(TvThemeColor.Custom) }
        show()
        compose.press(Key.DirectionUp)
        color(TvThemeColor.Custom).assertIsFocused()
        stopClock()
        repeat(6) {
            // About 300 ms with the press itself
            compose.press(Key.DirectionLeft)
            compose.passTime(240)
        }
        color(TvThemeColor.Crimson).assertIsFocused()
        move(Key.DirectionLeft)
        row("Next").assertIsFocused()
        assertNothingChanges(TvThemeColor.Custom)
        assertEquals(0, sweeps.size)
    }

    @Test
    fun a_held_key_is_no_rest() {
        runBlocking { tvThemeColor.set(TvThemeColor.Custom) }
        show()
        compose.press(Key.DirectionUp)
        stopClock()
        // All the way, with the repeats of a remote
        compose.hold(Key.DirectionLeft)
        compose.onNode(isRoot()).performKeyInput { repeat(6) { pressKey(Key.DirectionLeft) } }
        row("Next").assertIsFocused()
        assertNothingChanges(TvThemeColor.Custom)

        // However long the first repeat takes
        move(Key.DirectionUp)
        compose.onNode(isRoot()).performKeyInput { keyDown(Key.DirectionLeft) }
        color(TvThemeColor.Magenta).assertIsFocused()
        assertNothingChanges(TvThemeColor.Custom)
        assertEquals(0, sweeps.size)
        compose.onNode(isRoot()).performKeyInput { keyUp(Key.DirectionLeft) }
        compose.passTime(320)
        assertEquals(TvThemeColor.Custom, appearance.look.theme)
        waitForTheme(TvThemeColor.Magenta)
        assertEquals(1, sweeps.size)

        // Let go in another row, which this row doesn't see
        move(Key.DirectionLeft, times = 4)
        compose.onNode(isRoot()).performKeyInput { keyDown(Key.DirectionLeft) }
        compose.onNode(isRoot()).performKeyInput { keyUp(Key.DirectionLeft) }
        move(Key.DirectionLeft)
        row("Next").assertIsFocused()
        move(Key.DirectionUp)
        color(TvThemeColor.Magenta).assertIsFocused()
        assertNothingChanges(TvThemeColor.Magenta)
        move(Key.DirectionRight)
        waitForTheme(TvThemeColor.Custom)
    }

    @Test
    fun the_name_of_the_color_is_under_the_circles() {
        show()
        val name = compose.onNodeWithTag(COLOR_NAME_TAG)
        name.assert(hasText("Crimson"))
        // The circle says it already
        name.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility))
        val place = name.getBoundsInRoot()
        compose.press(Key.DirectionUp)
        stopClock()
        TvThemeColor.entries.drop(1).forEach {
            move(Key.DirectionRight)
            name.assert(hasText(it.name))
            assertEquals(place.top, name.getBoundsInRoot().top)
            assertEquals(place.bottom, name.getBoundsInRoot().bottom)
        }
        assertTrue(place.top >= color(TvThemeColor.Green).getBoundsInRoot().bottom)
        assertTrue(place.bottom <= samples()[0].getBoundsInRoot().top)
        move(Key.DirectionDown)
        name.assert(hasText("Crimson"))
        assertEquals(TvThemeColor.Crimson, appearance.look.theme)
    }

    @Test
    fun coming_back_lands_on_the_current_color() {
        runBlocking { tvThemeColor.set(TvThemeColor.Green) }
        show()
        stopClock()
        move(Key.DirectionUp)
        color(TvThemeColor.Green).assertIsFocused()
        move(Key.DirectionDown)
        row(CARD_SIZE).assertIsFocused()
        move(Key.DirectionUp)
        color(TvThemeColor.Green).assertIsFocused()
        // Leaves from another one
        move(Key.DirectionRight, times = 3)
        move(Key.DirectionDown)
        move(Key.DirectionUp)
        color(TvThemeColor.Green).assertIsFocused()

        // Within the row first
        move(Key.DirectionLeft, times = 2)
        color(TvThemeColor.Crimson).assertIsFocused()
        move(Key.DirectionLeft)
        row("Next").assertIsFocused()
        move(Key.DirectionUp)
        color(TvThemeColor.Green).assertIsFocused()
        assertNothingChanges(TvThemeColor.Green)
        assertEquals(0, sweeps.size)
    }

    @Test
    fun leaving_before_the_rest() {
        show()
        compose.press(Key.DirectionUp)
        stopClock()
        // To another row
        move(Key.DirectionRight)
        move(Key.DirectionDown)
        assertNothingChanges(TvThemeColor.Crimson)

        // The app
        move(Key.DirectionUp)
        move(Key.DirectionRight)
        color(TvThemeColor.Blue).assertIsFocused()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertNothingChanges(TvThemeColor.Crimson)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertNothingChanges(TvThemeColor.Crimson)
        color(TvThemeColor.Crimson).assertIsFocused()

        // The step
        move(Key.DirectionRight)
        compose.pressBack()
        assertEquals(listOf(WelcomeKey), navigation.backStack.toList())
        assertNothingChanges(TvThemeColor.Crimson)
        assertEquals(0, sweeps.size)
    }

    /** Making the colors takes a while, and focus can be elsewhere by then. */
    @Test
    fun the_sweep_begins_where_the_color_was_chosen() {
        show()
        compose.press(Key.DirectionUp)
        stopClock()
        compose.onNode(isRoot()).performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionCenter)
            pressKey(Key.DirectionDown)
        }
        waitForTheme(TvThemeColor.Blue)
        row(CARD_SIZE).assertIsFocused()
        compose.passTime(500)
        assertCameFrom(TvThemeColor.Blue)
    }

    /** In the corner that a sweep reaches last. Taking the picture draws the app, which a sweep waits for. */
    private fun corner(): Color = compose.onNode(isRoot()).captureToImage().toPixelMap()[955, 535]

    private fun waitForColors(theme: TvThemeColor) {
        val primary = tvColors(theme, appearance.look.custom.color, amoled = false).primary
        compose.waitUntil(5_000) {
            compose.passTime(16)
            corner()
            appearance.colors.primary == primary
        }
    }

    private fun backgroundOf(theme: TvThemeColor) = tvColors(theme, Color.Black, amoled = false).background

    @Test
    fun another_color_during_a_sweep() {
        show(sweeps = true)
        compose.press(Key.DirectionUp)
        stopClock()
        compose.press(Key.DirectionRight)
        waitForColors(TvThemeColor.Blue)
        compose.passTime(100)
        assertEquals(backgroundOf(TvThemeColor.Crimson), corner())
        compose.press(Key.DirectionRight)
        ok()
        waitForColors(TvThemeColor.Green)
        compose.passTime(100)
        // The first one is over, and only the new one is on the screen
        assertEquals(backgroundOf(TvThemeColor.Blue), corner())
        compose.passTime(1_500)
        assertEquals(backgroundOf(TvThemeColor.Green), corner())
        color(TvThemeColor.Green).assertIsFocused()
        waitForTheme(TvThemeColor.Green)
    }

    @Test
    fun many_quick_choices_end_with_the_last() {
        show(sweeps = true)
        compose.press(Key.DirectionUp)
        stopClock()
        compose.onNode(isRoot()).performKeyInput {
            repeat(5) {
                pressKey(Key.DirectionRight)
                pressKey(Key.DirectionCenter)
            }
        }
        waitForColors(TvThemeColor.Magenta)
        // No longer than one sweep takes
        compose.passTime(800)
        assertEquals(backgroundOf(TvThemeColor.Magenta), corner())
        waitForTheme(TvThemeColor.Magenta)
    }

    @Test
    fun custom_shows_its_colors() {
        show()
        assertFalse(exists("Custom color"))
        compose.press(Key.DirectionUp)
        stopClock()
        move(Key.DirectionRight, times = 6)
        waitForTheme(TvThemeColor.Custom)
        compose.mainClock.autoAdvance = true
        compose.runUntil { exists("Custom color") }
        color(TvThemeColor.Custom).assertIsFocused()
        choose("Custom color", "Sky")
        compose.runUntil { runBlocking { tvCustomColor.get() } == TvCustomColor.Sky }
        assertEquals(TvCustomColor.Sky, appearance.look.custom)

        compose.press(Key.DirectionUp)
        color(TvThemeColor.Custom).assertIsFocused()
        stopClock()
        move(Key.DirectionLeft)
        waitForTheme(TvThemeColor.Magenta)
        compose.mainClock.autoAdvance = true
        compose.runUntil { !exists("Custom color") }
        color(TvThemeColor.Magenta).assertIsFocused()
    }

    private fun samples() = compose.onAllNodesWithTag(SAMPLE_TAG)

    @Test
    fun covers_follow_the_card_size() {
        show()
        compose.press(Key.DirectionUp)
        listOf(TvCardSize.Small, TvCardSize.Large, TvCardSize.Normal).forEach { size ->
            choose(CARD_SIZE, size.name)
            compose.runUntil { appearance.cardSize == size }
            assertEquals(size, runBlocking { tvCardSize.get() })
            compose.waitForIdle()
            val count = samples().fetchSemanticsNodes().size
            assertTrue("$count", count >= 3)
            repeat(count) {
                samples()[it].assert(isNotFocusable())
                val bounds = samples()[it].getBoundsInRoot()
                assertEquals(size.cover.width.value, bounds.width.value, .5f)
                assertEquals(size.cover.height.value, bounds.height.value, .5f)
                assertTrue("$bounds", bounds.right <= 960.dp - TvSizes.SafeX)
            }
        }
    }

    @Test
    fun color_vision_is_one_row() {
        show()
        compose.press(Key.DirectionUp)
        goTo(VISION)
        row(VISION).assert(hasText("Off"))
        assertFalse(exists("Strength"))
        ok()
        waitForFocus("Off")
        assertFalse(exists("Strength"))
        goTo("Deuteranopia")
        ok()
        compose.runUntil { stored.value.colorBlindnessType == ColorBlindnessType.Deuteranopia && exists("Strength") }
        compose.onNode(isFocused()).assert(hasText("Deuteranopia"))
        goTo("Simulate")
        ok()
        compose.runUntil { stored.value.colorVisionMode == ColorVisionMode.Simulate }
        goTo("Strength")
        compose.press(Key.DirectionRight, times = 2)
        compose.press(Key.DirectionLeft)
        compose.runUntil { stored.value.colorVisionStrength == .8f }
        compose.onNode(isFocused()).assert(hasText("80%", substring = true))
        compose.pressBack()
        waitForFocus(VISION)
        row(VISION).assert(hasText("Deuteranopia"))
        assertFalse(exists("Strength"))
        assertFalse(exists("Color vision mode"))
    }

    @Test
    fun a_held_key_changes_the_strength_as_in_settings() {
        fun full() = stored.value.copy(colorBlindnessType = ColorBlindnessType.Tritanopia, colorVisionStrength = 1f)
        stored.value = full()
        show()
        compose.press(Key.DirectionUp)
        goTo(VISION)
        ok()
        waitForFocus("Tritanopia")
        goTo("Strength")
        compose.hold(Key.DirectionLeft)
        val inPanel = stored.value.colorVisionStrength
        compose.pressBack()

        stored.value = full()
        showSettings()
        goTo("Strength")
        compose.hold(Key.DirectionLeft)
        assertEquals(stored.value.colorVisionStrength, inPanel)
        assertTrue("$inPanel", checkNotNull(inPanel) < .9f)
    }

    @Test
    @Config(sdk = [30])
    fun no_color_vision_before_android_12() {
        stored.value = stored.value.copy(colorBlindnessType = ColorBlindnessType.Tritanopia)
        show()
        compose.press(Key.DirectionUp)
        goTo("Color details from cover")
        compose.press(Key.DirectionDown, times = 2)
        row("Color details from cover").assertIsFocused()
        assertFalse(exists(VISION))
    }

    private fun showSettings() {
        inSettings = true
        waitForFocus("Appearance")
        compose.press(Key.DirectionRight)
        waitForFocus("Theme")
    }

    @Test
    fun same_as_settings() {
        show()
        compose.press(Key.DirectionUp)
        stopClock()
        move(Key.DirectionRight, times = 6)
        waitForTheme(TvThemeColor.Custom)
        compose.mainClock.autoAdvance = true
        compose.runUntil { exists("Custom color") }
        choose("Custom color", "Teal")
        choose(CARD_SIZE, "Large")
        goTo("AMOLED black")
        ok()
        goTo("Color details from cover")
        ok()
        compose.runUntil { stored.value.amoledMode && !stored.value.usePalette }
        goTo(VISION)
        ok()
        waitForFocus("Off")
        goTo("Deuteranopia")
        ok()
        compose.runUntil { exists("Strength") }
        goTo("Simulate")
        ok()
        goTo("Strength")
        compose.press(Key.DirectionRight)
        compose.runUntil { stored.value.colorVisionStrength == .8f }
        compose.pressBack()

        showSettings()
        row("Theme").assert(hasText("Custom"))
        row("Custom color").assert(hasText("Teal"))
        row("AMOLED black").assertIsOn()
        row("Color details from cover").assertIsOff()
        row(CARD_SIZE).assert(hasText("Large"))
        goTo("Strength")
        row(VISION).assert(hasText("Deuteranopia"))
        row("Color vision mode").assert(hasText("Simulate"))
        row("Strength").assert(hasText("80%"))
        compose.press(Key.DirectionLeft, times = 3)
        compose.runUntil { stored.value.colorVisionStrength == .5f }
        compose.press(Key.DirectionUp, times = 12)
        waitForFocus("Theme")
        choose("Custom color", "Sky")
        compose.runUntil { runBlocking { tvCustomColor.get() } == TvCustomColor.Sky }
        goTo("AMOLED black")
        ok()
        goTo("Color details from cover")
        ok()
        compose.runUntil { !stored.value.amoledMode && stored.value.usePalette }
        choose(CARD_SIZE, "Small")
        compose.runUntil { runBlocking { tvCardSize.get() } == TvCardSize.Small }
        choose(VISION, "Tritanopia")
        choose("Color vision mode", "Correct")

        inSettings = false
        waitForFocus("Next")
        compose.press(Key.DirectionUp)
        color(TvThemeColor.Custom).assertIsFocused().assertIsSelected()
        row("Custom color").assert(hasText("Sky"))
        row(CARD_SIZE).assert(hasText("Small"))
        row("AMOLED black").assertIsOff()
        row("Color details from cover").assertIsOn()
        goTo(VISION)
        row(VISION).assert(hasText("Tritanopia"))
        ok()
        waitForFocus("Tritanopia")
        row("Correct").assertIsSelected()
        goTo("Strength")
        compose.onNode(isFocused()).assert(hasText("50%", substring = true))
        compose.pressBack()

        // The theme itself, which would have hidden the row above
        showSettings()
        choose("Theme", "Yellow")
        compose.runUntil { storedTheme() == TvThemeColor.Yellow }
        inSettings = false
        waitForFocus("Next")
        compose.press(Key.DirectionUp)
        color(TvThemeColor.Yellow).assertIsFocused().assertIsSelected()
        assertFalse(exists("Custom color"))
    }

    private fun isCutOff(text: String): Boolean {
        val results = mutableListOf<TextLayoutResult>()
        val node = compose.onNode(hasText(text) and !hasClickAction(), useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(checkNotNull(node.config[SemanticsActions.GetTextLayoutResult].action).invoke(results))
        return results.single().run { hasVisualOverflow || (0 until lineCount).any(::isLineEllipsized) }
    }

    @Test
    fun all_of_it_fits_without_scrolling() {
        show()
        compose.press(Key.DirectionUp)
        assertTrue(row(VISION).getBoundsInRoot().bottom <= 540.dp - TvSizes.SafeY)
    }

    @Test
    fun large_text_and_large_cards() {
        // A TV scrolls a list in another way than a phone
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        runBlocking {
            tvThemeColor.set(TvThemeColor.Custom)
            tvCardSize.set(TvCardSize.Large)
        }
        show(fontScale = 1.3f)
        val next = row("Next").getBoundsInRoot()
        val text = compose.onNodeWithText("Pick a color.", substring = true).getBoundsInRoot()
        assertTrue("$text $next", text.bottom <= next.top && next.bottom <= 542.dp - TvSizes.SafeY)
        compose.press(Key.DirectionUp)
        color(TvThemeColor.Custom).assertIsFocused()
        assertTrue(color(TvThemeColor.Custom).getBoundsInRoot().run { top >= TvSizes.SafeY && right <= 960.dp - TvSizes.SafeX + 4.dp })
        listOf("Custom color", CARD_SIZE, "AMOLED black", "Color details from cover", VISION).forEach {
            compose.press(Key.DirectionDown)
            val bounds = row(it).assertIsFocused().getBoundsInRoot()
            assertTrue("$it $bounds", bounds.top >= TvSizes.SafeY - 2.dp && bounds.bottom <= 542.dp - TvSizes.SafeY && bounds.height >= 46.dp)
            assertFalse(it, isCutOff(it))
        }
        compose.press(Key.DirectionUp, times = 5)
        color(TvThemeColor.Custom).assertIsFocused()
        assertTrue(color(TvThemeColor.Custom).getBoundsInRoot().top >= TvSizes.SafeY)
    }
}
