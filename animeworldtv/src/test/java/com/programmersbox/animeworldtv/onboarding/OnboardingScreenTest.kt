package com.programmersbox.animeworldtv.onboarding

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.isCutOff
import com.programmersbox.animeworldtv.onboarding.OnboardingStep.Look
import com.programmersbox.animeworldtv.onboarding.OnboardingStep.Player
import com.programmersbox.animeworldtv.onboarding.OnboardingStep.Sources
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.ItemsRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvChip
import com.programmersbox.animeworldtv.ui.TvColors
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The frame around steps of its own. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class OnboardingScreenTest {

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
    private val pressed = mutableListOf<String>()
    private var contents = testSteps { pressed += it }
    private lateinit var onboarding: TvOnboarding

    @Before
    fun newTv() {
        otakuDataStore = TestPreferences()
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
    }

    private fun newOnboarding() = TvOnboarding(
        navigation, DataStoreHandling(), MutableStateFlow(null), ExtensionSetup(installer), ExtensionInstalls(installer), SourceRepository(),
        contents.keys,
    )

    private fun show(fontScale: Float = 1f, cards: TvCardSize = TvCardSize.Normal, isReduced: Boolean = true, settled: Boolean = true) {
        onboarding = newOnboarding()
        onboarding.start(withPhone = false)
        compose.setContent {
            CompositionLocalProvider(
                LocalReducedMotionOverride provides isReduced,
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
            ) {
                TvTheme(TvColors, cards) {
                    Box(Modifier.focusGroup()) { if (OnboardingKey in navigation.backStack) OnboardingScreen(onboarding, contents) }
                }
            }
        }
        compose.waitForIdle()
        if (settled) settle()
    }

    /** Until the next press counts. */
    private fun settle() = compose.passTime(500)
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun assertFocused(text: String) = compose.onNode(hasText(text) and hasClickAction()).assertIsFocused()

    private fun assertStep(step: OnboardingStep) {
        assertEquals(step, onboarding.step.value)
        compose.onNodeWithText("Step ${step.name}").assertIsDisplayed()
        compose.onNodeWithText("${step.name} 1").assertExists()
    }

    @Test
    fun next_has_focus_on_every_step() {
        show()
        AllSteps.forEachIndexed { index, step ->
            assertStep(step)
            assertFocused("Next")
            compose.onNode(hasContentDescription("Step ${index + 1} of ${AllSteps.size}")).assertExists()
            ok()
            settle()
        }
        compose.runUntil { navigation.backStack.toList() == listOf(TvHome) }
    }

    @Test
    fun back() {
        show()
        ok()
        settle()
        compose.press(Key.DirectionUp)
        assertFocused("Sources 1")
        // Not to the left side first, and focus isn't lost with its row
        compose.pressBack()
        assertStep(Look)
        assertFocused("Next")
        settle()
        compose.pressBack()
        assertEquals(listOf(WelcomeKey), navigation.backStack.toList())
    }

    @Test
    fun two_presses_move_one_step() {
        show()
        ok()
        assertStep(Sources)
        ok()
        assertStep(Sources)
        settle()
        ok()
        assertStep(Player)
        settle()
        compose.pressBack()
        compose.pressBack()
        assertStep(Sources)
        settle()
        compose.pressBack()
        assertStep(Look)
    }

    /** Two presses that come before anything is drawn in between. */
    @Test
    fun two_presses_in_one_frame() {
        show()
        compose.mainClock.autoAdvance = false
        compose.onNode(isRoot()).performKeyInput {
            repeat(2) {
                keyDown(Key.DirectionCenter)
                keyUp(Key.DirectionCenter)
            }
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertStep(Sources)
    }

    // The second of two quick presses on Welcome comes here
    @Test
    fun a_press_right_after_it_opened() {
        show(settled = false)
        ok()
        compose.pressBack()
        assertStep(Look)
        settle()
        ok()
        assertStep(Sources)
    }

    // Its first press was for the page before
    @Test
    fun ok_that_is_still_held_does_nothing() {
        show()
        compose.runOnUiThread {
            compose.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 5))
            compose.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        }
        compose.waitForIdle()
        assertStep(Look)
        ok()
        assertStep(Sources)
    }

    @Test
    fun the_ways_between_both_sides() {
        show()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionLeft)
        assertFocused("Next")
        compose.press(Key.DirectionRight)
        assertFocused("Skip setup")
        compose.press(Key.DirectionRight)
        assertFocused("Look 1")
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown, times = 5)
        assertFocused("Look 2")
        ok()
        assertEquals(listOf("Look 2"), pressed)
        // Never to the button that skips
        compose.press(Key.DirectionLeft)
        assertFocused("Next")
        // The row that had focus
        compose.press(Key.DirectionUp)
        assertFocused("Look 2")
    }

    @Test
    fun left_moves_within_a_row_first() {
        contents = contents + (Look to object : StepContent by TestStep(Look) {
            @Composable
            override fun Rows(modifier: Modifier) = SettingsRows(
                listOf(
                    ItemsRow("items", "Numbers", start = "two") { items ->
                        Row { listOf("one", "two").forEach { TvChip(it, selected = false, onClick = {}, items.place(it)) } }
                    },
                    OpenRow("below", "Look 1") {},
                ),
                modifier,
            )
        })
        show()
        compose.press(Key.DirectionUp)
        assertFocused("two")
        compose.press(Key.DirectionLeft)
        assertFocused("one")
        compose.press(Key.DirectionLeft)
        assertFocused("Next")
        compose.press(Key.DirectionUp)
        assertFocused("two")
        compose.press(Key.DirectionDown)
        assertFocused("Look 1")
        compose.press(Key.DirectionLeft)
        assertFocused("Next")
    }

    @Test
    fun the_last_row_goes_while_it_has_focus() {
        val rows = mutableStateListOf("A", "B")
        contents = contents + (Look to TestStep(Look, rows = { rows }))
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown)
        assertFocused("B")
        rows.remove("B")
        compose.waitForIdle()
        assertFocused("A")
    }

    @Test
    fun skip_asks() {
        show()
        compose.press(Key.DirectionRight)
        ok()
        compose.onNodeWithText("Skip the setup?").assertIsDisplayed()
        compose.onNodeWithText("Everything keeps its default. You find all of it in Settings, and extensions too.").assertIsDisplayed()
        assertFocused("Go on")
        ok()
        assertFocused("Skip setup")
        assertEquals(listOf(WelcomeKey, OnboardingKey), navigation.backStack.toList())

        compose.passTime(500)
        ok()
        compose.pressBack()
        assertStep(Look)
        compose.passTime(500)
        assertFocused("Skip setup")
        ok()
        compose.press(Key.DirectionDown)
        assertFocused("Skip")
        ok()
        compose.runUntil { navigation.backStack.toList() == listOf(TvHome) }
    }

    @Test
    fun a_second_press_on_skip() {
        val stored = otakuDataStore
        val disk = CompletableDeferred<Unit>()
        otakuDataStore = object : DataStore<Preferences> by stored {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                disk.await()
                return stored.updateData(transform)
            }
        }
        show()
        compose.press(Key.DirectionRight)
        ok()
        compose.press(Key.DirectionDown)
        assertFocused("Skip")
        ok()
        repeat(2) {
            compose.passTime(500)
            ok()
            compose.onNodeWithText("Skip the setup?").assertDoesNotExist()
        }
        assertEquals(listOf(WelcomeKey, OnboardingKey), navigation.backStack.toList())
        disk.complete(Unit)
        compose.runUntil { navigation.backStack.toList() == listOf(TvHome) }
    }

    /** The same place in a new activity, but the way is at another step there. */
    @Test
    fun a_saved_row_is_only_for_its_step() {
        val restoration = StateRestorationTester(compose)
        onboarding = newOnboarding()
        onboarding.start(withPhone = false)
        val later = newOnboarding()
        restoration.setContent {
            val current = remember { onboarding.also { onboarding = later } }
            TvTheme { Box(Modifier.focusGroup()) { OnboardingScreen(current, contents) } }
        }
        compose.waitForIdle()
        compose.press(Key.DirectionUp)
        assertFocused("Look 1")
        later.start(withPhone = false)
        later.next()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithText("Step Sources").assertIsDisplayed()
        assertFocused("Next")
    }

    /** Focus stays on Next, so nothing else would say that there is a new step. */
    @Test
    fun a_screen_reader_says_each_step() {
        fun said() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))
            .fetchSemanticsNode().config[SemanticsProperties.PaneTitle]
        show()
        assertEquals("Step 1 of 6. Step Look. About Look", said())
        ok()
        assertStep(Sources)
        assertEquals("Step 2 of 6. Step Sources. About Sources", said())
    }

    /** What a step does before it lets the user go on, such as asking for something. */
    @Test
    fun a_step_can_hold_next() {
        var goOn = {}
        contents = contents + (Look to object : StepContent by TestStep(Look) {
            @Composable
            override fun onNext(next: () -> Unit): () -> Unit {
                goOn = next
                return { pressed += "next" }
            }
        })
        show()
        ok()
        assertStep(Look)
        assertEquals(listOf("next"), pressed)
        compose.runOnIdle { goOn() }
        assertStep(Sources)
        settle()
        // An answer that comes late moves neither another step nor its focus
        compose.press(Key.DirectionUp)
        compose.runOnIdle { goOn() }
        compose.waitForIdle()
        assertStep(Sources)
        assertFocused("Sources 1")
    }

    private fun picture(): PixelMap = compose.onNode(isRoot()).captureToImage().toPixelMap()
    private fun PixelMap.part(x: IntRange, y: IntRange) = x.step(3).flatMap { column -> y.step(3).map { this[column, it] } }

    @Test
    fun the_picture_and_the_rows_move_only_with_motion() {
        show(isReduced = false)
        fun hero() = picture().part(48..140, 60..170)
        fun rows() = picture().part(460..900, 40..140)
        // Until the first rows are in
        compose.passTime(1_000)
        compose.mainClock.autoAdvance = false
        compose.onNode(isRoot()).performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        compose.passTime(160)
        val hero = hero()
        val rows = rows()
        compose.passTime(1_000)
        assertNotEquals(hero, hero())
        assertNotEquals(rows, rows())
        assertFocused("Next")
    }

    @Test
    fun nothing_moves_with_reduced_motion() {
        show(isReduced = true)
        compose.mainClock.autoAdvance = false
        compose.onNode(isRoot()).performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        // Next itself shrinks after the press
        compose.passTime(80)
        fun all() = picture().let { it.part(48..400, 28..400) + it.part(460..900, 28..300) }
        val before = all()
        compose.passTime(1_000)
        assertEquals(before, all())
    }

    @Test
    fun large_text() {
        val long = "AnimeWorld has no titles of its own. Extensions connect it to sites that do, and you choose which ones to add. ".repeat(2)
        val rows = List(9) { "Row number $it" }
        contents = contents + (Look to TestStep(Look, text = long.trim(), rows = { rows }))
        show(fontScale = 1.3f, cards = TvCardSize.Large)
        val title = compose.onNodeWithText("Step Look").getBoundsInRoot()
        val text = compose.onNodeWithText(long.trim()).getBoundsInRoot()
        val next = compose.onNode(hasText("Next") and hasClickAction()).getBoundsInRoot()
        val skip = compose.onNode(hasText("Skip setup") and hasClickAction()).getBoundsInRoot()
        val bar = compose.onNode(hasContentDescription("Step 1 of 6")).getBoundsInRoot()
        assertTrue("$bar", bar.top >= TvSizes.SafeY && bar.left >= TvSizes.SafeX)
        assertTrue("$title $text", bar.bottom <= title.top && title.bottom <= text.top)
        assertTrue("$text $next", text.bottom <= next.top)
        // It has focus, so it is a little larger
        assertTrue("$next", next.bottom <= 542.dp - TvSizes.SafeY && next.left >= TvSizes.SafeX - 4.dp)
        val row = compose.onNodeWithText("Row number 0").getBoundsInRoot()
        assertTrue("$skip $row", skip.right < row.left && text.right < row.left)
        assertFalse(compose.isCutOff(long.trim()))
        assertFalse(compose.isCutOff("Skip setup"))

        compose.press(Key.DirectionUp)
        rows.forEachIndexed { index, it ->
            if (index > 0) compose.press(Key.DirectionDown)
            assertFocused(it)
            val bounds = compose.onNode(hasText(it) and hasClickAction()).getBoundsInRoot()
            assertTrue("$it $bounds", bounds.top >= 0.dp && bounds.bottom <= 540.dp && bounds.height > 0.dp && bounds.right <= 960.dp - TvSizes.SafeX + 8.dp)
        }
    }
}
