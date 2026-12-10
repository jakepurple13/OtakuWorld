package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.manga.pagetranslate.reader.PageLanguages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TranslateOptionsUiTest {

    private fun tagStartsWith(prefix: String) = SemanticsMatcher("testTag starts with $prefix") {
        it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith(prefix) == true
    }

    @Test
    fun hold_opensThePopover_andTapStillToggles() = runComposeUiTest {
        val fake = FakeTranslation()
        var open by mutableStateOf(false)
        var taps = 0
        setContent {
            Box(Modifier.size(600.dp)) {
                TranslateAnchor(popover = { if (open) TranslateOptionsPopup(fake) { open = false } }) {
                    TranslateIconButton(on = false, onClick = { taps++ }, onHold = { open = true })
                }
            }
        }
        onNodeWithTag(TRANSLATE_BUTTON_TAG).performClick()
        assertEquals(1, taps)
        onNodeWithTag(TRANSLATE_OPTIONS_TAG).assertDoesNotExist()

        onNodeWithTag(TRANSLATE_BUTTON_TAG).performTouchInput { longClick() }
        waitForIdle()
        assertEquals(1, taps) // holding doesn't toggle
        onNodeWithTag(TRANSLATE_OPTIONS_TAG).assertIsDisplayed()
        // Translation was off and stays off.
        assertTrue(fake.calls.none { it == "toggle" })
    }

    @Test
    fun fromList_startsWithAutoDetect_andPickingSetsTheSource() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_FROM_TAG).performClick()
        waitForIdle()
        onAllNodes(tagStartsWith(FROM_OPTION_TAG)).onFirst().assert(hasTestTag(FROM_OPTION_TAG + AUTO_DETECT_KEY))
        onNodeWithTag(FROM_OPTION_TAG + "zh").performClick()
        assertEquals("setLanguages:zh:en:true", fake.calls.last())
        onNodeWithText("Chinese").assertIsDisplayed()
    }

    @Test
    fun swap_isDisabled_withNothingDetected() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_SWAP_TAG).assertIsNotEnabled()
    }

    @Test
    fun swap_withAutoDetect_usesTheDetectedLanguage() = runComposeUiTest {
        val fake = FakeTranslation().apply { languages.value = PageLanguages(null, "en", "en", "ja", true) }
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_SWAP_TAG).assertIsEnabled().performClick()
        assertEquals("setLanguages:en:ja:true", fake.calls.last())
    }

    @Test
    fun swap_explicitSource_swapsBoth() = runComposeUiTest {
        val fake = FakeTranslation().apply { languages.value = PageLanguages("ko", "es", "en", null, true) }
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_SWAP_TAG).performClick()
        assertEquals("setLanguages:es:ko:true", fake.calls.last())
    }

    @Test
    fun swap_isDisabled_whenNoBuiltInReaderReadsTheTarget() = runComposeUiTest {
        val fake = FakeTranslation().apply { languages.value = PageLanguages("ja", "ko", "en", null, true) }
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_SWAP_TAG).assertIsNotEnabled()
        fake.languages.value = PageLanguages("ja", "es-MX".lowercase(), "en", null, true)
        waitForIdle()
        onNodeWithTag(TRANSLATE_SWAP_TAG).assertIsEnabled()
    }

    @Test
    fun fromList_withoutATarget_isDisabled_andSaysSo() = runComposeUiTest {
        val fake = FakeTranslation().apply { languages.value = PageLanguages(null, null, null, null, true) }
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_FROM_TAG).performClick()
        waitForIdle()
        onNodeWithText("Set a target first").assertIsDisplayed()
        onNodeWithTag(FROM_OPTION_TAG + "zh").assertIsNotEnabled()
        onNodeWithTag(FROM_OPTION_TAG + "zh").performClick()
        assertTrue(fake.calls.none { it.startsWith("setLanguages") })
    }

    @Test
    fun toList_recentFirst_searchFilters_andMarksPacksNeeded() = runComposeUiTest {
        val fake = FakeTranslation().apply {
            recent = listOf("fr", "de")
            packs = setOf("es")
        }
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_TO_TAG).performClick()
        waitForIdle()
        onAllNodes(tagStartsWith(TO_OPTION_TAG)).onFirst().assert(hasTestTag(TO_OPTION_TAG + "fr"))

        onNodeWithTag(TRANSLATE_SEARCH_TAG).performTextInput("span")
        waitForIdle()
        onNodeWithTag(TO_OPTION_TAG + "es").assertIsDisplayed()
        onNodeWithTag(TO_OPTION_TAG + "fr").assertDoesNotExist()
        onNodeWithTag(TO_OPTION_TAG + "de").assertDoesNotExist()
        onNodeWithText("pack needed").assertIsDisplayed()

        onNodeWithTag(TO_OPTION_TAG + "es").performClick()
        assertEquals("setLanguages:null:es:true", fake.calls.last())
    }

    @Test
    fun rememberOff_picksForThisReaderOnly() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_REMEMBER_TAG).performClick()
        onNodeWithTag(TRANSLATE_TO_TAG).performClick()
        waitForIdle()
        onNodeWithTag(TRANSLATE_SEARCH_TAG).performTextInput("German")
        waitForIdle()
        onNodeWithTag(TO_OPTION_TAG + "de").performClick()
        assertEquals("setLanguages:null:de:false", fake.calls.last())
    }

    @Test
    fun buttonLabel_showsTheTitlesTarget_whenItIsNotTheGlobalOne() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent {
            TranslateIconButton(on = true, onClick = {}, label = translateTargetLabel(fake))
        }
        onNodeWithText(TRANSLATE_LABEL).assertIsDisplayed()
        fake.languages.value = PageLanguages(null, "es", "en", null, true)
        waitForIdle()
        onNodeWithText("ES").assertIsDisplayed()
        assertEquals(0, onAllNodesWithText(TRANSLATE_LABEL).fetchSemanticsNodes().size)
    }

    @Test
    fun toListRows_withoutRecent_hasNoHeaders() {
        val rows = toListRows("", emptyList())
        assertTrue(rows.all { it is ToRow.Language })
        assertEquals(listOf(ToRow.Header("Recent"), ToRow.Language("it", recent = true), ToRow.Header("All languages")), toListRows("", listOf("it")).take(3))
    }
}
