package com.programmersbox.kmpuiviews.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.domain.AppUpdateCheck
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.spatial.LocalSpaceController
import com.programmersbox.kmpuiviews.spatial.LocalSpatialLayout
import com.programmersbox.kmpuiviews.spatial.RegisteringSpatialLayout
import com.programmersbox.kmpuiviews.spatial.SlotContent
import com.programmersbox.kmpuiviews.spatial.Space
import com.programmersbox.kmpuiviews.spatial.SpaceController
import com.programmersbox.kmpuiviews.spatial.SpatialEdge
import com.programmersbox.kmpuiviews.spatial.SpatialSlots
import com.programmersbox.kmpuiviews.spatial.Surroundings
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.utils.JvmAppLogo
import com.programmersbox.supabaseintegration.Res
import com.programmersbox.supabaseintegration.supabase_logo_icon
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WINDOW = "window"
private const val START_BAR = "start bar"
private const val CONTENT = "content"

private val railLabels = listOf("Browse", "Notifications", "Lists", "Global Search", "Favorites", "Extensions", "Settings")

@OptIn(ExperimentalTestApi::class)
class SpatialShellTest {

    private val slots = SpatialSlots()
    private var current by mutableStateOf<Screen>(Screen.RecentScreen)
    private var showNavBar by mutableStateOf(true)
    private var inFullSpace by mutableStateOf(true)
    private var controller: SpaceController? = object : SpaceController {
        override val space get() = if (inFullSpace) Space.Full else Space.Home
        override val surroundings = Surroundings.MyRoom
        override val switching = false
        override fun enterFullSpace() {
            inFullSpace = true
        }

        override fun exitFullSpace() {
            inFullSpace = false
        }

        override fun setSurroundings(value: Surroundings) = Unit
    }

    private val navActions = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(NavigationActions::class.java)
    ) { proxy, method, args ->
        when (method.name) {
            // Compose compares parameters
            "equals" -> args[0] === proxy
            "currentDestination" -> args[0] == current
            "homeScreenNavigate" -> current = args[0] as Screen
            else -> null
        }
    } as NavigationActions

    private val koin = koinApplication {
        modules(
            module {
                single { JvmAppLogo(Res.drawable.supabase_logo_icon) }
                single<DataStoreHandling> { createTestDataStoreHandling() }
                single { AppUpdateRepository(AppUpdateCheck(), get(), installedVersion = { "1.0.0" }, fetch = { null }) }
            }
        )
    }

    /** The shell around [screen] in the window, with what floats at the start edge drawn beside it. */
    private fun ComposeUiTest.shell(
        navType: NavigationBarType = NavigationBarType.Rail,
        screen: @Composable () -> Unit = {},
    ) = setContent {
        KoinIsolatedContext(koin) {
            MaterialTheme {
                val layout = remember { RegisteringSpatialLayout(slots) }
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(
                        LocalSpaceController provides controller,
                        LocalSpatialLayout provides layout.takeIf { inFullSpace },
                    ) {
                        Box(Modifier.fillMaxSize().testTag(WINDOW)) {
                            ShellRow(navActions, showNavBar, navType) {
                                Box(Modifier.fillMaxSize().testTag(CONTENT)) { screen() }
                            }
                        }
                    }
                    Box(Modifier.align(Alignment.CenterEnd).testTag(START_BAR)) { Draw(slots.bar(SpatialEdge.Start)) }
                }
            }
        }
    }

    @Composable
    private fun Draw(slot: SlotContent?) {
        if (slot != null) key(slot) { CompositionLocalProvider(slot.locals) { slot.content() } }
    }

    private fun ComposeUiTest.inWindow(text: String) = onNode(hasText(text) and hasAnyAncestor(hasTestTag(WINDOW)))
    private fun ComposeUiTest.inStartBar(text: String) = onNode(hasText(text) and hasAnyAncestor(hasTestTag(START_BAR)))

    @Test
    fun the_rail_floats_in_full_space() = runComposeUiTest {
        shell()

        railLabels.forEach {
            inStartBar(it).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            inWindow(it).assertDoesNotExist()
        }
        // No gap where the docked rail would be
        assertEquals(0.dp, onNodeWithTag(CONTENT).getUnclippedBoundsInRoot().left)
    }

    @Test
    fun the_floating_rail_wraps_its_height_and_stays_within_the_window() = runComposeUiTest {
        shell()

        val height = onNodeWithTag(START_BAR).getUnclippedBoundsInRoot().height
        assertTrue(height in 400.dp..700.dp, "$height")
        inStartBar("Settings").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun the_floating_rail_navigates_and_follows_the_selection() = runComposeUiTest {
        shell()
        inStartBar("Browse").assertIsSelected()

        inStartBar("Favorites").performClick()

        inStartBar("Favorites").assertIsSelected()
        inStartBar("Browse").assertIsNotSelected()
    }

    @Test
    fun the_rail_leaves_when_the_nav_bar_is_hidden() = runComposeUiTest {
        shell()

        showNavBar = false
        waitForIdle()
        assertNull(slots.bar(SpatialEdge.Start))
        onNodeWithText("Browse").assertDoesNotExist()

        showNavBar = true
        inStartBar("Browse").assertIsDisplayed()
    }

    @Test
    fun the_shell_sets_the_window_size() = runComposeUiTest {
        shell()

        val panels = assertNotNull(slots.panels)
        assertEquals(DpSize(1080.dp, 700.dp), panels.main)
        assertNull(panels.start)
        assertNull(panels.end)
    }

    @Test
    fun the_top_edge_is_always_registered() = runComposeUiTest {
        showNavBar = false
        shell()

        assertNotNull(slots.bar(SpatialEdge.Top))
    }

    @Test
    fun a_screen_wins_over_the_shell_even_when_both_enter_full_space_at_once() = runComposeUiTest {
        inFullSpace = false
        shell {
            // The nav host subcomposes its screens too
            BoxWithConstraints { LocalSpatialLayout.current?.Panels(DpSize(620.dp, 700.dp)) }
        }

        inFullSpace = true
        waitForIdle()
        assertEquals(620.dp, slots.panels?.main?.width)

        inFullSpace = false
        waitForIdle()
        assertNull(slots.panels)

        inFullSpace = true
        waitForIdle()
        assertEquals(620.dp, slots.panels?.main?.width)
    }

    @Test
    fun a_screen_opened_in_full_space_wins_over_the_shell() = runComposeUiTest {
        shell { LocalSpatialLayout.current?.Panels(DpSize(620.dp, 700.dp)) }

        assertEquals(620.dp, slots.panels?.main?.width)
    }

    @Test
    fun the_screen_keeps_its_state_when_the_space_changes() = runComposeUiTest {
        var created = 0
        shell { remember { created++ } }

        inFullSpace = false
        waitForIdle()
        inFullSpace = true
        waitForIdle()

        assertEquals(1, created)
    }

    @Test
    fun home_space_rail_ends_with_the_switch() = runComposeUiTest {
        inFullSpace = false
        shell()

        inWindow("Browse").assertIsDisplayed()
        val switch = inWindow("Full Space").assertIsDisplayed().assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        val window = onNodeWithTag(WINDOW).getUnclippedBoundsInRoot()
        assertTrue(switch.top >= inWindow("Settings").getUnclippedBoundsInRoot().bottom)
        assertTrue(window.bottom - switch.bottom <= 16.dp, "not at the bottom: $switch")
        assertTrue(switch.width <= 96.dp, "widens the rail: $switch")

        inWindow("Full Space").performClick()

        inStartBar("Browse").assertIsDisplayed()
        onNodeWithText("Full Space").assertDoesNotExist()
    }

    @Test
    fun no_switch_without_xr() = runComposeUiTest {
        controller = null
        inFullSpace = false
        shell()

        inWindow("Browse").assertIsDisplayed()
        onNodeWithText("Full Space").assertDoesNotExist()
        assertNull(slots.panels)
    }

    @Test
    fun a_window_without_a_rail_gets_no_switch() = runComposeUiTest {
        inFullSpace = false
        shell(NavigationBarType.Bottom)

        onNodeWithText("Browse").assertDoesNotExist()
        onNodeWithText("Full Space").assertDoesNotExist()
    }
}
