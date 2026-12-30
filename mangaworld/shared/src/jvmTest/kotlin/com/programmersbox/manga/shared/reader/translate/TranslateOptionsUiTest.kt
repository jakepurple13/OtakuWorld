package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.translate.AUTO_DETECT_KEY
import com.programmersbox.kmpuiviews.presentation.components.translate.FROM_LIST_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.FROM_OPTION_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TO_OPTION_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_BUTTON_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_FROM_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_LABEL
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_SEARCH_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_SWAP_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_TO_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.ToRow
import com.programmersbox.kmpuiviews.presentation.components.translate.TranslateAnchor
import com.programmersbox.kmpuiviews.presentation.components.translate.toListRows
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.reader.PageLanguages
import com.programmersbox.manga.pagetranslate.readers.FromRow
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
    fun fromList_groupsYourReaders_beforeBuiltIn_andLinksToSettings() = runComposeUiTest {
        val fake = FakeTranslation().apply {
            fromRows.value = listOf(FromRow("ja", null), FromRow("ko", "Korean reader"), FromRow("ru", "Cyrillic reader"))
            languages.value = PageLanguages("ko", "en", "en", null, true, titleSource = "ko")
        }
        var added = 0
        var dismissed = 0
        setContent { TranslateOptionsContent(fake, onAddReader = { added++ }, onDismiss = { dismissed++ }) }
        onNodeWithTag(TRANSLATE_FROM_TAG).performClick()
        waitForIdle()
        val order = onAllNodes(tagStartsWith(FROM_OPTION_TAG)).fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.TestTag].removePrefix(FROM_OPTION_TAG) }
        assertEquals(listOf(AUTO_DETECT_KEY, "ko", "ru", "ja"), order)
        onNodeWithText("Your readers").assertIsDisplayed()
        onNodeWithText("Built in").assertIsDisplayed()
        onNodeWithText("Korean reader · source language").assertIsDisplayed()
        onNodeWithText("Cyrillic reader").assertIsDisplayed()

        onNodeWithTag(FROM_LIST_TAG).performScrollToNode(hasTestTag(FROM_ADD_READER_TAG))
        onNodeWithTag(FROM_ADD_READER_TAG).assertTextEquals("Need another script? Add a reader in Settings").performClick()
        assertEquals(1, added)
        assertEquals(1, dismissed)
    }

    @Test
    fun swap_isEnabled_whenAUserReaderReadsTheTarget() = runComposeUiTest {
        val fake = FakeTranslation().apply {
            languages.value = PageLanguages("ja", "ko", "en", null, true)
            fromRows.value = fromRows.value + FromRow("ko", "Korean reader")
        }
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_SWAP_TAG).assertIsEnabled()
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

    @Test
    fun sfxSwitch_setsStyle() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent { TranslateOptionsContent(fake) }
        onNodeWithText("Text outside the bubbles").assertIsDisplayed()
        onNodeWithTag(TRANSLATE_SFX_TAG).performClick()
        assertEquals("style:0.9:false", fake.calls.last())
    }

    @Test
    fun sizeSlider_setsStyleOnlyOnRelease() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_SIZE_TAG).performSemanticsAction(SemanticsActions.SetProgress) { it(0.6f) }
        waitForIdle()
        assertEquals(listOf("style:0.6:true"), fake.calls.filter { it.startsWith("style") })
        onNodeWithText("60%").assertIsDisplayed()
    }

    @Test
    fun sizeSlider_doesNotSaveAnUnchangedSize() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_SIZE_TAG).performSemanticsAction(SemanticsActions.SetProgress) { it(0.9f) }
        waitForIdle()
        assertTrue(fake.calls.none { it.startsWith("style") })
    }

    @Test
    fun sizeLabel_showsPercent() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent { TranslateOptionsContent(fake) }
        onNodeWithText("90%").assertIsDisplayed()
        fake.style.value = LetterStyle(size = 0.7f)
        waitForIdle()
        onNodeWithText("70%").assertIsDisplayed()
    }

    @Test
    fun rememberSwitch_callsSetRemember() = runComposeUiTest {
        val fake = FakeTranslation()
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_REMEMBER_TAG).performClick()
        assertEquals("remember:false", fake.calls.last())
    }

    @Test
    fun retranslatePage_callsWithVisibleUrl_andSaysEditsAreLost() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p3").value = PageStage.NoText }
        setContent { TranslateOptionsContent(fake, visibleUrl = { "p3" }) }
        onNodeWithText("Reads this page again. Edits on it are lost.").assertIsDisplayed()
        onNodeWithTag(TRANSLATE_RETRANSLATE_PAGE_TAG).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        onNodeWithTag(TRANSLATE_RETRANSLATE_PAGE_TAG).performClick()
        assertEquals("retranslatePage:p3", fake.calls.last())
    }

    @Test
    fun retranslatePage_tap_dismissesThePopover() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p3").value = PageStage.SameLanguage }
        var dismissed = 0
        setContent { TranslateOptionsContent(fake, visibleUrl = { "p3" }, onDismiss = { dismissed++ }) }
        onNodeWithTag(TRANSLATE_RETRANSLATE_PAGE_TAG).performClick()
        assertEquals("retranslatePage:p3", fake.calls.last())
        assertEquals(1, dismissed)
    }

    @Test
    fun retranslatePage_disabledWhileTheVisiblePageRuns() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p3").value = PageStage.Finding }
        var dismissed = 0
        setContent { TranslateOptionsContent(fake, visibleUrl = { "p3" }, onDismiss = { dismissed++ }) }
        onNodeWithTag(TRANSLATE_RETRANSLATE_PAGE_TAG).assertIsNotEnabled()
        onNodeWithTag(TRANSLATE_RETRANSLATE_PAGE_TAG).performClick()
        assertTrue(fake.calls.none { it.startsWith("retranslatePage") })
        assertEquals(0, dismissed)

        fake.state("p3").value = PageStage.Failed("offline")
        waitForIdle()
        onNodeWithTag(TRANSLATE_RETRANSLATE_PAGE_TAG).assertIsEnabled()
    }

    @Test
    fun rememberSub_saysWhatItKeeps() = runComposeUiTest {
        val fake = FakeTranslation()
        fake.languages.value = PageLanguages("ja", "en", "en", null, true)
        setContent { TranslateOptionsContent(fake) }
        onNodeWithText("Keeps Japanese \u2192 English here").assertIsDisplayed()
    }

    @Test
    fun retranslateAndShowOriginal_disabledWhileOff() = runComposeUiTest {
        val fake = FakeTranslation(enabled = false).apply { state("p3").value = PageStage.NoText }
        setContent { TranslateOptionsContent(fake, visibleUrl = { "p3" }) }
        onNodeWithTag(TRANSLATE_RETRANSLATE_PAGE_TAG).assertIsNotEnabled()
        onNodeWithTag(TRANSLATE_SHOW_ORIGINAL_TAG).assertIsNotEnabled()
        fake.enabled.value = true
        waitForIdle()
        onNodeWithTag(TRANSLATE_RETRANSLATE_PAGE_TAG).assertIsEnabled()
        onNodeWithTag(TRANSLATE_SHOW_ORIGINAL_TAG).assertIsEnabled()
    }

    @Test
    fun showOriginalSwitch_followsState() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true)
        setContent { TranslateOptionsContent(fake) }
        onNodeWithTag(TRANSLATE_SHOW_ORIGINAL_TAG).assertIsOff()
        onNodeWithTag(TRANSLATE_SHOW_ORIGINAL_TAG).performClick()
        assertEquals("showOriginal:true", fake.calls.last())
        waitForIdle()
        onNodeWithTag(TRANSLATE_SHOW_ORIGINAL_TAG).assertIsOn()
    }
}
