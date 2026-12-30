package com.programmersbox.manga.shared.translate

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.programmersbox.kmpuiviews.presentation.components.translate.AUTO_DETECT_KEY
import com.programmersbox.kmpuiviews.presentation.components.translate.FROM_OPTION_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TO_OPTION_TAG
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChapterTranslatePromptUiTest {

    private fun group(vararg n: Int, title: String = "M") =
        ChapterGroup(n.map(::chapter), title, "https://${title.lowercase()}")

    private fun prompt(
        groups: List<ChapterGroup> = listOf(group(1)),
        pair: ChapterPair? = autoEn,
        downloaded: Boolean = false,
        checking: Boolean = false,
    ) = ChapterPrompt(groups, pair, "en", emptyList(), true, downloaded, 0, checking)

    @Test
    fun title_countsAllGroups() = runComposeUiTest {
        setContent {
            ChapterTranslatePrompt(
                prompt(listOf(group(1, 2), group(3, title = "N"))), emptyMap(), null, false,
                {}, {}, {}, {}, {}, { _, _ -> },
            )
        }
        onNodeWithText("Translate 3 chapters").assertIsDisplayed()
    }

    @Test
    fun from_autoDetect_to_default() = runComposeUiTest {
        setContent { ChapterTranslatePrompt(prompt(), emptyMap(), null, false, {}, {}, {}, {}, {}, { _, _ -> }) }
        onNodeWithTag(CHAPTER_PROMPT_FROM_TAG).assertTextContains("Auto-detect")
        onNodeWithTag(CHAPTER_PROMPT_TO_TAG).assertTextContains("English")
        onNodeWithText("To is your default (Settings › Translation)").assertIsDisplayed()
    }

    @Test
    fun pickTo_callsOnLanguages_andCaptionChanges() = runComposeUiTest {
        var current by mutableStateOf(autoEn)
        val picks = mutableListOf<Pair<String?, String>>()
        setContent {
            ChapterTranslatePrompt(
                prompt(pair = current), emptyMap(), null, false, {}, {}, {}, {}, {},
                { s, t ->
                    picks += s to t
                    current = ChapterPair(s, t, LetterStyle())
                },
            )
        }
        onNodeWithTag(CHAPTER_PROMPT_TO_TAG).performClick()
        onNodeWithTag(CHAPTER_PROMPT_TO_LIST_TAG).performScrollToNode(hasTestTag(TO_OPTION_TAG + "es"))
        onNodeWithTag(TO_OPTION_TAG + "es").performClick()
        waitForIdle()
        assertEquals(listOf<Pair<String?, String>>(null to "es"), picks)
        onNodeWithText("Just this time · your default stays English").assertIsDisplayed()
    }

    @Test
    fun downloaded_showsDownloadedLine() = runComposeUiTest {
        setContent {
            ChapterTranslatePrompt(prompt(downloaded = true), emptyMap(), null, false, {}, {}, {}, {}, {}, { _, _ -> })
        }
        onNodeWithText("Translates the downloaded pages.").assertIsDisplayed()
    }

    @Test
    fun mixedTitles_fromItemLabel() = runComposeUiTest {
        setContent {
            ChapterTranslatePrompt(
                prompt(listOf(group(1), group(2, title = "N"))), emptyMap(), null, false,
                {}, {}, {}, {}, {}, { _, _ -> },
            )
        }
        onNodeWithTag(CHAPTER_PROMPT_FROM_TAG).performClick()
        onNodeWithText("Auto-detect (each chapter)").assertIsDisplayed()
        onNodeWithTag(FROM_OPTION_TAG + AUTO_DETECT_KEY).assertIsDisplayed()
    }

    @Test
    fun zeroChapters_titleSaysAlreadyTranslated_pairStillUsable() = runComposeUiTest {
        val picks = mutableListOf<Pair<String?, String>>()
        setContent {
            ChapterTranslatePrompt(
                prompt(groups = emptyList()), emptyMap(), null, false, {}, {}, {}, {}, {},
                { s, t -> picks += s to t },
            )
        }
        onNodeWithText("Already translated").assertIsDisplayed()
        onNodeWithText("Translate 0 chapters").assertDoesNotExist()
        onNodeWithTag(CHAPTER_PROMPT_TO_TAG).performClick()
        onNodeWithTag(CHAPTER_PROMPT_TO_LIST_TAG).performScrollToNode(hasTestTag(TO_OPTION_TAG + "es"))
        onNodeWithTag(TO_OPTION_TAG + "es").performClick()
        assertEquals(listOf<Pair<String?, String>>(null to "es"), picks)
    }

    @Test
    fun checking_showsProgress() = runComposeUiTest {
        setContent { ChapterTranslatePrompt(prompt(checking = true), emptyMap(), null, false, {}, {}, {}, {}, {}, { _, _ -> }) }
        onNodeWithTag(CHAPTER_PROMPT_CHECKING_TAG).assertIsDisplayed()
    }
}
