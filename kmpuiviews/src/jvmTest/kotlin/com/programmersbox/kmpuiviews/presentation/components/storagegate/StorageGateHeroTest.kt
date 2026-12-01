package com.programmersbox.kmpuiviews.presentation.components.storagegate

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
