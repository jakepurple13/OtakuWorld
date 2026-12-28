package com.programmersbox.animeworldtv.onboarding

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.isCutOff
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.CONTROLS_TAG
import com.programmersbox.animeworldtv.player.PlayerAction
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.playerAction
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.textsOf
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HOLD = "Hold OK on a title"
private const val JUMP = "Left and Right in the player"
private const val EPISODES = "Down in the player"
private const val TRIED = "Tried"
private const val NOT_TRIED = "Not tried yet"
private const val SHORT_PRESS = "That was a short press"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class TipsStepTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val restoration = StateRestorationTester(compose)
    private val navigation = Navigation3Actions(TvHome)
    private val installer = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExtensionInstaller::class.java)) { _, method, _ ->
        error(method.name)
    } as ExtensionInstaller
    private lateinit var onboarding: TvOnboarding

    @Before
    fun newTv() {
        otakuDataStore = TestPreferences()
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
    }

    /** The step, between two others. */
    private fun show(fontScale: Float = 1f, cardSize: TvCardSize = TvCardSize.Normal) {
        onboarding = TvOnboarding(
            navigation, DataStoreHandling(), MutableStateFlow(null), ExtensionSetup(installer), ExtensionInstalls(installer),
            SourceRepository(), setOf(OnboardingStep.Updates, OnboardingStep.Tips, OnboardingStep.Done),
        )
        onboarding.start(withPhone = false)
        onboarding.next()
        val steps = testSteps() + (OnboardingStep.Tips to TipsStep) + (OnboardingStep.Done to TestStep(OnboardingStep.Done))
        // Nothing else, so the step can't ask for a player, a database or the network
        val koin = koinApplication { modules(module { single { onboarding } }) }
        restoration.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(
                    LocalNav3Actions provides navigation,
                    LocalReducedMotionOverride provides true,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                ) {
                    TvTheme(cardSize = cardSize) { Box(Modifier.focusGroup()) { OnboardingScreen(onboarding, steps) } }
                }
            }
        }
        compose.waitForIdle()
        compose.passTime(500)
    }

    private fun line(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private val cover get() = compose.onNode(hasContentDescription("Sample title") and hasClickAction())
    private val video get() = compose.onNode(hasContentDescription("Sample player", substring = true))
    private fun count(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().size
    private fun isPlayerOpen() = count(hasTestTag(CONTROLS_TAG)) > 0
    private fun isListOpen() = count(hasText("Episode 1") and hasClickAction()) > 0
    private fun isMenuOpen() = count(hasText("Add to list") and hasClickAction()) > 0
    private fun ok() = compose.press(Key.DirectionCenter)

    private fun assertTried(vararg tried: String) = listOf(HOLD, JUMP, EPISODES).forEach {
        line(it).assert(hasStateDescription(if (it in tried) TRIED else NOT_TRIED))
    }

    /** From Next to [line], and OK. */
    private fun openPlayer(line: String = JUMP) {
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown, times = if (line == JUMP) 2 else 3)
        line(line).assertIsFocused()
        ok()
        video.assertIsFocused()
    }

    private fun seconds(): Int {
        val times = compose.onAllNodes(hasAnyAncestor(hasTestTag(CONTROLS_TAG)) and SemanticsMatcher("a time") { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text?.matches(Regex("\\d+:\\d\\d")) == true
        }).fetchSemanticsNodes()
        val (minutes, seconds) = times.first().config[SemanticsProperties.Text].single().text.split(":").map(String::toInt)
        return minutes * 60 + seconds
    }

    private fun isPlaying() = count(hasContentDescription("Pause")) > 0

    private fun episode() = (1..12).single { count(hasText("Episode $it") and !hasClickAction()) > 0 }

    @Test
    fun hold_ok() {
        show()
        assertTried()
        compose.press(Key.DirectionUp)
        cover.assertIsFocused()

        ok()
        assertTrue(!isMenuOpen())
        compose.onNodeWithText(SHORT_PRESS, substring = true).assertIsDisplayed()
        assertTried()

        compose.hold(Key.DirectionCenter)
        // Still open, so the release has pressed nothing
        line("Resume episode").assertIsFocused()
        assertEquals(0, count(hasText(SHORT_PRESS, substring = true)))
        assertTried(HOLD)
        compose.pressBack()
        assertTrue(!isMenuOpen())
        cover.assertIsFocused()
        assertEquals(0, count(hasText(SHORT_PRESS, substring = true)))

        // The same as in the menu of a real title
        val names = listOf("Resume episode", "Details", "Add to favorites", "Add to list", "Open on phone")
        val pages = navigation.backStack.toList()
        names.forEachIndexed { index, name ->
            compose.hold(Key.DirectionCenter)
            compose.press(Key.DirectionDown, times = index)
            line(name).assertIsFocused()
            ok()
            assertTrue(name, !isMenuOpen())
            cover.assertIsFocused()
            assertEquals(pages, navigation.backStack.toList())
        }
        assertEquals(OnboardingStep.Tips, onboarding.step.value)
    }

    @Test
    fun the_first_line_leads_to_the_cover() {
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown)
        line(HOLD).assertIsFocused()
        ok()
        cover.assertIsFocused()
        assertTried()
        // Held on the line, which isn't the title
        compose.press(Key.DirectionDown)
        compose.hold(Key.DirectionCenter)
        cover.assertIsFocused()
        assertTried()
        compose.hold(Key.DirectionCenter)
        assertTried(HOLD)
    }

    @Test
    fun player_keys() {
        show()
        openPlayer()
        compose.press(Key.MediaPause)
        val start = seconds()
        compose.press(Key.DirectionRight, times = 3)
        assertEquals(start + 30, seconds())
        compose.press(Key.DirectionLeft)
        assertEquals(start + 20, seconds())
        assertEquals(setOf(Tip.Jump), onboarding.triedTips.value)

        compose.press(Key.DirectionDown)
        assertTrue(isListOpen())
        assertEquals(setOf(Tip.Jump, Tip.Episodes), onboarding.triedTips.value)
        compose.pressBack()
        assertTrue(!isListOpen() && isPlayerOpen())
        video.assertIsFocused()
        compose.pressBack()
        assertTrue(!isPlayerOpen())
        line(JUMP).assertIsFocused()
        assertTried(JUMP, EPISODES)

        compose.press(Key.DirectionDown)
        ok()
        assertTrue(isPlayerOpen())
        compose.pressBack()
        line(EPISODES).assertIsFocused()
        // Back is the step's again
        compose.passTime(500)
        compose.pressBack()
        assertEquals(OnboardingStep.Updates, onboarding.step.value)
    }

    @Test
    fun another_episode_from_the_list() {
        show()
        openPlayer(EPISODES)
        val first = episode()
        compose.press(Key.DirectionDown)
        // The one that plays, with the next one above it
        line("Episode $first").assertIsFocused()
        compose.press(Key.DirectionUp)
        ok()
        assertTrue(!isListOpen())
        assertEquals(first + 1, episode())
        video.assertIsFocused()
        assertEquals(setOf(Tip.Episodes), onboarding.triedTips.value)
    }

    /** What the sample does with each key, against what the real player's mapping says. */
    @Test
    fun same_keys_as_the_player() {
        show()
        openPlayer()
        val keys = listOf(
            Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown, Key.DirectionCenter, Key.Enter, Key.Spacebar,
            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.MediaRewind, Key.MediaFastForward, Key.MediaNext, Key.MediaPrevious,
            Key.MediaStop, Key.A,
        )
        keys.forEach { key ->
            listOf(true, false).forEach { plays ->
                compose.press(if (plays) Key.MediaPlay else Key.MediaPause)
                val before = seconds()
                val episode = episode()
                compose.press(key)
                val action = playerAction(key, barsVisible = false)
                val name = "$key $action"
                assertEquals(name, action != PlayerAction.Leave, isPlayerOpen())
                assertEquals(name, action == PlayerAction.OpenEpisodes, isListOpen())
                if (action == PlayerAction.Leave) {
                    line(JUMP).assertIsFocused()
                    ok()
                    return@forEach
                }
                if (action == PlayerAction.OpenEpisodes) compose.pressBack()
                video.assertIsFocused()
                val isOther = action == PlayerAction.Next || action == PlayerAction.Previous
                if (!isOther) assertEquals(
                    name,
                    when (action) {
                        PlayerAction.TogglePause -> !plays
                        PlayerAction.Play -> true
                        PlayerAction.Pause -> false
                        else -> plays
                    },
                    isPlaying(),
                )
                assertEquals(
                    name,
                    when (action) {
                        PlayerAction.Next -> episode + 1
                        PlayerAction.Previous -> episode - 1
                        else -> episode
                    },
                    episode(),
                )
                // Time goes on while it plays
                if (!plays && !isOther && action != PlayerAction.TogglePause && action != PlayerAction.Play) assertEquals(
                    name,
                    when (action) {
                        PlayerAction.JumpBack -> -10
                        PlayerAction.JumpForward -> 10
                        else -> 0
                    },
                    seconds() - before,
                )
            }
        }
    }

    @Test
    fun media_keys_work_over_the_list() {
        show()
        openPlayer()
        compose.press(Key.MediaPause)
        compose.press(Key.DirectionDown)
        compose.press(Key.MediaPlay)
        assertTrue(isPlaying() && isListOpen())
        compose.press(Key.MediaStop)
        assertTrue(!isListOpen() && !isPlayerOpen())
        line(JUMP).assertIsFocused()
        // It doesn't open with the list
        ok()
        assertTrue(!isListOpen() && isPlayerOpen())
    }

    @Test
    fun held_keys() {
        show()
        openPlayer()
        compose.press(Key.MediaPause)
        val start = seconds()
        compose.hold(Key.DirectionRight)
        assertTrue("${seconds() - start}", seconds() - start > 10)
        // Its repeats don't walk through the list that it opens
        val playing = episode()
        compose.hold(Key.DirectionDown)
        line("Episode $playing").assertIsFocused()
        compose.pressBack()
        // It pauses or plays once
        compose.hold(Key.DirectionCenter)
        assertTrue(isPlaying())
        video.assertIsFocused()
    }

    /** One hold of OK opens the player, and its release belongs to nothing in it. */
    @Test
    fun ok_held_on_a_line() {
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown, times = 2)
        compose.hold(Key.DirectionCenter)
        video.assertIsFocused()
        assertTrue(isPlaying())
        assertTried()
    }

    @Test
    fun the_player_covers_the_frame() {
        show()
        openPlayer()
        // Next, Skip and the rows are under it
        listOf(Key.DirectionLeft, Key.DirectionUp, Key.DirectionRight, Key.DirectionCenter).forEach {
            compose.press(it, times = 3)
            video.assertIsFocused()
        }
        compose.passTime(500)
        assertEquals(OnboardingStep.Tips, onboarding.step.value)
        assertEquals(0, count(hasText("Skip the setup?")))
    }

    @Test
    fun nothing_has_to_be_tried() {
        show()
        line("Next").assertIsFocused()
        ok()
        assertEquals(OnboardingStep.Done, onboarding.step.value)
    }

    @Test
    fun what_was_tried_stays() {
        show()
        openPlayer()
        compose.press(Key.DirectionRight)
        compose.pressBack()
        assertTried(JUMP)

        compose.passTime(500)
        compose.pressBack()
        assertEquals(OnboardingStep.Updates, onboarding.step.value)
        compose.passTime(500)
        ok()
        assertTried(JUMP)

        compose.passTime(500)
        ok()
        assertEquals(OnboardingStep.Done, onboarding.step.value)
        compose.passTime(500)
        compose.pressBack()
        assertTried(JUMP)

        restoration.emulateSavedInstanceStateRestore()
        assertTried(JUMP)
        line("Next").assertIsFocused()
    }

    @Test
    fun every_style_has_its_bars() {
        show()
        openPlayer()
        val places = PlayerStyle.entries.map {
            compose.pressBack()
            runBlocking { videoPlayerStyle.set(it) }
            ok()
            compose.onNodeWithTag(CONTROLS_TAG).assertIsDisplayed()
            compose.onNodeWithTag(CONTROLS_TAG).getBoundsInRoot()
        }
        assertEquals("$places", PlayerStyle.entries.size, places.distinct().size)
    }

    @Test
    fun it_stops_while_the_app_is_away() {
        show()
        openPlayer()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertTrue(!isPlaying() && isPlayerOpen())
        video.assertIsFocused()
    }

    /** TalkBack and an air mouse press without keys, also what has no focus. */
    @Test
    fun without_keys() {
        show()
        line("Next").assertIsFocused()
        val hold = cover.fetchSemanticsNode().config[SemanticsActions.OnLongClick]
        assertEquals("Open the menu", hold.label)
        cover.performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        assertTrue(isMenuOpen())
        compose.pressBack()
        cover.assertIsFocused()

        compose.press(Key.DirectionLeft)
        line("Next").assertIsFocused()
        line(HOLD).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        cover.assertIsFocused()

        compose.press(Key.DirectionLeft)
        line(EPISODES).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        video.assertIsFocused()
        compose.onNode(hasContentDescription("Forward 10 seconds")).performMouseInput { click() }
        compose.waitForIdle()
        video.assertIsFocused()
        compose.onNode(hasContentDescription("Episodes")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(isListOpen())
        compose.pressBack()
        video.assertIsFocused()
        compose.pressBack()
        line(EPISODES).assertIsFocused()
        assertTried(HOLD, JUMP, EPISODES)
    }

    /** What is under the player must not get the clicks that the player has no use for. */
    @Test
    fun a_mouse_stays_in_the_player() {
        show()
        val places = listOf(line("Skip setup"), line("Next"), cover, line(HOLD)).map { it.fetchSemanticsNode().boundsInRoot.center }
        fun clickAll() = places.forEach { place ->
            listOf(false, true).forEach { isLong ->
                compose.onNode(isRoot()).performMouseInput { if (isLong) longClick(place) else click(place) }
                compose.waitForIdle()
                assertTrue("$place", isPlayerOpen() && !isMenuOpen())
                assertEquals(0, count(hasText("Skip the setup?")))
                assertEquals(OnboardingStep.Tips, onboarding.step.value)
            }
        }
        openPlayer()
        clickAll()
        if (!isListOpen()) compose.press(Key.DirectionDown)
        assertTrue(isListOpen())
        clickAll()
        if (isListOpen()) compose.pressBack()
        video.assertIsFocused()
        assertTrue(Tip.Hold !in onboarding.triedTips.value)

        val played = isPlaying()
        compose.onNodeWithContentDescription(if (played) "Pause" else "Play").performMouseInput { click() }
        compose.waitForIdle()
        assertEquals(!played, isPlaying())
        compose.onNodeWithContentDescription("Episodes").performMouseInput { click() }
        compose.waitForIdle()
        assertTrue(isListOpen())
    }

    @Test
    fun the_first_line_pressed_before_the_rows_had_focus() {
        show()
        line(HOLD).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        cover.assertIsFocused()
        compose.hold(Key.DirectionCenter)
        assertTried(HOLD)
    }

    @Test
    fun only_a_jump_of_ten_seconds_counts() {
        show()
        openPlayer()
        fun clickOn(name: SemanticsMatcher) {
            compose.onNode(name).performMouseInput { click() }
            compose.waitForIdle()
        }
        compose.press(Key.MediaPause)
        val start = seconds()
        clickOn(hasText("Skip +1:30"))
        assertEquals(start + 90, seconds())
        clickOn(hasContentDescription("Timeline"))
        assertEquals(emptySet<Tip>(), onboarding.triedTips.value)

        val jumps = listOf(Key.DirectionLeft, Key.DirectionRight, Key.MediaRewind, Key.MediaFastForward).map { { compose.press(it) } } +
                listOf("Back 10 seconds", "Forward 10 seconds").map { { clickOn(hasContentDescription(it)) } }
        jumps.forEachIndexed { index, jump ->
            compose.pressBack()
            compose.runOnIdle {
                navigation.navBackStack.replaceStack(listOf(WelcomeKey))
                onboarding.start(withPhone = false)
                onboarding.next()
            }
            compose.passTime(500)
            line(JUMP).performSemanticsAction(SemanticsActions.OnClick)
            compose.waitForIdle()
            video.assertIsFocused()
            assertEquals(emptySet<Tip>(), onboarding.triedTips.value)
            jump()
            assertEquals("$index", setOf(Tip.Jump), onboarding.triedTips.value)
        }
    }

    @Test
    fun buttons_without_a_function_say_so() {
        show()
        openPlayer()
        val hint = hasText("Only a sample", substring = true) and hasText("does nothing", substring = true)
        listOf("Subtitles", "Picture and speed").forEach {
            assertEquals(0, count(hint))
            compose.onNodeWithContentDescription(it).performMouseInput { click() }
            compose.waitForIdle()
            compose.onNode(hint).assertIsDisplayed()
            assertTrue(!isListOpen())
            // Then it says again what the keys do
            compose.passTime(4_000)
            compose.onNodeWithText("Back closes", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun large_text_and_large_cards() {
        show(fontScale = 1.3f, cardSize = TvCardSize.Large)
        val bottom = 542.dp - TvSizes.SafeY
        val next = line("Next").getBoundsInRoot()
        val text = compose.onNodeWithText(TipsStep.text).getBoundsInRoot()
        assertTrue("$text $next", text.bottom <= next.top && next.bottom <= bottom)
        compose.press(Key.DirectionUp)
        val picture = cover.assertIsFocused().getBoundsInRoot()
        assertTrue("$picture", picture.top >= TvSizes.SafeY)
        ok()
        val hint = compose.onNodeWithText(SHORT_PRESS, substring = true).getBoundsInRoot()
        assertTrue("$hint $picture", hint.bottom <= picture.bottom && hint.right <= 960.dp - TvSizes.SafeX)
        listOf(HOLD, JUMP, EPISODES).forEach {
            compose.press(Key.DirectionDown)
            val bounds = line(it).assertIsFocused().getBoundsInRoot()
            assertTrue("$it $bounds", bounds.top >= TvSizes.SafeY && bounds.bottom <= bottom)
            compose.textsOf(it).forEach { text -> assertFalse(text, compose.isCutOff(text)) }
        }
        ok()
        PlayerStyle.entries.forEach {
            compose.pressBack()
            runBlocking { videoPlayerStyle.set(it) }
            ok()
            val controls = compose.onNodeWithTag(CONTROLS_TAG).assertIsDisplayed().getBoundsInRoot()
            val help = compose.onNodeWithText("Back closes", substring = true).getBoundsInRoot()
            val name = compose.onNodeWithText("Episode 3").getBoundsInRoot()
            assertTrue("$it $name $help $controls", name.top >= TvSizes.SafeY && name.bottom <= help.top && help.bottom <= controls.top)
            listOf("Pause", "Episodes", "Picture and speed").forEach { button ->
                val bounds = compose.onNodeWithContentDescription(button).getBoundsInRoot()
                assertTrue(
                    "$it $button $bounds",
                    bounds.left >= TvSizes.SafeX && bounds.right <= 960.dp - TvSizes.SafeX && bounds.bottom <= bottom,
                )
            }
        }
    }
}
