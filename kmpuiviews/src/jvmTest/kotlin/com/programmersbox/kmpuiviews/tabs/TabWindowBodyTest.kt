package com.programmersbox.kmpuiviews.tabs

import androidx.compose.runtime.key
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.programmersbox.kmpuiviews.presentation.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Nucleus composes only a window's selected tab. A tab playing video keeps playing when the user switches away: its
 * player lives in the tab's ViewModel store, which outlives the tab's composition, and the mini player shows it.
 */
@OptIn(ExperimentalTestApi::class)
class TabWindowBodyTest {

    /** A tab's player, held by a ViewModel in the tab's store as AnimeWorld's player is. */
    class PlayerViewModel : ViewModel(), MiniPlayerSource {
        override val title = "Episode 1"
        override val frame = MutableStateFlow<ImageBitmap?>(null)
        override val playing = MutableStateFlow(true)
        var cleared = false

        override fun pause() {
            playing.value = false
        }

        override fun resume() {
            playing.value = true
        }

        override fun stop() {
            playing.value = false
        }

        override fun onCleared() {
            cleared = true
        }
    }

    private val controller = TabsController(
        homeNav = TabNavigation3Actions(Screen.RecentScreen),
        keys = TabKeys(listOf(CoreTabKeyProvider)),
        prefs = TabPrefsSnapshot(clickOpensNewTab = false),
    )
    private val registry = MiniPlayerRegistry(controller, scope = CoroutineScope(Dispatchers.Unconfined))
    private val main get() = controller.windows.first()
    private val homeId get() = main.tabs.first().id
    private var player: PlayerViewModel? = null

    /** The window's body as OtakuTabWindows draws it: only the selected tab, under [TabBodyHost]. */
    private fun androidx.compose.ui.test.ComposeUiTest.windowBody(playingTab: TabId) = setContent {
        val selected = activeTabOf(main) ?: return@setContent
        key(selected.id) {
            TabBodyHost(selected, controller) {
                if (selected.id == playingTab) {
                    val vm = viewModel { PlayerViewModel() }
                    if (player !== vm) {
                        player = vm
                        registry.register(selected.id, vm)
                    }
                }
            }
        }
    }

    @Test
    fun switchingAwayFromAPlayingTabKeepsItsViewModelStoreAlive() = runComposeUiTest {
        val playing = controller.open(Screen.WebViewScreen("url-a"), TabOpenMode.Foreground, homeId)
        windowBody(playing)
        waitForIdle()
        val first = assertNotNull(player)

        controller.activate(homeId)
        waitForIdle()
        assertFalse(first.cleared)
        assertTrue(first.playing.value)

        controller.activate(playing)
        waitForIdle()
        assertSame(first, player)
        assertFalse(first.cleared)
    }

    @Test
    fun miniPlayerShowsThePlayingTabWhenAnotherTabIsSelected() = runComposeUiTest {
        val playing = controller.open(Screen.WebViewScreen("url-a"), TabOpenMode.Foreground, homeId)
        windowBody(playing)
        waitForIdle()

        controller.activate(homeId)
        waitForIdle()

        assertEquals(playing, registry.showing.value)
        assertEquals(main.id, registry.showingWindow)
        assertTrue(assertNotNull(player).playing.value)
    }
}
