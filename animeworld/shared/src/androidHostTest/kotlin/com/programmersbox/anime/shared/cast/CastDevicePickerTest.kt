package com.programmersbox.anime.shared.cast

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.mediarouter.media.MediaRouter
import com.programmersbox.anime.shared.link.LinkedTv
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w411dp-h891dp")
class CastDevicePickerTest {
    private val rule = CastUiRule()

    @get:Rule
    val rules = rule.chain
    private val compose get() = rule.compose
    private val livingRoom = LinkedTv("living-room", "Living room", "token", "secret")
    private val bedroom = LinkedTv("bedroom", "Bedroom", "token", "secret")

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size
    /** Of the text itself, not of its row. */
    private fun top(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().top

    @Test
    fun tvs_come_first() {
        // Any route will do. This one is always there.
        val route = MediaRouter.getInstance(RuntimeEnvironment.getApplication()).defaultRoute
        val picked = mutableListOf<Any>()
        compose.setContent {
            MaterialTheme {
                CastDevices(
                    tvs = listOf(livingRoom),
                    routes = listOf(route),
                    connectingTv = null,
                    connectingRoute = null,
                    onTv = { picked += it },
                    onRoute = { picked += it },
                )
            }
        }
        assertTrue(top("Living room") < top("AnimeWorld TV"))
        assertTrue(top("AnimeWorld TV") < top(route.name))
        assertTrue(top(route.name) < top("Chromecast"))
        compose.onNodeWithText("Living room").performClick()
        compose.onNodeWithText(route.name).performClick()
        assertEquals(listOf(livingRoom, route), picked)
    }

    @Test
    fun choosing_a_tv() {
        val seen = mutableListOf<String>()
        var isOpen by mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                if (isOpen) CastDevicePickerSheet(onDismiss = { seen += "dismissed" }, onConnected = { seen += "connected" })
            }
        }
        compose.waitForIdle()
        assertEquals(1, shown("No TVs found on this Wi-Fi"))
        // The search goes on while it is open
        assertEquals(1, rule.tv.openTvs.subscriptionCount.value)
        rule.tv.openTvs.value = listOf(livingRoom, bedroom)
        compose.waitUntil { shown("No TVs found on this Wi-Fi") == 0 }
        assertEquals(2, shown("AnimeWorld TV"))

        compose.onNodeWithText("Bedroom").performClick()
        assertEquals(listOf("bedroom"), rule.tv.chosen)
        compose.waitForIdle()
        assertEquals(emptyList(), seen)
        rule.tv.state.value = CastUiState(CastConnection.Connected, "Bedroom")
        compose.waitUntil { seen.isNotEmpty() }
        assertEquals(listOf("connected"), seen)
        isOpen = false
        compose.waitUntil { rule.tv.openTvs.subscriptionCount.value == 0 }
    }
}
