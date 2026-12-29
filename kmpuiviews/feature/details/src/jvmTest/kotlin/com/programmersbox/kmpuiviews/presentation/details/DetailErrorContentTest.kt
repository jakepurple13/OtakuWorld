package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.testing.FakeApiService
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DetailErrorContentTest {

    private val service = FakeApiService("A")
    private val moon = KmpItemModel(title = "Moon", description = "", url = "A/Moon", imageUrl = "", source = service)

    private var findElsewhere = 0
    private var retries = 0
    private val opened = mutableListOf<KmpItemModel>()

    private val rows = listOf(
        OtherSourceRow("A", "Source A", OtherSourceStatus.Found, listOf(moon)),
        OtherSourceRow("B", "Source B", OtherSourceStatus.NoMatch),
        OtherSourceRow("C", "Source C", OtherSourceStatus.Searching),
    )

    @androidx.compose.runtime.Composable
    private fun Content(
        otherSources: List<OtherSourceRow>?,
        sourceName: String = "Failing",
        message: String? = "Boom",
        promoteFindElsewhere: Boolean = false,
    ) = DetailErrorContent(
        sourceName = sourceName,
        message = message,
        isRefreshing = false,
        otherSources = otherSources,
        promoteFindElsewhere = promoteFindElsewhere,
        onRetry = { retries++ },
        onFindElsewhere = { findElsewhere++ },
        onOpen = { opened += it },
    )

    @Test
    fun layoutDShowsFindElsewhere() = runComposeUiTest {
        setContent { Content(otherSources = null) }
        onNodeWithText("Find elsewhere").performClick()
        assertEquals(1, findElsewhere)
    }

    @Test
    fun promotedLayoutDKeepsBothActions() = runComposeUiTest {
        setContent { Content(otherSources = null, promoteFindElsewhere = true) }
        onNodeWithText("Find elsewhere").performClick()
        onNodeWithText("Retry").performClick()
        assertEquals(1, findElsewhere)
        assertEquals(1, retries)
    }

    @Test
    fun layoutCShowsRowsAndOpensMatch() = runComposeUiTest {
        setContent { Content(otherSources = rows) }
        onNodeWithText("Found on other sources").assertExists()
        onNodeWithText("1 result").assertExists()
        onNodeWithText("No match").assertExists()
        onNodeWithText("Searching…").assertExists()
        onNodeWithText("Moon").performClick()
        assertEquals(listOf(moon), opened)
    }

    // Two imported scripts can have the same name
    @Test
    fun sourcesWithOneNameBothShow() = runComposeUiTest {
        val star = moon.copy(title = "Star", url = "A/Star")
        setContent { Content(otherSources = listOf(rows[0], rows[0].copy(items = listOf(star)))) }
        onNodeWithText("Moon").assertExists()
        onNodeWithText("Star").performClick()
        assertEquals(listOf(star), opened)
    }

    @Test
    fun seeAllCallsFindElsewhere() = runComposeUiTest {
        setContent { Content(otherSources = rows) }
        onNodeWithText("See all").performClick()
        assertEquals(1, findElsewhere)
    }

    @Test
    fun headlineUsesSourceName() = runComposeUiTest {
        setContent { Content(otherSources = null, sourceName = "MangaDex", message = null) }
        onNodeWithText("Couldn't load from MangaDex").assertExists()
        onNodeWithText("Unknown error").assertExists()
    }
}
