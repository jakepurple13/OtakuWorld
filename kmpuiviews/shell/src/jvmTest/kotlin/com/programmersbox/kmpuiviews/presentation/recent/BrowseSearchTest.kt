package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.register
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class BrowseSearchTest {

    private val fixture = BrowseUiFixture()
    private var visible by mutableStateOf(false)
    private var left = 0
    private val opened = mutableListOf<KmpItemModel>()
    private val longPressed = mutableListOf<KmpItemModel>()
    private lateinit var vm: RecentViewModel

    @AfterTest
    fun tearDown() = fixture.close()

    private fun search(check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val source = FakeApiService("A", recentUrls = listOf("a"), onSearch = { if (it == "nothing") emptyList() else listOf("$it one", "$it two") })
        fixture.sources.register(source)
        vm = runOnUiThread { fixture.viewModel() }
        setContent {
            fixture.Surroundings {
                BackHandler { left++ }
                BrowseSearch(
                    visible = visible,
                    sourceName = vm.currentSource?.displayName.orEmpty(),
                    viewModel = vm,
                    onOpen = { opened += it },
                    onLongPress = { longPressed += it },
                    onClose = { visible = false },
                )
            }
        }
        fixture.currentSource.tryEmit(source)
        waitUntil(timeoutMillis = 5_000) { vm.currentSource === source }
        visible = true
        waitForIdle()
        check()
    }

    private val ComposeUiTest.field get() = onNode(hasSetTextAction())

    private fun ComposeUiTest.submit(text: String) {
        field.performTextInput(text)
        field.performImeAction()
    }

    private fun ComposeUiTest.waitFor(text: String) {
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    @Test
    fun opensFocusedAndNamesTheSource() = search {
        field.assertIsFocused()
        onNodeWithText("Search A Display", useUnmergedTree = true).assertExists()
    }

    @Test
    fun backClosesSearchBeforeLeaving() = search {
        submit("fox")
        waitFor("fox one")

        with(fixture) { pressBack() }
        assertFalse(visible)
        assertEquals(0, left)
        assertEquals("", vm.searchText)
        assertTrue(vm.searchResults.isEmpty())
        field.assertDoesNotExist()

        with(fixture) { pressBack() }
        assertEquals(1, left)
    }

    @Test
    fun arrowClosesSearch() = search {
        submit("fox")
        waitFor("fox one")
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
        assertFalse(visible)
        assertTrue(vm.searchResults.isEmpty())
    }

    @Test
    fun submittingSearchesCurrentSource() = search {
        submit("fox")
        waitFor("fox one")
        onNodeWithText("fox two").assertExists()
        onNodeWithText("No matches").assertDoesNotExist()
        field.assertIsNotFocused()
    }

    @Test
    fun saysWhenNothingWasFound() = search {
        onNodeWithText("No matches").assertDoesNotExist()
        submit("nothing")
        waitFor("No matches")
    }

    @Test
    fun blankTextIsNotASearchThatFoundNothing() = search {
        field.performImeAction()
        waitForIdle()
        onNodeWithText("No matches").assertDoesNotExist()
    }

    @Test
    fun openingAResultCallsOnOpen() = search {
        submit("fox")
        waitFor("fox one")
        onNodeWithText("fox one").performClick()
        onNodeWithText("fox two").performTouchInput { longClick() }
        waitForIdle()

        assertEquals(listOf("fox one"), opened.map { it.title })
        assertEquals(listOf("fox two"), longPressed.map { it.title })
        assertTrue(visible)
    }
}
