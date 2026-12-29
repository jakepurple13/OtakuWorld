package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SecondList
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.telemetry.events.OpenedFrom
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The whole screen: the title menu, both lists and search working together. */
@OptIn(ExperimentalTestApi::class)
class RecentViewTest {

    private val fixture = BrowseUiFixture()
    private lateinit var vm: RecentViewModel

    private val popular = source("A", SecondList.Popular)
    private val sameAsRecent = source("B", SecondList.SameAsRecent)

    private fun source(name: String, secondList: SecondList) = FakeApiService(
        serviceName = name,
        recentUrls = List(9) { "$name recent $it" } + "$name both",
        allUrls = listOf("$name both") + List(9) { "$name popular $it" },
        secondList = secondList,
        onSearch = { listOf("$name found $it") },
    )

    @AfterTest
    fun tearDown() = fixture.close()

    /** Replaces what is installed, as the extension loader does. */
    private fun install(vararg services: FakeApiService) = fixture.sources.setSources(
        services.map { KmpSourceInformation(apiService = it, name = it.serviceName, icon = null, packageName = it.serviceName) }
    )

    private fun browse(check: ComposeUiTest.() -> Unit) = runDesktopComposeUiTest(400, 800) {
        install(popular, sameAsRecent)
        fixture.currentSource.tryEmit(popular)
        vm = runOnUiThread { fixture.viewModel() }
        setContent { fixture.Surroundings { RecentView(vm) } }
        waitFor("A recent 0")
        // The title comes from the list of sources, which can load after the feed
        waitFor("A Display")
        check()
    }

    private fun ComposeUiTest.waitFor(text: String) {
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun ComposeUiTest.selectPopular() {
        onNodeWithText("A Display").performClick()
        onNode(isSelectable() and hasText("Popular")).performClick()
        waitFor("A popular 0")
    }

    private fun ComposeUiTest.open(title: String) {
        onNodeWithText(title).performClick()
        waitUntil(timeoutMillis = 5_000) { fixture.opened.lastOrNull()?.first == title }
    }

    private fun ComposeUiTest.search(text: String) {
        onNodeWithContentDescription("Search").performClick()
        onNode(hasSetTextAction()).performTextInput(text)
        onNode(hasSetTextAction()).performImeAction()
    }

    @Test
    fun `the menu switches lists and titles say where they were opened`() = browse {
        open("A recent 1")
        selectPopular()
        onNodeWithText("A recent 0").assertDoesNotExist()
        open("A popular 1")
        search("fox")
        waitFor("A found fox")
        open("A found fox")

        assertEquals(
            listOf("A recent 1" to OpenedFrom.RECENT, "A popular 1" to OpenedFrom.ALL, "A found fox" to OpenedFrom.ALL),
            fixture.opened,
        )
    }

    @Test
    fun `a source without a list of its own shows Recent and the choice comes back after it`() = browse {
        selectPopular()

        fixture.currentSource.tryEmit(sameAsRecent)
        waitFor("B recent 0")
        waitFor("B Display")
        onNodeWithText("Popular").assertDoesNotExist()

        fixture.currentSource.tryEmit(popular)
        waitFor("A popular 0")
        onNodeWithText("A Display").assert(hasText("Popular"))
    }

    @Test
    fun `search moves on to a new source empty`() = browse {
        search("fox")
        waitFor("A found fox")

        fixture.currentSource.tryEmit(sameAsRecent)
        waitUntil(timeoutMillis = 5_000) { vm.currentSource === sameAsRecent }
        waitForIdle()
        onNodeWithText("A found fox").assertDoesNotExist()
        onNodeWithText("Search B Display", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `Tab does not reach what search covers`() = browse {
        search("fox")
        waitFor("A found fox")
        onNodeWithContentDescription("Back").requestFocus()

        val reached = List(12) {
            onRoot().performKeyInput { pressKey(Key.Tab) }
            waitForIdle()
            onAllNodes(isFocused()).fetchSemanticsNodes().map { node ->
                val config = node.config
                config.getOrNull(SemanticsProperties.EditableText)?.text
                    ?: config.getOrNull(SemanticsProperties.ContentDescription)?.first()
                    ?: config.getOrNull(SemanticsProperties.Text)?.first()?.text
            }
        }.flatten().toSet()

        assertEquals(setOf<String?>("fox", "Clear search", "A found fox", "Back"), reached)

        // Closed, the list can be reached again
        with(fixture) { pressBack() }
        onNodeWithText("A recent 0").requestFocus().assertIsFocused()
    }

    @Test
    fun `removing the last source closes search and leaves only the tab name`() = browse {
        search("fox")
        waitFor("A found fox")

        install()
        waitFor("Nothing to read yet")
        waitForIdle()
        onNode(hasSetTextAction()).assertDoesNotExist()
        onNodeWithText("Browse").assertExists()
        onNodeWithText("Recent").assertDoesNotExist()
        onNodeWithContentDescription("Search").assertDoesNotExist()

        // A new source starts with search closed
        install(popular)
        fixture.currentSource.tryEmit(null)
        fixture.currentSource.tryEmit(popular)
        waitFor("A recent 0")
        onNode(hasSetTextAction()).assertDoesNotExist()
    }
}
