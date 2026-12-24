package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpuiviews.presentation.components.CoverLanding
import com.programmersbox.kmpuiviews.presentation.components.LocalCoverLanding
import com.programmersbox.kmpuiviews.presentation.recent.BrowseContent.Empty
import com.programmersbox.kmpuiviews.presentation.recent.BrowseContent.List
import com.programmersbox.kmpuiviews.presentation.recent.BrowseContent.Loading
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class RecentScreenTest {

    private var content by mutableStateOf(Loading)
    private var onScreen by mutableStateOf(true)

    /** Every landing the list was given, in order, without repeats. */
    private val landings = mutableListOf<CoverLanding?>()

    private fun ComposeUiTest.show(start: BrowseContent) {
        content = start
        setContent {
            val holder = rememberSaveableStateHolder()
            // Like navigation: leaving disposes the screen and keeps only its saved state
            if (onScreen) holder.SaveableStateProvider("browse") {
                BrowseContentSwitcher(
                    content = content,
                    empty = { Text("empty") },
                    loading = { Text("loading") },
                    list = {
                        val landing = LocalCoverLanding.current
                        SideEffect { if (landings.isEmpty() || landings.last() != landing) landings += landing }
                        Text("list")
                    },
                )
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.go(to: BrowseContent) {
        content = to
        waitForIdle()
    }

    private val landingCount get() = landings.count { it != null }

    @Test
    fun `browse content follows the sources and items`() {
        assertEquals(Loading, browseContent(sourcesLoaded = false, hasSources = false, hasItems = false))
        assertEquals(Empty, browseContent(sourcesLoaded = true, hasSources = false, hasItems = false))
        assertEquals(Loading, browseContent(sourcesLoaded = true, hasSources = true, hasItems = false))
        assertEquals(List, browseContent(sourcesLoaded = false, hasSources = true, hasItems = true))
    }

    @Test
    fun `an ordinary load does not land the covers`() = runComposeUiTest {
        show(Loading)
        go(List)
        onNodeWithText("list").assertExists()
        assertEquals(0, landingCount)
    }

    @Test
    fun `covers land once after the empty state, then nothing is left behind`() = runComposeUiTest {
        show(Empty)
        go(Loading)
        go(List)
        assertEquals(1, landingCount)
        assertNull(landings.last())

        go(Loading)
        go(List)
        assertEquals(1, landingCount)

        go(Empty)
        go(List)
        assertEquals(2, landingCount)
        assertNull(landings.last())
    }

    @Test
    fun `covers land when coming back from the extensions screen`() = runComposeUiTest {
        show(Empty)
        onScreen = false
        waitForIdle()
        content = List
        onScreen = true
        waitForIdle()
        assertEquals(1, landingCount)

        onScreen = false
        waitForIdle()
        onScreen = true
        waitForIdle()
        assertEquals(1, landingCount)
    }
}
