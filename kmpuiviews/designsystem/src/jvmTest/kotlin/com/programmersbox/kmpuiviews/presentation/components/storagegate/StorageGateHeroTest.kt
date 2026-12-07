package com.programmersbox.kmpuiviews.presentation.components.storagegate

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import androidx.compose.ui.unit.Dp

@OptIn(ExperimentalTestApi::class)
class StorageGateHeroTest {

    private val copy = StorageGateCopy(
        headline = "See your things",
        ask = "Ask body",
        denied = "Denied body",
        blocked = "Blocked body",
        selectedOnly = "Selected only",
        settingsGroup = "Photos and videos",
    )

    @Test
    fun askShowsAllowAccess() = runComposeUiTest {
        setContent {
            MaterialTheme { StorageGateHero(StorageAccess.Ask, copy, false, {}, {}) }
        }
        onNodeWithText("Allow access").assertExists()
        onNodeWithText(copy.ask).assertExists()
        onNodeWithText("Try again").assertDoesNotExist()
        onNodeWithText("Open Settings").assertDoesNotExist()
    }

    @Test
    fun deniedShowsTryAgain() = runComposeUiTest {
        setContent {
            MaterialTheme { StorageGateHero(StorageAccess.Denied, copy, false, {}, {}) }
        }
        onNodeWithText("Try again").assertExists()
        onNodeWithText(copy.denied).assertExists()
    }

    @Test
    fun blockedShowsSettingsSteps() = runComposeUiTest {
        setContent {
            MaterialTheme { StorageGateHero(StorageAccess.Blocked, copy, false, {}, {}) }
        }
        onNodeWithText("Open Settings").assertExists()
        onNodeWithText("Permissions").assertExists()
        onNodeWithText("Photos and videos").assertExists()
        onNodeWithText("Allow").assertExists()
        // Steps are labels, not buttons, so TalkBack does not announce them as actions.
        listOf("Permissions", "Photos and videos", "Allow").forEach {
            onNodeWithText(it).assertHasNoClickAction()
        }
    }

    @Test
    fun primaryClickCallsOnPrimary() = runComposeUiTest {
        var clicks = 0
        setContent {
            MaterialTheme { StorageGateHero(StorageAccess.Ask, copy, false, { clicks++ }, {}) }
        }
        onNodeWithText("Allow access").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun unlockingFadesText() = runComposeUiTest {
        val unlocking = mutableStateOf(false)
        setContent {
            MaterialTheme { StorageGateHero(StorageAccess.Ask, copy, unlocking.value, {}, {}) }
        }
        onNodeWithText(copy.headline).assertExists()
        unlocking.value = true
        mainClock.advanceTimeBy(300)
        onNodeWithText(copy.headline).assertDoesNotExist()
        onNodeWithText("Allow access").assertDoesNotExist()
    }

    // The desktop harness has no real navigation bar, so the hero takes the inset as a parameter.
    private val fakeNavBar = WindowInsets(bottom = 48.dp)

    private fun gapBelowButton(parentPadding: PaddingValues, consume: Boolean): Dp {
        var gap = 0.dp
        runComposeUiTest {
            setContent {
                MaterialTheme {
                    Box(Modifier.fillMaxSize().testTag("root")) {
                        val parent = Modifier.padding(parentPadding)
                        Box(if (consume) parent.consumeWindowInsets(parentPadding) else parent) {
                            StorageGateHero(StorageAccess.Ask, copy, false, {}, {}, navigationInsets = fakeNavBar)
                        }
                    }
                }
            }
            val root = onNodeWithTag("root").getBoundsInRoot()
            val button = onNodeWithText("Allow access").getBoundsInRoot()
            gap = root.bottom - button.bottom
        }
        return gap
    }

    // The button's 48dp touch target is taller than its 40dp bounds, so allow up to 4dp extra.
    private fun assertClearsOnce(gap: Dp) {
        assert(gap >= 48.dp + 18.dp) { "button too low: $gap" }
        assert(gap < 48.dp + 18.dp + 8.dp) { "inset padded twice: $gap" }
    }

    @Test
    fun buttonClearsNavigationBarInset() {
        // Gate in its own scaffold: padding does not include the inset.
        assertClearsOnce(gapBelowButton(PaddingValues(), consume = true))
    }

    @Test
    fun buttonIsNotPaddedTwiceWhenContentPaddingHasInset() {
        assertClearsOnce(gapBelowButton(PaddingValues(bottom = 48.dp), consume = true))
    }

    @Test
    fun buttonNeverCoversBodyOnShortScreens() = runComposeUiTest {
        setContent {
            MaterialTheme {
                Box(Modifier.size(360.dp, 300.dp)) {
                    StorageGateHero(StorageAccess.Ask, copy, false, {}, {}, navigationInsets = WindowInsets(0))
                }
            }
        }
        val body = onNodeWithText(copy.ask).getBoundsInRoot()
        val button = onNodeWithText("Allow access").getBoundsInRoot()
        val overlaps = body.left < button.right && button.left < body.right &&
            body.top < button.bottom && button.top < body.bottom
        assertFalse(overlaps, "button $button covers body $body")
    }

    @Test
    fun copyClearsSideNavigationBarInLandscape() = runComposeUiTest {
        setContent {
            MaterialTheme {
                Box(Modifier.size(800.dp, 360.dp).testTag("root")) {
                    StorageGateHero(StorageAccess.Ask, copy, false, {}, {}, navigationInsets = WindowInsets(right = 48.dp))
                }
            }
        }
        val root = onNodeWithTag("root").getBoundsInRoot()
        val headline = onNodeWithText(copy.headline).getBoundsInRoot()
        val button = onNodeWithText("Allow access").getBoundsInRoot()
        assert(headline.right <= root.right - 48.dp) { "headline under side bar: $headline" }
        assert(button.right <= root.right - 48.dp) { "button under side bar: $button" }
        // Centred in the space left of the bar.
        val mid = (root.right - 48.dp) / 2
        assert(((headline.left + headline.right) / 2 - mid).value in -1f..1f) { "headline not centred: $headline" }
    }

    @Test
    fun blockedStepsWrapInsteadOfSqueezingOnNarrowScreens() = runComposeUiTest {
        setContent {
            MaterialTheme {
                Box(Modifier.width(200.dp)) {
                    StorageGateHero(StorageAccess.Blocked, copy, false, {}, {})
                }
            }
        }
        val allow = onNodeWithText("Allow").getBoundsInRoot()
        // A 32dp chip is one line; a squeezed chip would wrap and grow taller.
        assert(allow.bottom - allow.top < 40.dp) { "chip label wrapped: ${allow.bottom - allow.top}" }
        assert(allow.right <= 200.dp)
    }
}
