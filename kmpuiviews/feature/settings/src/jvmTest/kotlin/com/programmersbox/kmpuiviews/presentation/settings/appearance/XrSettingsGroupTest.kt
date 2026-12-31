package com.programmersbox.kmpuiviews.presentation.settings.appearance

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.spatial.LocalSpaceController
import com.programmersbox.kmpuiviews.spatial.Space
import com.programmersbox.kmpuiviews.spatial.SpaceController
import com.programmersbox.kmpuiviews.spatial.Surroundings
import com.programmersbox.kmpuiviews.spatial.xrDimWhileWatching
import com.programmersbox.kmpuiviews.spatial.xrOpenIn
import com.programmersbox.kmpuiviews.utils.AppConfig
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private const val DimRow = "Dim the room while watching"

@OptIn(ExperimentalTestApi::class)
class XrSettingsGroupTest {

    private class FakeSpaceController : SpaceController {
        override var space by mutableStateOf(Space.Home)
        var picked by mutableStateOf(Surroundings.MyRoom)
        override val surroundings get() = picked
        override val switching = false
        override fun enterFullSpace() {
            space = Space.Full
        }

        override fun exitFullSpace() {
            space = Space.Home
        }

        override fun setSurroundings(value: Surroundings) {
            picked = value
        }
    }

    private val controller = FakeSpaceController()

    @BeforeTest
    fun setUp() {
        otakuDataStore = PreferenceDataStoreFactory.createWithPath(
            produceFile = { File(createTempDirectory("xr_settings").toFile(), "otaku.preferences_pb").toOkioPath() },
        )
    }

    private fun app(name: String) = AppConfig(name, BuildType.NoFirebase, isDebug = false)

    private fun ComposeUiTest.showGroup(appName: String = "MangaWorld") = setContent {
        CompositionLocalProvider(LocalSpaceController provides controller) { XrSettingsGroup(app(appName)) }
    }

    // The Space row comes first, then Open in.
    private fun ComposeUiTest.option(text: String, row: Int) = onAllNodesWithText(text)[row]

    @Test
    fun nothing_shows_without_xr() = runComposeUiTest {
        setContent { XrSettingsGroup(app("AnimeWorld")) }

        onRoot().assertExists()
        onNodeWithText("XR headset").assertDoesNotExist()
        onNodeWithText("Surroundings").assertDoesNotExist()
    }

    @Test
    fun the_group_shows_space_open_in_and_surroundings() = runComposeUiTest {
        showGroup()

        onNodeWithText("XR headset").assertExists()
        onNodeWithText("Experimental").assertExists()
        onNodeWithText("Space").assertExists()
        onNodeWithText("Open in").assertExists()
        onNodeWithText("Surroundings").assertExists()
    }

    @Test
    fun the_space_row_switches_spaces() = runComposeUiTest {
        showGroup()

        option("Full Space", row = 0).performClick()
        waitForIdle()

        assertEquals(Space.Full, controller.space)
        option("Full Space", row = 0).assertIsSelected()
    }

    @Test
    fun surroundings_explain_themselves_in_home_space() = runComposeUiTest {
        showGroup()

        onNodeWithText("Works in Full Space").assertExists()
        onNodeWithText("My room").assertIsNotEnabled()
        onNodeWithText("Virtual").assertIsNotEnabled()
    }

    @Test
    fun surroundings_can_be_picked_in_full_space() = runComposeUiTest {
        controller.space = Space.Full
        showGroup()

        onNodeWithText("Works in Full Space").assertDoesNotExist()
        onNodeWithText("Virtual").assertIsEnabled().performClick()
        waitForIdle()

        assertEquals(Surroundings.Virtual, controller.surroundings)
        onNodeWithText("Virtual").assertIsSelected()
    }

    @Test
    fun picking_open_in_saves_it() = runComposeUiTest {
        showGroup()

        option("Full Space", row = 1).performClick()

        waitUntil { runBlocking { xrOpenIn.get() } == Space.Full }
        assertEquals(Space.Home, controller.space)
    }

    @Test
    fun the_dim_row_shows_only_in_animeworld() {
        listOf("AnimeWorld" to 1, "MangaWorld" to 0, "NovelWorld" to 0).forEach { (app, count) ->
            runComposeUiTest {
                showGroup(app)
                onAllNodesWithText(DimRow).assertCountEquals(count)
            }
        }
    }

    @Test
    fun the_dim_row_is_on_until_it_is_turned_off() = runComposeUiTest {
        controller.space = Space.Full
        showGroup("AnimeWorld")

        onNodeWithText(DimRow).assertIsOn().performClick()
        waitUntil { runBlocking { !xrDimWhileWatching.get() } }
        waitForIdle()
        onNodeWithText(DimRow).assertIsOff()
    }

    @Test
    fun the_titles_of_all_rows_start_in_line() = runComposeUiTest {
        controller.space = Space.Full
        showGroup("AnimeWorld")

        val starts = listOf("Space", "Open in", "Surroundings", DimRow).map {
            onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x
        }
        assertEquals(1, starts.distinct().size, "$starts")
    }

    @Test
    fun the_dim_row_explains_itself_in_home_space() = runComposeUiTest {
        showGroup("AnimeWorld")

        onNodeWithText(DimRow).assertIsNotEnabled().assertTextContains("Works in Full Space")
    }

    @Test
    fun only_the_choices_can_be_pressed() = runComposeUiTest {
        controller.space = Space.Full
        showGroup()

        // Two choices in each of the three rows. A pressable row would be a seventh, without a state to read out.
        onAllNodes(hasClickAction()).assertCountEquals(6)
        onAllNodes(hasClickAction() and isSelectable()).assertCountEquals(6)
        onNodeWithText("Space", useUnmergedTree = true).performTouchInput { click() }
        onNodeWithText("Surroundings", useUnmergedTree = true).performTouchInput { click() }
        waitForIdle()

        assertEquals(Space.Full, controller.space)
        assertEquals(Surroundings.MyRoom, controller.surroundings)
    }
}
