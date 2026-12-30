package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpuiviews.spatial.Space
import com.programmersbox.kmpuiviews.spatial.SpaceController
import com.programmersbox.kmpuiviews.spatial.Surroundings
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SpaceSwitchTest {

    private val controller = object : SpaceController {
        override var space by mutableStateOf(Space.Home)
        override val surroundings = Surroundings.MyRoom
        override var switching by mutableStateOf(false)
        val calls = mutableListOf<Space>()

        override fun enterFullSpace() {
            calls += Space.Full
        }

        override fun exitFullSpace() {
            calls += Space.Home
        }

        override fun setSurroundings(value: Surroundings) = Unit
    }

    @Test
    fun switch_says_where_it_goes() = runComposeUiTest {
        setContent { SpaceSwitch(controller) }

        onNodeWithText("Enter Full Space").assertIsDisplayed().performClick()

        controller.space = Space.Full
        onNodeWithText("Enter Full Space").assertDoesNotExist()
        onNodeWithText("Home Space").assertIsDisplayed().performClick()

        assertEquals(listOf(Space.Full, Space.Home), controller.calls)
    }

    @Test
    fun switch_is_disabled_while_switching() = runComposeUiTest {
        controller.switching = true
        setContent { SpaceSwitch(controller) }

        onNodeWithText("Enter Full Space").assertIsNotEnabled()
    }

    @Test
    fun compact_switch_has_short_labels() = runComposeUiTest {
        setContent { SpaceSwitch(controller, compact = true) }

        onNodeWithText("Full Space").assertIsDisplayed().performClick()

        controller.space = Space.Full
        onNodeWithText("Home Space").assertIsDisplayed().performClick()

        assertEquals(listOf(Space.Full, Space.Home), controller.calls)
    }

    @Test
    fun icon_says_where_it_goes_and_is_disabled_while_switching() = runComposeUiTest {
        setContent { SpaceSwitchIcon(controller) }

        onNodeWithContentDescription("Enter Full Space").assertIsDisplayed().performClick()

        controller.space = Space.Full
        onNodeWithContentDescription("Home Space").assertIsDisplayed().performClick()
        assertEquals(listOf(Space.Full, Space.Home), controller.calls)

        controller.switching = true
        onNodeWithContentDescription("Home Space").assertIsNotEnabled()
    }
}
