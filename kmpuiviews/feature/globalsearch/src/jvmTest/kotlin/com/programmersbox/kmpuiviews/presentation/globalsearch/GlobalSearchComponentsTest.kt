package com.programmersbox.kmpuiviews.presentation.globalsearch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.domain.SearchLanguageGroup
import com.programmersbox.kmpuiviews.domain.SearchLanguagesState
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.CoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalSharedElementScope
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuImageElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.rememberCoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.sharedItemKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalTestApi::class)
class GlobalSearchComponentsTest {

    private fun source(name: String, outcome: SourceOutcome = SourceOutcome.Searching) = SourceSearch(
        KmpSourceInformation(apiService = FakeApiService(name), name = name, icon = null, packageName = "pkg.$name"),
        outcome,
    )

    private class LanguageApi(override val language: String) : KmpApiService by FakeApiService("Multi $language") {
        override val displayName = "Multi ($language)"
    }

    /** One language of an extension; every language has the same title. */
    private fun multi(language: String, outcome: SourceOutcome) = SourceSearch(
        KmpSourceInformation(apiService = LanguageApi(language), name = "Multi", icon = null, packageName = "pkg.multi"),
        outcome,
    )

    private fun sources(count: Int, outcome: SourceOutcome) = List(count) { source("s${it + 1}", outcome) }

    private fun item(source: String, title: String) =
        KmpItemModel(title = title, description = "", url = "$source/$title", imageUrl = "", source = FakeApiService(source))

    private fun found(source: String, count: Int) =
        source(source, SourceOutcome.Found(List(count) { item(source, "Title $it") }))

    private fun results(sources: List<SourceSearch>, finished: Boolean) = GlobalSearchUiState.Results(
        query = "moon",
        sources = sources,
        card = null,
        rows = emptyList(),
        resultCount = sources.sumOf { (it.outcome as? SourceOutcome.Found)?.items?.size ?: 0 },
        finished = finished,
    )

    private fun card(copies: Int, title: String = "Moonlit Courier") =
        BestMatch(normalizeTitle(title), title, List(copies) { item("s${it + 1}", title) })

    private fun languages(vararg names: String, groups: Boolean = true) = SearchLanguagesState(
        sources = emptyList(),
        groups = if (groups) listOf(SearchLanguageGroup("pkg", "Multi", names.toList())) else emptyList(),
        defaults = names.toSet(),
        overrides = emptyMap(),
    )

    private fun ComposeUiTest.show(
        fontScale: Float = 1f,
        bitmaps: SharedCoverBitmaps = SharedCoverBitmaps(),
        content: @Composable () -> Unit,
    ) = setContent {
        KoinIsolatedContext(remember { koinApplication { modules(module { single { bitmaps } }) } }) {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
            ) {
                MaterialTheme {
                    Column(Modifier.requiredWidth(360.dp).verticalScroll(rememberScrollState())) { content() }
                }
            }
        }
    }

    @Composable
    private fun CardContent(card: BestMatch, coverHandoff: CoverHandoff = rememberCoverHandoff(card.copies[0].sharedItemKey())) =
        BestMatchContent(card, emptySet(), { SourceLabel(it.source.serviceName) }, {}, {}, 122.dp, coverHandoff)

    private fun ComposeUiTest.showCard(
        card: BestMatch,
        favorites: Set<String> = emptySet(),
        onLongPress: (KmpItemModel) -> Unit = {},
        onOpen: (KmpItemModel) -> Unit = {},
    ) = show { BestMatchCard(card, favorites, { SourceLabel(it.source.serviceName) }, onOpen, onLongPress) }

    // Status bar

    @Test
    fun statusTextWhileSearchingAndWhenFinished() = runComposeUiTest {
        var state by mutableStateOf(
            results(listOf(found("a", 3), source("b", SourceOutcome.NoMatches), source("c")), finished = false)
        )
        show { SearchStatusBar(state, null, expanded = false, onToggle = {}, onLanguages = {}) }
        onNodeWithText("Searching, 2 of 3 sources").assertIsDisplayed()

        state = results(listOf(found("a", 3), found("b", 28), source("c", SourceOutcome.Failed)), finished = true)
        onNodeWithText("31 results from 2 sources").assertIsDisplayed()

        state = results(listOf(found("a", 1), source("b", SourceOutcome.NoMatches)), finished = true)
        onNodeWithText("1 result from 1 source").assertIsDisplayed()
    }

    @Test
    fun statusBeforeSourcesAreLoadedNamesNoCount() = runComposeUiTest {
        show { SearchStatusBar(results(emptyList(), finished = false), null, expanded = false, onToggle = {}, onLanguages = {}) }
        onNodeWithText("Searching…").assertIsDisplayed()
    }

    @Test
    fun statusTapToggles() = runComposeUiTest {
        var toggles = 0
        show { SearchStatusBar(results(listOf(found("a", 3)), true), null, expanded = false, onToggle = { toggles++ }, onLanguages = {}) }
        onNodeWithText("3 results from 1 source").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, toggles)
    }

    @Test
    fun barDescribesEveryOutcome() = runComposeUiTest {
        val mixed = listOf(found("a", 3), found("b", 1), source("c", SourceOutcome.NoMatches), source("d", SourceOutcome.Failed), source("e"))
        show { SearchStatusBar(results(mixed, false), null, expanded = false, onToggle = {}, onLanguages = {}) }
        onNodeWithContentDescription("2 with results, 1 with no matches, 1 failed, 1 searching").assertExists()
    }

    @Test
    fun moreThanTwentySourcesDrawOneBar() = runComposeUiTest {
        var count by mutableStateOf(20)
        show { SearchStatusBar(results(sources(count, SourceOutcome.NoMatches), true), null, expanded = false, onToggle = {}, onLanguages = {}) }
        onNodeWithTag("gs_segments", useUnmergedTree = true).assertExists()
        onNodeWithTag("gs_bar", useUnmergedTree = true).assertDoesNotExist()

        count = 21
        onNodeWithTag("gs_bar", useUnmergedTree = true).assertExists()
        onNodeWithTag("gs_segments", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun languageChipNeedsGroups() = runComposeUiTest {
        var shown by mutableStateOf(languages("ja", "en"))
        var opened = 0
        show { SearchStatusBar(results(listOf(found("a", 3)), true), shown, expanded = false, onToggle = {}, onLanguages = { opened++ }) }
        onNodeWithText("en, ja").performClick()
        assertEquals(1, opened)

        shown = languages("ja", "en", groups = false)
        onNodeWithText("en, ja").assertDoesNotExist()
    }

    // Source list

    @Test
    fun sourceListShowsOutcomesAndRetriesOne() = runComposeUiTest {
        val retried = mutableListOf<Set<String>>()
        show {
            SourceOutcomeList(
                listOf(found("a", 5), source("b", SourceOutcome.NoMatches), source("c", SourceOutcome.Failed), source("d")),
                onRetry = { retried += it },
            )
        }
        onNodeWithText("a Display", substring = true).assertExists()
        onNodeWithText("5 results", substring = true).assertExists()
        onNodeWithText("No matches", substring = true).assertExists()
        onNodeWithText("Searching…", substring = true).assertExists()
        onNodeWithText("Failed, retry").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(setOf("pkg.c/c")), retried)
    }

    // Best match card

    @Test
    fun cardShowsThreeSourcesThenAll() = runComposeUiTest {
        showCard(card(7))
        onNodeWithText("Best match").assertExists()
        onNodeWithText("On 7 sources").assertExists()
        (1..3).forEach { onNodeWithText("s$it").assertExists() }
        onNodeWithText("s4").assertDoesNotExist()

        onNodeWithText("4 more").performClick()
        (1..7).forEach { onNodeWithText("s$it").assertExists() }
        onNodeWithText("4 more").assertDoesNotExist()

        onNodeWithText("Show less").performClick()
        onNodeWithText("s4").assertDoesNotExist()
        onNodeWithText("4 more").assertExists()
    }

    @Test
    fun threeSourcesNeedNoMoreButton() = runComposeUiTest {
        showCard(card(3))
        onNodeWithText("more", substring = true).assertDoesNotExist()
        onNodeWithText("Show less").assertDoesNotExist()
    }

    @Test
    fun firstButtonAndCoverOpenTheFirstCopy() = runComposeUiTest {
        val opened = mutableListOf<KmpItemModel>()
        val held = mutableListOf<KmpItemModel>()
        val card = card(3)
        showCard(card, onLongPress = { held += it }) { opened += it }

        onNodeWithText("s1").performClick()
        waitForIdle()
        onNodeWithContentDescription("Moonlit Courier").performClick()
        waitForIdle()
        assertEquals(listOf(card.copies[0], card.copies[0]), opened)

        onNodeWithText("s3").performClick()
        waitForIdle()
        assertEquals(card.copies[2], opened.last())

        // The cover still opens the first copy after another source was opened
        onNodeWithContentDescription("Moonlit Courier").performClick()
        waitForIdle()
        assertEquals(card.copies[0], opened.last())

        onNodeWithContentDescription("Moonlit Courier").performTouchInput { longClick() }
        waitForIdle()
        assertEquals(listOf(card.copies[0]), held)
        assertEquals(4, opened.size)
    }

    @Test
    fun onlyTheFavoriteButtonHasTheHeart() = runComposeUiTest {
        val card = card(3)
        var favorites by mutableStateOf(setOf(card.copies[0].url))
        show { BestMatchCard(card, favorites, { SourceLabel(it.source.serviceName) }, {}, {}) }
        onNode(hasText("s1") and hasContentDescription("In your favorites")).assertExists()
        assertEquals(1, onAllNodesWithContentDescription("In your favorites").fetchSemanticsNodes().size)

        favorites = setOf(card.copies[1].url)
        onNode(hasText("s2") and hasContentDescription("In your favorites")).assertExists()
        assertEquals(1, onAllNodesWithContentDescription("In your favorites").fetchSemanticsNodes().size)
    }

    @Test
    fun aNewTitleStartsCollapsed() = runComposeUiTest {
        var card by mutableStateOf(card(5))
        show { BestMatchCard(card, emptySet(), { SourceLabel(it.source.serviceName) }, {}, {}) }
        onNodeWithText("2 more").performClick()
        onNodeWithText("Show less").assertExists()

        // Another source answering keeps the list open
        card = card(6)
        onNodeWithText("s6").assertExists()

        card = card(5, title = "Moonrise Academy")
        onNodeWithText("Moonlit Courier").assertDoesNotExist()
        onNodeWithText("2 more").assertExists()
        onNodeWithText("Show less").assertDoesNotExist()
    }

    @Test
    fun openListSurvivesAVisitToDetails() = runComposeUiTest {
        var onSearch by mutableStateOf(true)
        show {
            val saved = rememberSaveableStateHolder()
            if (onSearch) {
                saved.SaveableStateProvider("search") { BestMatchCard(card(5), emptySet(), { SourceLabel(it.source.serviceName) }, {}, {}) }
            }
        }
        onNodeWithText("2 more").performClick()
        onNodeWithText("s5").performClick()
        onSearch = false
        onNodeWithText("s5").assertDoesNotExist()
        onSearch = true
        onNodeWithText("s5").assertExists()
        onNodeWithText("Show less").assertExists()
    }

    @Test
    fun aNewTitleStartsCollapsedAfterTheCardWasAway() = runComposeUiTest {
        var shown by mutableStateOf(true)
        var card by mutableStateOf(card(5))
        show {
            val saved = rememberSaveableStateHolder()
            if (shown) {
                saved.SaveableStateProvider("card") { CardContent(card) }
            }
        }
        onNodeWithText("2 more").performClick()
        onNodeWithText("Show less").assertExists()

        shown = false
        waitForIdle()
        card = card(5, title = "Moonrise Academy")
        shown = true
        onNodeWithText("Moonrise Academy").assertExists()
        onNodeWithText("2 more").assertExists()
        onNodeWithText("Show less").assertDoesNotExist()
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun coverTakesTheSharedElementOfTheCopyLastOpened() = runComposeUiTest {
        val full = card(3)
        var card by mutableStateOf(full)
        val matched = mutableMapOf<Int, () -> Boolean>()
        show {
            SharedTransitionLayout {
                AnimatedVisibility(true) {
                    CompositionLocalProvider(
                        LocalSharedElementScope provides this@SharedTransitionLayout,
                        LocalNavigationAnimatedScope provides this,
                    ) {
                        Column {
                            BestMatchCard(card, emptySet(), { SourceLabel(it.source.serviceName) }, {}, {})
                            // Stand in for each copy's Details cover
                            full.copies.forEachIndexed { index, copy ->
                                val state = rememberSharedContentState(OtakuImageElement(copy.sharedItemKey()))
                                matched[index] = { state.isMatchFound }
                                Box(Modifier.sharedElementWithCallerManagedVisibility(state, visible = false).size(10.dp))
                            }
                        }
                    }
                }
            }
        }
        fun matches() = runOnIdle { matched.filterValues { it() }.keys }
        assertEquals(setOf(0), matches())

        onNodeWithText("s3").performClick()
        assertEquals(setOf(2), matches())

        // The opened copy is gone, as after a retry that no longer finds it
        card = full.copy(copies = full.copies.take(2))
        assertEquals(setOf(0), matches())
    }

    @Test
    fun onlyTheFirstCopyHandsItsCoverOver() = runComposeUiTest {
        val card = card(2)
        val first = card.copies[0].sharedItemKey()
        val bitmaps = SharedCoverBitmaps()
        show(bitmaps = bitmaps) {
            val handoff = rememberCoverHandoff(first)
            // The image loader does not report its bitmap on desktop
            handoff.onImageSet(ImageBitmap(1, 1))
            CardContent(card, handoff)
        }
        onNodeWithText("s2").performClick()
        waitForIdle()
        assertNull(bitmaps.take(first))

        onNodeWithText("s1").performClick()
        waitForIdle()
        assertNotNull(bitmaps.take(first))
    }

    @Test
    fun longTitleAtDoubleFontSizeKeepsButtons() = runComposeUiTest {
        val title = "The very long moon story ".repeat(5).take(120)
        val card = card(4, title)
        val opened = mutableListOf<KmpItemModel>()
        show(fontScale = 2f) { BestMatchCard(card, emptySet(), { SourceLabel(it.source.serviceName) }, { opened += it }, {}) }

        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(title).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        assertEquals(3, layouts.single().lineCount)
        assertTrue(layouts.single().hasVisualOverflow)

        onNodeWithText("s1").assertIsDisplayed().assertTouchHeightIsEqualTo(48.dp).performClick()
        waitForIdle()
        assertEquals(listOf(card.copies[0]), opened)
    }

    // Source row

    @Test
    fun rowOpensCoversAndSeeAll() = runComposeUiTest {
        val opened = mutableListOf<KmpItemModel>()
        val held = mutableListOf<KmpItemModel>()
        var seeAll = 0
        val covers = listOf(item("a", "Moon Garden"), item("a", "Moonless"))
        show {
            SourceRow(
                row = ResultRow(source("a"), covers, total = 3),
                favoriteUrls = setOf(covers[1].url),
                onSeeAll = { seeAll++ },
                onOpen = { opened += it },
                onLongPress = { held += it },
            )
        }
        onNode(hasText("a Display") and hasText("3") and hasClickAction()).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, seeAll)

        onNodeWithText("Moon Garden").performClick()
        assertEquals(listOf(covers[0]), opened)
        onNodeWithText("Moonless").performTouchInput { longClick() }
        assertEquals(listOf(covers[1]), held)
        onNode(hasText("Moonless") and hasContentDescription("In your favorites")).assertExists()
        assertEquals(1, onAllNodesWithContentDescription("In your favorites").fetchSemanticsNodes().size)
    }

    @Test
    fun rowSurvivesTheSameResultTwice() = runComposeUiTest {
        val twice = item("a", "Moonless")
        show { SourceRow(ResultRow(source("a"), listOf(twice, twice), total = 2), emptySet(), {}, {}, {}) }
        assertEquals(1, onAllNodesWithText("Moonless").fetchSemanticsNodes().size)
    }

    // Placeholders and notes

    @Test
    fun rowPlaceholderNamesTheSource() = runComposeUiTest {
        show {
            BestMatchPlaceholder()
            SourceRowPlaceholder(source("a"))
            SourceRowPlaceholder(null)
        }
        onNodeWithText("a Display").assertExists()
    }

    @Test
    fun upToThreeFailuresGetTheirOwnNote() = runComposeUiTest {
        val retried = mutableListOf<Set<String>>()
        show { FailedNote(sources(3, SourceOutcome.Failed), emptyList(), onRetry = { retried += it }) }
        (1..3).forEach { onNodeWithText("s$it Display didn't respond").assertExists() }
        assertEquals(3, onAllNodesWithText("Retry").fetchSemanticsNodes().size)
        onNodeWithContentDescription("Retry s2 Display").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(setOf("pkg.s2/s2")), retried)
    }

    @Test
    fun moreFailuresShareOneNote() = runComposeUiTest {
        val retried = mutableListOf<Set<String>>()
        show { FailedNote(sources(4, SourceOutcome.Failed), emptyList(), onRetry = { retried += it }) }
        onNodeWithText("4 sources didn't respond").assertExists()
        onNodeWithText("Retry").assertDoesNotExist()
        onNodeWithText("Retry all").performClick()
        assertEquals(listOf((1..4).map { "pkg.s$it/s$it" }.toSet()), retried)
    }

    @Test
    fun noMatchesNoteNamesEightSources() = runComposeUiTest {
        var count by mutableStateOf(8)
        show { NoMatchesNote(sources(count, SourceOutcome.NoMatches), emptyList()) }
        val eight = (1..8).joinToString { "s$it Display" }
        onNodeWithText("No matches on $eight").assertExists()
        count = 9
        onNodeWithText("No matches on $eight and 1 more").assertExists()
    }

    @Test
    fun sourcesWithTheSameNameAreToldApartByLanguage() = runComposeUiTest {
        val failed = multi("en", SourceOutcome.Failed)
        val empty = listOf(multi("es", SourceOutcome.NoMatches), source("a", SourceOutcome.NoMatches))
        val searched = empty + failed
        show {
            SourceOutcomeList(searched, onRetry = {})
            FailedNote(listOf(failed), searched, onRetry = {})
            NoMatchesNote(empty, searched)
        }
        // Heard on the button, with what happened
        onNodeWithContentDescription("Multi (en) failed, retry").assertExists()
        onNodeWithText("Multi (en) didn't respond").assertExists()
        onNodeWithContentDescription("Retry Multi (en)").assertExists()
        onNodeWithText("No matches on Multi (es), a Display").assertExists()

        assertEquals(SourceLabel("Multi"), failed.label(listOf(failed)))
    }

    @Test
    fun cardButtonKeepsTheLanguageOfALongName() = runComposeUiTest {
        val name = "A source with a name much too long for the card"
        show { BestMatchCard(card(1), emptySet(), { SourceLabel(name, "pt-BR") }, {}, {}) }
        val column = onNodeWithText("Best match").getBoundsInRoot()
        val button = onNodeWithText(name).getBoundsInRoot()
        val language = onNodeWithText("(pt-BR)", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText("(pt-BR)", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        val whole = layouts.single()
        assertTrue(whole.size.width >= whole.multiParagraph.maxIntrinsicWidth)
        assertTrue(language.left > column.left && language.right < button.right)
    }

    // Start

    private fun ComposeUiTest.showStart(
        typed: String,
        recent: List<String>,
        languages: SearchLanguagesState? = null,
        onSearch: (String) -> Unit = {},
        onDelete: (HistoryItem) -> Unit = {},
        onLanguages: () -> Unit = {},
        width: Int = 360,
    ) = setContent {
        MaterialTheme {
            LazyColumn(Modifier.requiredWidth(width.dp).testTag("list")) {
                startItems(
                    typed = typed,
                    recent = recent.mapIndexed { index, text -> HistoryItem(time = index.toLong(), searchText = text) },
                    languages = languages,
                    onSearch = onSearch,
                    onDelete = onDelete,
                    onLanguages = onLanguages,
                )
            }
        }
    }

    @Test
    fun typingHighlightsAndNarrowsRecentSearches() = runComposeUiTest {
        val searched = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        showStart("ar ", listOf("Harbor", "moon", "garden"), onSearch = { searched += it }, onDelete = { deleted += it.searchText })

        onNodeWithText("moon").assertDoesNotExist()
        val text = onNodeWithText("Harbor", useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsProperties.Text].single()
        val match = text.spanStyles.single()
        assertEquals("ar", text.text.substring(match.start, match.end))
        assertEquals(FontWeight.Bold, match.item.fontWeight)

        onNodeWithText("Search for “ar”").performClick()
        onNodeWithText("garden").performClick()
        assertEquals(listOf("ar", "garden"), searched)

        onNodeWithContentDescription("Remove Harbor").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(listOf("Harbor"), deleted)
        assertEquals(2, searched.size)
    }

    @Test
    fun typedWildcardsMatchOnlyThemselves() = runComposeUiTest {
        var typed by mutableStateOf("%")
        setContent {
            MaterialTheme {
                LazyColumn {
                    val recent = listOf("moon", "100% wolf", "a_b").map { HistoryItem(time = 0, searchText = it) }
                    startItems(typed, recent, languages = null, onSearch = {}, onDelete = {}, onLanguages = {})
                }
            }
        }
        onNodeWithText("100% wolf").assertExists()
        onAllNodesWithTag("gs_recent").assertCountEquals(1)

        typed = "_"
        onNodeWithText("a_b").assertExists()
        waitForIdle()
        onAllNodesWithTag("gs_recent").assertCountEquals(1)
    }

    @Test
    fun emptyStartShowsTheHint() = runComposeUiTest {
        var opened = 0
        showStart("", emptyList(), languages("en"), onLanguages = { opened++ })
        onNodeWithText("Search every source at once").assertExists()
        onNodeWithText("Recent searches").assertDoesNotExist()
        onNodeWithText("Search for", substring = true).assertDoesNotExist()
        onNodeWithText("en").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun startListIsAtMost640Wide() = runComposeUiTest {
        showStart("", listOf("moon"), width = 1000)
        val list = onNodeWithTag("list").getBoundsInRoot()
        val row = onNodeWithTag("gs_recent").getBoundsInRoot()
        // 640 less 12 on each side
        assertEquals(616.dp, row.width)
        assertEquals((list.left + list.right) / 2, (row.left + row.right) / 2)
    }

    // Messages

    @Test
    fun offlineCanBeTriedNow() = runComposeUiTest {
        var tries = 0
        show { OfflineMessage(onTryNow = { tries++ }) }
        onNodeWithText("You're offline").assertExists()
        onNodeWithText("Your search runs when the connection is back.").assertExists()
        onNodeWithText("Try now").performClick()
        assertEquals(1, tries)
    }

    @Test
    fun allFailedRetriesAll() = runComposeUiTest {
        var retries = 0
        show { AllFailedMessage(10, onRetryAll = { retries++ }) }
        onNodeWithText("No source responded").assertExists()
        onNodeWithText("All 10 sources failed.", substring = true).assertExists()
        onNodeWithText("Retry all").performClick()
        assertEquals(1, retries)
    }

    @Test
    fun noMatchesOffersRetryAndLanguages() = runComposeUiTest {
        var retries = 0
        var opened = 0
        var state by mutableStateOf(
            GlobalSearchUiState.NoMatches("zeppelin", 9, sources(1, SourceOutcome.Failed))
        )
        var shown by mutableStateOf(languages("en"))
        show { NoMatchesMessage(state, shown, onRetry = { retries++ }, onLanguages = { opened++ }) }
        onNodeWithText("No matches for “zeppelin”").assertExists()
        onNodeWithText("9 sources answered. s1 Display didn't respond.").assertExists()
        onNodeWithText("Retry s1 Display").performClick()
        onNodeWithText("Change languages").performClick()
        assertEquals(1, retries)
        assertEquals(1, opened)

        state = state.copy(failed = sources(2, SourceOutcome.Failed))
        onNodeWithText("9 sources answered. 2 sources didn't respond.").assertExists()
        onNodeWithText("Retry failed").assertExists()

        shown = languages("en", groups = false)
        onNodeWithText("Change languages").assertDoesNotExist()
    }

    @Test
    fun noLanguageChosenDropsTheAnsweredSentence() = runComposeUiTest {
        show {
            NoMatchesMessage(GlobalSearchUiState.NoMatches("moon", 0, emptyList()), languages("en"), onRetry = {}, onLanguages = {})
        }
        onNodeWithText("answered", substring = true).assertDoesNotExist()
        onNodeWithText("Retry", substring = true).assertDoesNotExist()
        onNodeWithText("Change languages").assertExists()
    }
}
