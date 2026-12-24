package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.CoverLanding
import com.programmersbox.kmpuiviews.presentation.components.LocalCoverLanding
import com.programmersbox.kmpuiviews.presentation.recent.BrowseContent.Empty
import com.programmersbox.kmpuiviews.presentation.recent.BrowseContent.List
import com.programmersbox.kmpuiviews.presentation.recent.BrowseContent.Loading
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalSharedElementScope
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuImageElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.customSharedElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
                    selected = BrowseList.Recent,
                    content = { content },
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

    /** Two lists that both hold the title "shared", in an app that flies covers between screens. */
    @OptIn(ExperimentalSharedTransitionApi::class)
    private fun ComposeUiTest.showLists(
        contentOf: (BrowseList) -> BrowseContent = { List },
    ) {
        setContent {
            SharedTransitionLayout(Modifier.size(300.dp)) {
                AnimatedVisibility(true) {
                    CompositionLocalProvider(
                        LocalSharedElementScope provides this@SharedTransitionLayout,
                        LocalNavigationAnimatedScope provides this,
                    ) {
                        BrowseContentSwitcher(
                            selected = selected,
                            content = contentOf,
                            empty = { Text("empty") },
                            loading = { Text("loading") },
                            list = { list ->
                                val landing = LocalCoverLanding.current
                                SideEffect { landing?.let { landings += it } }
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .customSharedElement(OtakuImageElement(SharedItemKey("shared", "source")))
                                        .background(if (list == BrowseList.Recent) Color.Red else Color.Blue)
                                ) { Text("$list titles") }
                            },
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    private var selected by mutableStateOf(BrowseList.Recent)

    private fun ComposeUiTest.leftOf(text: String) = onNodeWithText(text).getUnclippedBoundsInRoot().left

    @Test
    fun `the second list slides in from the end and out again`() = runComposeUiTest {
        showLists()
        mainClock.autoAdvance = false

        selected = BrowseList.Second
        mainClock.advanceTimeBy(150)
        // Each list keeps its own titles and place, also for a title that is in both
        val recent = leftOf("Recent titles")
        val second = leftOf("Second titles")
        assertTrue(recent < 0.dp && recent > (-300).dp, "Recent at $recent")
        assertTrue(second > 0.dp && second < 300.dp, "Second at $second")
        assertEquals(300f, (second - recent).value, 1f)
        // Drawn there too: a shared cover is drawn apart from its place in the list
        val pixels = onRoot().captureToImage().toPixelMap()
        val edge = with(density) { second.roundToPx() }
        assertEquals(Color.Red, pixels[edge - 5, pixels.height / 2])
        assertEquals(Color.Blue, pixels[edge + 5, pixels.height / 2])

        mainClock.advanceTimeBy(1_000)
        assertEquals(0.dp, leftOf("Second titles"))
        onNodeWithText("Recent titles").assertDoesNotExist()

        selected = BrowseList.Recent
        mainClock.advanceTimeBy(150)
        assertTrue(leftOf("Recent titles") < 0.dp)
        assertTrue(leftOf("Second titles") > 0.dp)
    }

    @Test
    fun `a list that is still loading slides in as placeholders, without landing its covers`() = runComposeUiTest {
        var second by mutableStateOf(Loading)
        showLists(contentOf = { if (it == BrowseList.Recent) List else second })
        mainClock.autoAdvance = false

        selected = BrowseList.Second
        mainClock.advanceTimeBy(150)
        val placeholders = leftOf("loading")
        assertTrue(placeholders > 0.dp)
        assertTrue(leftOf("Recent titles") < 0.dp)

        // The titles arrive during the slide and follow it
        second = List
        mainClock.advanceTimeBy(50)
        assertTrue(leftOf("Second titles") in 0.dp..placeholders)

        mainClock.advanceTimeBy(1_000)
        assertEquals(0.dp, leftOf("Second titles"))
        assertEquals(0, landingCount)
    }
}
