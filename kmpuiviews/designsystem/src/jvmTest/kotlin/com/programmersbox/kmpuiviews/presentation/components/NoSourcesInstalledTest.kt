package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3WindowSizeClassApi::class)
class NoSourcesInstalledTest {

    private fun ComposeUiTest.show(
        size: DpSize = DpSize(400.dp, 700.dp),
        onGetExtensions: () -> Unit = {},
        onAddRepo: (() -> Unit)? = {},
    ) = setContent {
        MaterialTheme {
            CompositionLocalProvider(
                LocalWindowSizeClass provides WindowSizeClass.calculateFromSize(size),
                LocalSettingsHandling provides createTestNewSettingsHandling(),
            ) {
                NoSourcesInstalled(
                    title = "Nothing to read yet",
                    onGetExtensions = onGetExtensions,
                    onAddRepo = onAddRepo,
                    contentPadding = PaddingValues(top = 64.dp, bottom = 80.dp),
                    modifier = Modifier.requiredSize(size),
                )
            }
        }
    }

    @Test
    fun `each button calls its own callback`() = runComposeUiTest {
        val calls = mutableListOf<String>()
        show(onGetExtensions = { calls += "extensions" }, onAddRepo = { calls += "repo" })

        onNodeWithText("Get extensions").performClick()
        assertEquals(listOf("extensions"), calls)

        onNodeWithText("Add a repo link").performClick()
        assertEquals(listOf("extensions", "repo"), calls)
    }

    @Test
    fun `without repo support there is no repo button and no gap for it`() = runComposeUiTest {
        var opened = 0
        show(onGetExtensions = { opened++ }, onAddRepo = null)

        onNodeWithText("Add a repo link").assertDoesNotExist()
        val button = onNodeWithText("Get extensions")
        assertEquals(18.dp, onNodeWithTag("no_sources_card").getBoundsInRoot().bottom - button.getBoundsInRoot().bottom)
        button.performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `the title is a heading`() = runComposeUiTest {
        show()
        onNodeWithText("Nothing to read yet").assert(isHeading())
    }

    @Test
    fun `the ghost grid is decoration and does not scroll`() = runComposeUiTest {
        show()
        onNodeWithTag("ghost_grid").assertDoesNotExist()
        onNodeWithTag("ghost_grid", useUnmergedTree = true)
            .assertExists()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.ScrollBy))
    }

    @Test
    fun `on a phone the card spans the width above the bottom padding`() = runComposeUiTest {
        show()
        val grid = onNodeWithTag("ghost_grid", useUnmergedTree = true).getBoundsInRoot()
        val card = onNodeWithTag("no_sources_card").getBoundsInRoot()
        assertEquals(380.dp, card.width)
        assertEquals(grid.bottom - 90.dp, card.bottom)
    }

    @Test
    fun `on a wide window the card is centered and at most 360 dp`() = runComposeUiTest {
        show(size = DpSize(900.dp, 700.dp))
        val grid = onNodeWithTag("ghost_grid", useUnmergedTree = true).getBoundsInRoot()
        val card = onNodeWithTag("no_sources_card").getBoundsInRoot()
        assertEquals(360.dp, card.width)
        val gridCenter = (grid.left + grid.right) / 2
        assertTrue(abs((gridCenter - (card.left + card.right) / 2).value) < 1f)
        val areaCenter = (grid.top + 64.dp + grid.bottom - 80.dp) / 2
        assertTrue(abs((areaCenter - (card.top + card.bottom) / 2).value) < 1f)
        assertTrue(card.height < 300.dp)
    }
}
