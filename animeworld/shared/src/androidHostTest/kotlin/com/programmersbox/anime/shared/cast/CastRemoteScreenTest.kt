package com.programmersbox.anime.shared.cast

import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w411dp-h891dp")
class CastRemoteScreenTest {
    private val rule = CastUiRule()

    @get:Rule
    val rules = rule.chain
    private val compose get() = rule.compose
    private val navigation = Navigation3Actions(Screen.RecentScreen)
    private val restoration = StateRestorationTester(compose)

    private val playing = CastUiState(
        connection = CastConnection.Connected,
        deviceName = "Living room",
        showTitle = "Hoshi",
        episodeName = "Episode 1",
        positionMs = 60_000,
        durationMs = 1_400_000,
        playing = true,
        tracks = listOf(CastTrack(0, "English", null, "source")),
        volume = 0.5f,
        canStyleSubtitles = false,
    )

    private fun show() {
        rule.targets.chooseTv("living-room")
        rule.tv.state.value = playing
        navigation.navigate(CastRemoteRoute)
        restoration.setContent {
            CompositionLocalProvider(LocalNavActions provides navigation, LocalNavHostPadding provides PaddingValues(0.dp)) {
                MaterialTheme {
                    if (navigation.backStack.last() == CastRemoteRoute) CastRemoteScreen()
                }
            }
        }
        compose.waitForIdle()
    }

    private val sliders = SemanticsMatcher("is a slider that moves") {
        SemanticsProperties.ProgressBarRangeInfo in it.config && SemanticsProperties.Disabled !in it.config
    }

    private fun usableSliders() = compose.onAllNodes(sliders).fetchSemanticsNodes().size
    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    @Test
    fun a_lost_tv_leaves_a_gray_remote() {
        show()
        val controls = listOf("Pause", "Back 15 seconds", "Back 10 seconds", "Skip 85 seconds", "Forward 15 seconds")
        controls.forEach { compose.onNodeWithContentDescription(it, useUnmergedTree = false).assertIsEnabled() }
        assertEquals(1, shown("Casting to"))
        assertEquals(2, usableSliders())

        rule.tv.state.value = playing.copy(isLost = true, playing = false)
        compose.waitUntil { shown("Disconnected from TV") == 1 }
        compose.waitUntil { compose.onAllNodes(hasContentDescription("Pause")).fetchSemanticsNodes().isEmpty() }
        (controls - "Pause" + "Play").forEach { compose.onNodeWithContentDescription(it).assertIsNotEnabled() }
        compose.onNodeWithText("English").assertIsNotEnabled()
        assertEquals(0, usableSliders())
        compose.onNodeWithText("Hoshi").assertIsDisplayed()
        assertEquals(CastRemoteRoute, navigation.backStack.last())

        rule.tv.state.value = playing
        compose.waitUntil { shown("Casting to") == 1 }
        compose.waitUntil { compose.onAllNodes(hasContentDescription("Pause")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Pause").assertIsEnabled().performClick()
        assertEquals(listOf("togglePlay"), rule.tv.calls)

        // The way out works all the time
        rule.tv.state.value = playing.copy(isLost = true, playing = false)
        compose.waitUntil { shown("Disconnected from TV") == 1 }
        compose.onNodeWithText("Stop casting").assertIsEnabled().performClick()
        assertEquals("stop", rule.tv.calls.last())
        compose.waitUntil { navigation.backStack.last() == Screen.RecentScreen }
    }

    @Test
    fun only_what_the_player_can_do() {
        show()
        assertEquals(0, shown("Style"))
        rule.tv.state.value = playing.copy(canSetVolume = false, canStyleSubtitles = true)
        compose.waitUntil { usableSliders() == 1 }
        assertEquals(1, shown("Style"))
    }

    // As while an episode opens, which can be one that goes on in the middle
    @Test
    fun without_a_length_the_timeline_is_at_the_start() {
        fun timeline() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .fetchSemanticsNodes().first().config[SemanticsProperties.ProgressBarRangeInfo]
        show()
        assertEquals(60_000f, timeline().current)
        rule.tv.state.value = playing.copy(durationMs = 0)
        compose.waitUntil { usableSliders() == 1 }
        assertEquals(0f, timeline().current)
        rule.tv.state.value = playing
        compose.waitUntil { usableSliders() == 2 }
        assertEquals(60_000f, timeline().current)
    }

    @Test
    fun a_rotation_keeps_it() {
        show()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithContentDescription("Pause").performClick()
        assertEquals(listOf("togglePlay"), rule.tv.calls)
        rule.tv.state.value = CastUiState(CastConnection.Disconnected)
        compose.waitUntil { navigation.backStack.last() == Screen.RecentScreen }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun it_works_in_landscape() {
        show()
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed().performClick()
        compose.onNodeWithText("Stop casting").assertIsDisplayed().performClick()
        assertTrue(rule.tv.calls.containsAll(listOf("togglePlay", "stop")))
    }

    private fun assertAllUsable() {
        val transport = listOf("Pause", "Back 15 seconds", "Back 10 seconds", "Skip 85 seconds", "Forward 15 seconds")
        transport.forEach {
            val bounds = compose.onNodeWithContentDescription(it).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(bounds.right - bounds.left >= 40.dp && bounds.bottom - bounds.top >= 40.dp, "$it: $bounds")
        }
        // They don't lie over each other
        val bounds = transport.map { compose.onNodeWithContentDescription(it).getUnclippedBoundsInRoot() }.sortedBy { it.left }
        bounds.zipWithNext { one, next -> assertTrue(one.right <= next.left, "$bounds") }
        compose.onNodeWithText("Stop casting").assertIsDisplayed()
        assertEquals(2, usableSliders())
        compose.onAllNodes(sliders).let { all -> repeat(2) { all[it].assertIsDisplayed() } }
    }

    private fun isBesideThePicture() = with(compose) {
        onNodeWithContentDescription("Pause").getUnclippedBoundsInRoot().left > onNodeWithText("Stop casting").getUnclippedBoundsInRoot().right
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun a_tablet_in_landscape() {
        show()
        assertAllUsable()
        assertTrue(isBesideThePicture())
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port")
    fun a_tablet_in_portrait() {
        show()
        assertAllUsable()
        assertFalse(isBesideThePicture())
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun a_small_phone_in_landscape() {
        show()
        assertAllUsable()
        assertTrue(isBesideThePicture())
    }

    // Two columns would be too narrow for the buttons
    @Test
    @Config(qualifiers = "w500dp-h470dp")
    fun a_window_that_is_nearly_square() {
        show()
        assertAllUsable()
        assertFalse(isBesideThePicture())
    }

    @Test
    fun the_mini_bar_of_a_lost_tv() {
        rule.targets.chooseTv("living-room")
        rule.tv.state.value = playing
        compose.setContent { MaterialTheme { CastMiniBar(onOpen = {}) } }
        compose.onNodeWithContentDescription("Pause").assertIsEnabled()
        rule.tv.state.value = playing.copy(isLost = true, playing = false)
        compose.waitUntil { shown("Disconnected from TV") == 1 }
        compose.onNodeWithContentDescription("Play").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Stop casting").assertIsEnabled()
    }
}
