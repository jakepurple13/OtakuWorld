package com.programmersbox.kmpuiviews.presentation.globalsearch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalSharedElementScope
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuImageElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class GlobalSearchScreenTest {

    private val fixture = GlobalSearchUiFixture()

    @AfterTest
    fun tearDown() = fixture.close()

    private fun runScreenTest(test: suspend ComposeUiTest.(GlobalSearchUiFixture) -> Unit) = runComposeUiTest { test(fixture) }

    private fun ComposeUiTest.awaitText(text: String): SemanticsNodeInteraction {
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
        return onAllNodesWithText(text).onFirst()
    }

    private val ComposeUiTest.field get() = onNode(hasSetTextAction())

    private val ComposeUiTest.list get() = onAllNodes(hasScrollToIndexAction()).onFirst()

    // One content per state

    @Test
    fun startWithoutRecentSearches() = runScreenTest {
        it.install("a")
        it.run { show() }
        awaitText("Search every source at once").assertIsDisplayed()
        field.assertIsNotFocused()
    }

    @Test
    fun typingFiltersRecentSearchesAndSearchesNothing() = runScreenTest {
        it.install("a")
        it.addRecent("harbor", "moon", "garden")
        it.run { show() }
        awaitText("moon").assertIsDisplayed()

        field.performTextInput("ar")

        awaitText("Search for “ar”").assertIsDisplayed()
        onNodeWithText("harbor").assertIsDisplayed()
        onNodeWithText("garden").assertIsDisplayed()
        waitUntil { onAllNodesWithText("moon").fetchSemanticsNodes().isEmpty() }
        assertEquals(emptyList(), it.searched.toList())
    }

    @Test
    fun resultsFillInAsSourcesAnswer() = runScreenTest {
        it.install("Inkwell", "PanelBox", "Komaru", "Harbor")
        it.run { show("moon") }
        awaitText("Searching, 0 of 4 sources").assertIsDisplayed()
        onNodeWithText("Inkwell Display").assertExists()
        onNodeWithText("Best match").assertDoesNotExist()

        it.answer("Inkwell", "Moon", "Paper Moon Detective")
        awaitText("Best match").assertIsDisplayed()
        onNodeWithText("Paper Moon Detective").assertExists()

        it.answer("PanelBox", "Moon")
        it.answer("Komaru")
        it.fail("Harbor")
        awaitText("3 results from 2 sources").assertIsDisplayed()
        onNodeWithText("On 2 sources").assertIsDisplayed()
        // The card shows its only title
        assertEquals(1, onAllNodesWithText("PanelBox Display").fetchSemanticsNodes().size)

        list.performScrollToNode(hasText("No matches on Komaru Display"))
        onNodeWithText("Harbor Display didn't respond").assertIsDisplayed()
    }

    @Test
    fun offlineSearchRunsOnTryNow() = runScreenTest {
        it.install("a")
        it.connected.value = false
        it.run { show("moon") }
        awaitText("You're offline").assertIsDisplayed()
        assertEquals(emptyList(), it.searched.toList())

        onNodeWithText("Try now").performClick()
        it.answer("a", "Moon")
        awaitText("1 result from 1 source").assertIsDisplayed()
    }

    @Test
    fun allFailedRetriesEverySource() = runScreenTest {
        it.install("a", "b")
        it.fail("a", "b")
        it.run { show("moon") }
        awaitText("No source responded").assertIsDisplayed()

        it.reset("a")
        it.reset("b")
        onNodeWithText("Retry all").performClick()
        it.answer("a", "Moon")
        it.answer("b", "Moon")
        awaitText("2 results from 2 sources").assertIsDisplayed()
    }

    @Test
    fun noMatchesRetriesTheFailedSource() = runScreenTest {
        it.install("a", "b")
        it.answer("a")
        it.fail("b")
        it.run { show("zeppelin") }
        awaitText("No matches for “zeppelin”").assertIsDisplayed()

        it.reset("b")
        onNodeWithText("Retry b Display").performClick()
        it.answer("b", "Zeppelin")
        awaitText("1 result from 1 source").assertIsDisplayed()
        assertEquals(3, it.searched.size)
    }

    @Test
    fun noSourcesOpensTheExtensions() = runScreenTest {
        it.sources.markLoaded()
        it.run { show() }
        awaitText("No sources installed").assertIsDisplayed()
        onNodeWithText("Get extensions").performClick()
        assertEquals(listOf("extensionList()"), it.navigated)
    }

    // Searching

    @Test
    fun recentSearchRunsOnTap() = runScreenTest {
        it.install("a")
        it.addRecent("moon")
        it.run { show() }
        field.performClick()
        awaitText("moon").performClick()

        awaitText("Searching, 0 of 1 source")
        field.assertTextContains("moon").assertIsNotFocused()
        assertEquals(listOf("moon"), it.searched.toList())
    }

    @Test
    fun keyboardActionSearchesAndHidesTheKeyboard() = runScreenTest {
        it.install("a")
        it.run { show() }
        field.performClick()
        field.performTextInput("moon")
        field.performImeAction()

        awaitText("Searching, 0 of 1 source")
        field.assertIsNotFocused()
    }

    @Test
    fun removedRecentSearchLeaves() = runScreenTest {
        it.install("a")
        it.addRecent("moon", "harbor")
        it.run { show() }
        awaitText("moon")
        onNodeWithContentDescription("Remove moon").performClick()
        waitUntil { onAllNodesWithText("moon").fetchSemanticsNodes().isEmpty() }
        onNodeWithText("harbor").assertExists()
    }

    @Test
    fun backWhileEditingBringsTheResultsBackOnce() = runScreenTest {
        it.install("a")
        it.answer("a", "Moon")
        it.run { show("moon") }
        awaitText("1 result from 1 source")

        field.performTextReplacement("moonrise")
        awaitText("Search for “moonrise”")
        it.run { pressBack() }
        awaitText("1 result from 1 source").assertIsDisplayed()
        field.assertTextContains("moon").assertIsNotFocused()
        assertEquals(0, it.backsPassedOn)

        it.run { pressBack() }
        assertEquals(1, it.backsPassedOn)
        assertEquals(1, it.searched.size)
    }

    @Test
    fun clearShowsTheStartAndKeepsTheField() = runScreenTest {
        it.install("a")
        it.answer("a", "Moon")
        it.run { show("moon") }
        awaitText("1 result from 1 source")

        onNodeWithContentDescription("Clear search").performClick()
        awaitText("Search every source at once").assertIsDisplayed()
        field.assertIsFocused()
    }

    @Test
    fun focusRequestFocusesTheFieldAndIsConsumed() = runScreenTest {
        it.install("a")
        it.run { show() }
        field.assertIsNotFocused()

        runOnIdle { it.focusRequest.request() }
        waitForIdle()

        field.assertIsFocused()
        assertFalse(it.focusRequest.pending)
    }

    // Results

    @Test
    fun coversAndCardButtonsOpenTheirOwnSource() = runScreenTest {
        it.install("a", "b")
        it.answer("a", "Moon", "Moon Garden")
        it.run { show("moon") }
        awaitText("Moon Garden")
        it.answer("b", "Moon")
        awaitText("3 results from 2 sources")

        onNodeWithText("Moon Garden").performClick()
        waitForIdle()
        onNodeWithText("b Display").performClick()
        waitForIdle()
        onNodeWithText("2").performClick()
        waitForIdle()

        assertEquals(listOf("details(a/Moon Garden, search)", "details(b/Moon, search)", "sourceSearch(a, moon)"), it.navigated)
    }

    @Test
    fun cardButtonsNameTheLanguageOfSourcesWithOneName() = runScreenTest {
        it.install("Multi-en", language = "en")
        it.install("Multi-es", language = "es")
        it.answer("Multi-en", "Moon")
        it.answer("Multi-es", "Moon")
        it.run { show("moon") }
        awaitText("On 2 sources")
        // Beside the name, so it is not cut off with it
        onNodeWithText("(en)", useUnmergedTree = true).assertIsDisplayed()
        onNodeWithText("(es)", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun statusBarOpensTheListOfSources() = runScreenTest {
        it.install("a", "b")
        it.answer("a", "Moon")
        it.answer("b")
        it.run { show("moon") }
        awaitText("1 result from 1 source").performClick()
        awaitText("No matches").assertIsDisplayed()

        onNodeWithText("1 result from 1 source").performClick()
        waitUntil { onAllNodesWithText("No matches").fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun touchKeepsTheCard() = runScreenTest { cardIsKeptAfter(it) { list.performTouchInput { down(center); up() } } }

    @Test
    fun mouseWheelKeepsTheCard() = runScreenTest { cardIsKeptAfter(it) { list.performMouseInput { moveTo(center); scroll(1f) } } }

    private fun ComposeUiTest.cardIsKeptAfter(fixture: GlobalSearchUiFixture, action: () -> Unit) {
        fixture.install("a", "b")
        fixture.run { show("moon") }
        awaitText("Searching, 0 of 2 sources")
        fixture.answer("a", "Moonrise")
        awaitText("Best match")

        action()
        // Would otherwise win, since it equals the search
        fixture.answer("b", "Moon")

        awaitText("2 results from 2 sources")
        assertEquals("Moonrise", (fixture.viewModel.session.state.value as GlobalSearchUiState.Results).card?.title)
    }

    @Test
    fun aSearchStartsAtTheTopAndTypingLeavesTheResultsInPlace() = runScreenTest {
        val names = List(8) { index -> "s$index" }.toTypedArray()
        it.install(*names)
        names.forEach { name -> it.answer(name, "Moon $name") }
        it.addRecent(*Array(30) { index -> "moon $index" })
        it.run { show("mo") }
        awaitText("8 results from 8 sources")
        list.performScrollToNode(hasText("s7 Display"))
        waitForIdle()

        field.performTextReplacement("moon")
        awaitText("Search for “moon”").assertIsDisplayed()

        it.run { pressBack() }
        awaitText("s7 Display").assertIsDisplayed()

        field.performTextReplacement("moon")
        awaitText("Search for “moon”").performClick()
        awaitText("8 results from 8 sources").assertIsDisplayed()
    }

    @Test
    fun submittingBlankTextLeavesTheResultsInPlace() = runScreenTest {
        val names = List(8) { index -> "s$index" }.toTypedArray()
        it.install(*names)
        names.forEach { name -> it.answer(name, "Moon $name") }
        it.run { show("mo") }
        awaitText("8 results from 8 sources")
        list.performScrollToNode(hasText("s7 Display"))

        field.performTextReplacement(" ")
        awaitText("Search every source at once")
        field.performImeAction()
        waitForIdle()
        it.run { pressBack() }

        awaitText("s7 Display").assertIsDisplayed()
    }

    /** The names of the composables that [action] runs, each time they run. Skipped ones are not in it. */
    @OptIn(InternalComposeTracingApi::class)
    private fun ComposeUiTest.composedDuring(action: () -> Unit): List<String> {
        val composed = mutableListOf<String>()
        Composer.setTracer(
            object : CompositionTracer {
                override fun isTraceInProgress() = true
                override fun traceEventEnd() = Unit
                override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                    // "package.Name (File.kt:1)"
                    composed += info.substringBefore(" (").substringAfterLast('.')
                }
            }
        )
        try {
            action()
            waitForIdle()
        } finally {
            Composer.setTracer(null)
        }
        return composed
    }

    @Test
    fun anAnswerComposesOnlyWhatItChanges() = runScreenTest {
        it.install("a", "b", "c")
        it.run { show("moon") }
        awaitText("Searching, 0 of 3 sources")
        val first = composedDuring {
            it.answer("a", "Moon", "Moon Garden")
            awaitText("Moon Garden")
        }
        // The names are the right ones
        assertEquals(1, first.count { name -> name == "SourceRow" })
        assertTrue("BestMatchCard" in first)

        val second = composedDuring {
            it.answer("b", "Paper Moon")
            awaitText("Paper Moon")
        }
        assertEquals(1, second.count { name -> name == "SourceRow" }, "only the new row")
        assertEquals(0, second.count { name -> name.startsWith("BestMatch") }, "the card stays the same")
    }

    @Test
    fun aNewFavoriteGetsItsHeartInTheRowAndOnTheCard() = runScreenTest {
        it.install("a", "b")
        it.answer("a", "Moon", "Moon Garden")
        it.answer("b", "Moon")
        it.run { show("moon") }
        awaitText("3 results from 2 sources")
        val heart = hasContentDescription("In your favorites")
        onNode(heart).assertDoesNotExist()

        it.addFavorites("a/Moon Garden", "b/Moon")

        waitUntil(timeoutMillis = 5_000) { onAllNodes(heart).fetchSemanticsNodes().size == 2 }
        onNode(hasText("Moon Garden") and heart).assertIsDisplayed()
        onNode(hasText("b Display") and heart).assertIsDisplayed()
    }

    @Test
    fun aNewSearchShowsTheFirstCoversAgain() = runScreenTest {
        it.install("a")
        it.answer("a", *Array(12) { index -> "Garden $index" })
        it.run { show("moon") }
        awaitText("12 results from 1 source")
        val row = hasScrollToIndexAction() and hasAnyAncestor(hasScrollToIndexAction())
        onNode(row).performScrollToNode(hasText("Garden 11"))
        waitForIdle()
        onNodeWithText("Garden 0").assertDoesNotExist()

        // Only typing keeps the place
        field.performTextReplacement("garden of")
        awaitText("Search for “garden of”")
        it.run { pressBack() }
        awaitText("Garden 11").assertIsDisplayed()

        field.performTextReplacement("garden of")
        awaitText("Search for “garden of”").performClick()
        awaitText("12 results from 1 source")
        awaitText("Garden 0").assertIsDisplayed()
    }

    @Test
    fun aNewSearchShowsTheCardWithFewButtonsAgain() = runScreenTest {
        val names = List(5) { index -> "s$index" }.toTypedArray()
        it.install(*names)
        names.forEach { name -> it.answer(name, "Moon") }
        it.run { show("moon") }
        awaitText("2 more").performClick()
        awaitText("Show less")

        field.performTextReplacement("moo")
        awaitText("Search for “moo”").performClick()

        awaitText("5 results from 5 sources")
        awaitText("2 more").assertIsDisplayed()
    }

    @Test
    fun retryCanBringUpACardWhereThereWasNone() = runScreenTest {
        it.install("a", "b")
        it.answer("a", "Garden")
        it.fail("b")
        it.run { show("moon") }
        awaitText("1 result from 1 source")
        onNodeWithText("Best match").assertDoesNotExist()

        it.reset("b")
        // A real tap, so the list sees the touch first
        onNodeWithText("Retry").performTouchInput { click() }
        it.answer("b", "Moon")

        awaitText("2 results from 2 sources")
        awaitText("Best match").assertIsDisplayed()
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun coversFlyToDetailsAndBack() = runScreenTest {
        it.install("a", "b")
        it.answer("a", "Moon", "Moon Garden")
        var details by mutableStateOf<SharedItemKey?>(null)
        var matched = { false }
        it.run {
            show("moon") { screen ->
                val saved = rememberSaveableStateHolder()
                SharedTransitionLayout {
                    AnimatedContent(details) { item ->
                        CompositionLocalProvider(
                            LocalSharedElementScope provides this@SharedTransitionLayout,
                            LocalNavigationAnimatedScope provides this,
                        ) {
                            if (item == null) {
                                saved.SaveableStateProvider("search") { screen() }
                            } else {
                                val cover = rememberSharedContentState(OtakuImageElement(item))
                                matched = { cover.isMatchFound }
                                Box(Modifier.sharedElement(cover, this).size(200.dp))
                            }
                        }
                    }
                }
            }
        }
        awaitText("Moon Garden")
        it.answer("b", "Moon", "Moon Garden")
        awaitText("4 results from 2 sources")

        fun flies(item: SharedItemKey, tapped: String) {
            onAllNodesWithText(tapped).onFirst().performClick()
            waitForIdle()
            mainClock.autoAdvance = false
            listOf(item, null).forEach { target ->
                details = target
                Snapshot.sendApplyNotifications()
                repeat(5) { mainClock.advanceTimeByFrame() }
                assertTrue(matched(), "$item to ${target ?: "search"}")
                mainClock.advanceTimeBy(2_000)
            }
            mainClock.autoAdvance = true
            waitForIdle()
        }
        flies(SharedItemKey("a/Moon Garden", "a"), tapped = "Moon Garden")
        flies(SharedItemKey("b/Moon", "b"), tapped = "b Display")
        flies(SharedItemKey("a/Moon", "a"), tapped = "a Display")
    }

    @Test
    fun wideWindowHasLargerCovers() = runScreenTest {
        it.install("a")
        it.answer("a", "Moon", "Moon Garden")
        it.run { show("moon", DpSize(1000.dp, 800.dp)) }
        awaitText("Moon Garden").assertWidthIsEqualTo(128.dp)
    }

    @Test
    fun contentScrollsClearOfTheNavigationBar() = runScreenTest {
        it.install("a", "b", "c", "d")
        listOf("a", "b", "c").forEach { name -> it.answer(name, "Moon", "Moon $name") }
        it.answer("d")
        it.run { show("moon", navHostPadding = PaddingValues(bottom = 100.dp)) }
        awaitText("6 results from 3 sources")
        list.performScrollToNode(hasText("No matches on d Display"))
        list.performTouchInput { swipeUp() }

        assertTrue(awaitText("No matches on d Display").getUnclippedBoundsInRoot().bottom <= 700.dp)
    }
}
