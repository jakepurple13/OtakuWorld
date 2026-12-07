package com.programmersbox.kmpuiviews.tabs

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpuiviews.presentation.Screen
import kotlin.test.Test
import kotlin.test.assertEquals

/** Nucleus binds a window one frame after its first composition. A tab body composed before that has no window chrome. */
@OptIn(ExperimentalTestApi::class)
class BoundWindowBodyTest {
    private val controller = TabsController(
        homeNav = TabNavigation3Actions(Screen.RecentScreen),
        keys = TabKeys(listOf(CoreTabKeyProvider)),
        prefs = TabPrefsSnapshot(clickOpensNewTab = false),
    )

    @Test
    fun bodyComposesOnlyOnceTheWindowIsBound() = runComposeUiTest {
        val window = mutableStateOf<BrowserWindowState?>(null)
        var bodies = 0
        var bound = 0
        setContent {
            BoundWindowBody(window.value, body = { bodies++ }) { _, body ->
                bound++
                body()
            }
        }
        waitForIdle()
        assertEquals(0, bodies, "body composed before the window was bound")
        window.value = controller.windows.first()
        waitForIdle()
        assertEquals(1, bound)
        assertEquals(1, bodies)
    }
}
