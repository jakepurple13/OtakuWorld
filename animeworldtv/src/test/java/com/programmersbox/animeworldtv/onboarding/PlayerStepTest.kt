package com.programmersbox.animeworldtv.onboarding

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.PREVIEW_TAG
import com.programmersbox.animeworldtv.settings.PlayerStyleKey
import com.programmersbox.animeworldtv.settings.PlayerStyleScreen
import com.programmersbox.animeworldtv.settings.SubtitleStyleKey
import com.programmersbox.animeworldtv.settings.SubtitleStylePage
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.ui.TvCardSize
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
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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

private const val AUTO = "Turn on subtitles by itself"
private const val LANGUAGES = "Preferred languages"
private const val STYLE = "Size, font and color"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class PlayerStepTest {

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
    private val subtitles = InMemorySubtitleSettingsRepository()
    private var fontScale by mutableStateOf(1f)

    @Before
    fun newTv() {
        otakuDataStore = TestPreferences()
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
    }

    /** The step, and over it the pages of Settings that it shares its values with. */
    private fun show() {
        val onboarding = TvOnboarding(
            navigation, DataStoreHandling(), MutableStateFlow(null), ExtensionSetup(installer), ExtensionInstalls(installer), SourceRepository(),
            setOf(OnboardingStep.Player),
        )
        onboarding.start(withPhone = false)
        val koin = koinApplication {
            modules(module {
                single<SubtitleSettingsRepository> { subtitles }
                single<InAppNotifier> { DefaultInAppNotifier() }
            })
        }
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(
                    LocalNav3Actions provides navigation,
                    LocalNavActions provides navigation,
                    LocalReducedMotionOverride provides true,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                ) {
                    TvTheme(TvColors, TvCardSize.Large) {
                        Box(Modifier.focusGroup()) {
                            val page = navigation.backStack.last()
                            rememberSaveableStateHolder().SaveableStateProvider("$page") {
                                when (page) {
                                    OnboardingKey -> OnboardingScreen(onboarding, OnboardingSteps)
                                    SubtitleStyleKey -> SubtitleStylePage(subtitles)
                                    PlayerStyleKey -> PlayerStyleScreen()
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.passTime(500)
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun card(name: String) = compose.onNode(hasClickAction() and hasText(name, substring = true))
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun hasFocus(text: String) = compose.onAllNodes(isFocused() and hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun waitForFocus(text: String) = compose.runUntil { hasFocus(text) }
    private fun goTo(text: String) {
        repeat(12) { if (!hasFocus(text)) compose.press(Key.DirectionDown) }
        assertTrue(text, hasFocus(text))
    }

    private fun assertMarked(name: String) = listOf("Classic", "Floating", "Cinematic").forEach {
        // Without a word, which could take another line
        if (it == name) card(it).assertIsSelected() else card(it).assertIsNotSelected()
        card(it).assert(hasText(it))
    }

    private fun waitForStyle(style: PlayerStyle) = compose.runUntil { runBlocking { videoPlayerStyle.get() } == style }
    private fun subtitles() = runBlocking { subtitles.style.first() }

    @Test
    fun player_step() {
        runBlocking { videoPlayerStyle.set(PlayerStyle.Floating) }
        show()
        compose.onNodeWithText("Set up the player").assertIsDisplayed()
        assertMarked("Floating")
        compose.press(Key.DirectionUp)
        card("Floating").assertIsFocused()

        // Neither passing nor resting chooses
        compose.press(Key.DirectionRight)
        card("Cinematic").assertIsFocused()
        compose.passTime(1_000)
        assertMarked("Floating")
        assertEquals(PlayerStyle.Floating, runBlocking { videoPlayerStyle.get() })
        ok()
        waitForStyle(PlayerStyle.Theater)
        assertMarked("Cinematic")
        card("Cinematic").assertIsFocused()

        compose.press(Key.DirectionDown)
        row(AUTO).assertIsFocused().assertIsOn()
        ok()
        row(AUTO).assertIsOff().assertIsFocused()
        assertEquals(false, subtitles().autoEnable)

        compose.press(Key.DirectionDown)
        row(LANGUAGES).assertIsFocused()
        ok()
        goTo("Japanese")
        ok()
        compose.pressBack()
        row(LANGUAGES).assertIsFocused().assert(hasText("Japanese"))

        compose.press(Key.DirectionDown)
        row(STYLE).assertIsFocused()
        ok()
        assertEquals(listOf(WelcomeKey, OnboardingKey, SubtitleStyleKey), navigation.backStack.toList())
        waitForFocus("Size")
        compose.press(Key.DirectionRight)
        compose.runOnIdle { navigation.popBackStack() }
        waitForFocus(STYLE)
        assertEquals(110, subtitles().sizePercent)
    }

    @Test
    fun ways_through_the_styles() {
        runBlocking { videoPlayerStyle.set(PlayerStyle.Theater) }
        show()
        compose.press(Key.DirectionUp)
        card("Cinematic").assertIsFocused()
        compose.press(Key.DirectionRight)
        card("Cinematic").assertIsFocused()
        compose.press(Key.DirectionLeft, times = 2)
        card("Classic").assertIsFocused()
        // The current one, also from a row below another one
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionUp)
        card("Cinematic").assertIsFocused()
        compose.press(Key.DirectionLeft, times = 3)
        row("Next").assertIsFocused()
        compose.press(Key.DirectionUp)
        card("Cinematic").assertIsFocused()
        assertMarked("Cinematic")
    }

    @Test
    fun the_chosen_style_moves_nothing() {
        show()
        listOf(1f, 1.3f).forEach { scale ->
            fontScale = scale
            val places = PlayerStyle.entries.map { style ->
                runBlocking { videoPlayerStyle.set(style) }
                compose.runUntil { compose.onAllNodes(isSelected() and hasText(style.label, substring = true)).fetchSemanticsNodes().isNotEmpty() }
                // The cards too. Which names take another line depends on the font.
                PlayerStyle.entries.map { card(it.label).getBoundsInRoot().bottom } +
                        listOf(AUTO, LANGUAGES, STYLE).map { row(it).getBoundsInRoot().top }
            }
            assertEquals("At $scale: $places", 1, places.distinct().size)
        }
    }

    /** One that has no focus. */
    @Test
    fun an_air_mouse_presses_a_style() {
        show()
        row("Next").assertIsFocused()
        card("Cinematic").performSemanticsAction(SemanticsActions.OnClick)
        waitForStyle(PlayerStyle.Theater)
        compose.waitForIdle()
        card("Cinematic").assertIsFocused()
    }

    @Test
    fun same_as_settings() {
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight)
        ok()
        waitForStyle(PlayerStyle.Floating)
        goTo(AUTO)
        ok()

        compose.runOnIdle { navigation.navigate(PlayerStyleKey) }
        waitForFocus("Floating (selected)")
        compose.press(Key.DirectionLeft)
        ok()
        waitForStyle(PlayerStyle.Classic)
        waitForFocus(AUTO)
        assertMarked("Classic")

        compose.runOnIdle { navigation.navigate(SubtitleStyleKey) }
        waitForFocus("Size")
        row("Turn on by itself").assertIsOff()
        goTo("Turn on by itself")
        ok()
        goTo(LANGUAGES)
        ok()
        goTo("German")
        ok()
        compose.pressBack()
        compose.runOnIdle { navigation.popBackStack() }
        waitForFocus(AUTO)
        row(AUTO).assertIsOn()
        row(LANGUAGES).assert(hasText("German"))
    }

    @Test
    fun large_text_and_large_cards() {
        fontScale = 1.3f
        show()
        val next = row("Next").getBoundsInRoot()
        val text = compose.onNodeWithText("How the controls look", substring = true).getBoundsInRoot()
        assertTrue("$text $next", text.bottom <= next.top && next.bottom <= 542.dp - TvSizes.SafeY)
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 2)
        val picture = compose.onAllNodesWithTag(PREVIEW_TAG, useUnmergedTree = true)[2].getBoundsInRoot()
        // It has focus, so it is a little larger
        assertTrue("$picture", picture.top >= TvSizes.SafeY && picture.right <= 960.dp - TvSizes.SafeX + 8.dp && picture.width > 140.dp)
        listOf(AUTO, LANGUAGES, STYLE).forEach {
            compose.press(Key.DirectionDown)
            val bounds = row(it).assertIsFocused().getBoundsInRoot()
            assertTrue("$it $bounds", bounds.bottom <= 542.dp - TvSizes.SafeY)
        }
    }
}
