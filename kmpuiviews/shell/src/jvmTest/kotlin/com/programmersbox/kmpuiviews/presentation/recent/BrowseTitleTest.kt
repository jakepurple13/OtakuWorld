package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.programmersbox.kmpmodels.SecondList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class)
class BrowseTitleTest {

    private var selected by mutableStateOf(BrowseList.Recent)

    private fun ComposeUiTest.show(secondList: SecondList?) {
        setContent { BrowseTitle("Harbor Pages", selected, secondList) { selected = it } }
    }

    private fun ComposeUiTest.menuItem(text: String) = onNode(isSelectable() and hasText(text))

    private fun ComposeUiTest.assertOffers(second: String) {
        onNodeWithText("Recent").performClick()
        menuItem("Recent").assertExists()
        menuItem(second).performClick()

        assertEquals(BrowseList.Second, selected)
        // The menu is gone and the title names the new list
        menuItem("Recent").assertDoesNotExist()
        onNodeWithText("Harbor Pages").assertTextEquals("Harbor Pages", second)
    }

    @Test
    fun popularSourceOffersRecentAndPopular() = runComposeUiTest {
        show(SecondList.Popular)
        assertOffers("Popular")
    }

    @Test
    fun allSourceOffersRecentAndAll() = runComposeUiTest {
        show(SecondList.All)
        assertOffers("All")
    }

    @Test
    fun sameAsRecentShowsNoMenu() = runComposeUiTest {
        show(SecondList.SameAsRecent)
        onNodeWithText("Harbor Pages").assertExists()
        listOf("Recent", "Popular", "All").forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun selectedItemIsMarked() = runComposeUiTest {
        selected = BrowseList.Second
        show(SecondList.Popular)
        onNodeWithText("Harbor Pages").performClick()
        menuItem("Popular").assertIsSelected()
        menuItem("Recent").assertIsNotSelected()
    }

    @Test
    fun titleIsOneNamedControl() = runComposeUiTest {
        show(SecondList.Popular)
        onNodeWithText("Harbor Pages")
            .assertTextEquals("Harbor Pages", "Recent")
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
            .assert(SemanticsMatcher("names its action") { it.config[SemanticsActions.OnClick].label == "Change list" })
    }

    @Test
    fun barKeepsItsHeightAndIcons() = runComposeUiTest {
        var secondList by mutableStateOf(SecondList.Popular)
        setContent {
            // Large text, where two lines of the title would no longer fit
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                TopAppBar(
                    title = { BrowseTitle("A source name that is far too long for a phone", selected, secondList) {} },
                    actions = { IconButton({}, Modifier.testTag("search")) { Icon(Icons.Default.Search, null) } },
                    modifier = Modifier.width(320.dp).testTag("bar"),
                )
            }
        }
        val bar = onNodeWithTag("bar").getUnclippedBoundsInRoot()
        val title = onNodeWithText("A source name", substring = true).getUnclippedBoundsInRoot()
        assertTrue(title.top >= bar.top && title.bottom <= bar.bottom, "$title does not fit $bar")
        val icon = onNodeWithTag("search").getUnclippedBoundsInRoot()
        assertTrue(icon.left >= title.right && icon.right <= bar.right, "$icon was pushed out of $bar")

        secondList = SecondList.SameAsRecent
        waitForIdle()
        assertEquals(bar.height, onNodeWithTag("bar").getUnclippedBoundsInRoot().height)
        assertEquals(icon, onNodeWithTag("search").getUnclippedBoundsInRoot())
    }
}
