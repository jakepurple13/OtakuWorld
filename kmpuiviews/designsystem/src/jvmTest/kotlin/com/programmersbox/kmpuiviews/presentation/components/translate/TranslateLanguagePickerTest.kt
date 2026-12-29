package com.programmersbox.kmpuiviews.presentation.components.translate

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TranslateLanguagePickerTest {

    private val fromOptions = SemanticsMatcher("is a From option") {
        it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith(FROM_OPTION_TAG) == true
    }

    @Test
    fun `auto-detect is first and picks null`() = runComposeUiTest {
        val picks = mutableListOf<String?>()
        setContent {
            FromLanguageList(
                selected = "ja",
                enabled = true,
                sections = listOf(LanguageSection("Built in", listOf(LanguageRow("ja")))),
                onPick = { picks += it },
            )
        }
        val tags = onAllNodes(fromOptions).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }
        assertEquals(listOf(FROM_OPTION_TAG + AUTO_DETECT_KEY, FROM_OPTION_TAG + "ja"), tags)
        onNodeWithTag(FROM_OPTION_TAG + AUTO_DETECT_KEY).assertTextEquals("Auto-detect").performClick()
        assertEquals(listOf<String?>(null), picks)
    }

    @Test
    fun `sections without rows show no header`() = runComposeUiTest {
        setContent {
            FromLanguageList(
                selected = null,
                enabled = true,
                sections = listOf(
                    LanguageSection("Your readers", emptyList()),
                    LanguageSection("Built in", listOf(LanguageRow("ja", "A reader"))),
                ),
                onPick = {},
            )
        }
        onNodeWithText("Your readers").assertDoesNotExist()
        onNodeWithText("Built in").assertIsDisplayed()
        onNodeWithTag(FROM_OPTION_TAG + "ja").assertTextEquals("Japanese", "A reader")
    }

    @Test
    fun `without a target the From list is disabled and says so`() = runComposeUiTest {
        val picks = mutableListOf<String?>()
        setContent {
            FromLanguageList(
                selected = null,
                enabled = false,
                sections = listOf(LanguageSection(null, listOf(LanguageRow("ja")))),
                onPick = { picks += it },
            )
        }
        onNodeWithText("Set a target first").assertIsDisplayed()
        onNodeWithTag(FROM_OPTION_TAG + AUTO_DETECT_KEY).assertIsNotEnabled().performClick()
        onNodeWithTag(FROM_OPTION_TAG + "ja").assertIsNotEnabled().performClick()
        assertTrue(picks.isEmpty())
    }

    @Test
    fun `search matches native names and codes`() {
        assertTrue(ToRow.Language("ja") in toListRows("日本", emptyList()))
        assertTrue(ToRow.Language("ja") in toListRows("ja", emptyList()))
    }

    @Test
    fun `a language that must download says pack needed`() = runComposeUiTest {
        setContent {
            ToLanguageList(selected = null, recentTargets = { emptyList() }, packsNeeded = { setOf("af") }, onPick = {})
        }
        waitForIdle()
        onNodeWithTag(TO_OPTION_TAG + "af").assertTextContains("pack needed")
        onNodeWithTag(TO_OPTION_TAG + "sq").assertTextEquals("Albanian")
    }
}
