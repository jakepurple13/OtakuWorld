package com.programmersbox.kmpuiviews.presentation.releasenotes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogPlatform
import com.programmersbox.kmpuiviews.releasenotes.ChangelogText
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChangelogRowTest {

    private val opened = mutableListOf<String>()
    private val uriHandler = object : UriHandler {
        override fun openUri(uri: String) {
            opened += uri
        }
    }

    private fun ComposeUiTest.setRowContent(content: @Composable () -> Unit) = setContent {
        CompositionLocalProvider(LocalUriHandler provides uriHandler, content = content)
    }

    private fun text(prs: List<Int>) = ChangelogText(text = "Something **changed**", nested = emptyList(), prs = prs)

    @Test
    fun boldAndCodeAreStyled() {
        val code = SpanStyle(fontFamily = FontFamily.Monospace)
        val result = changelogAnnotatedString("**A:** use `x`", code)
        assertEquals("A: use x", result.text)
        val bold = result.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
        assertEquals(0 to 2, bold.start to bold.end)
        val codeSpan = result.spanStyles.single { it.item == code }
        assertEquals("x", result.text.substring(codeSpan.start, codeSpan.end))
    }

    @Test
    fun onePrRowOpensPr() = runComposeUiTest {
        setRowContent { ChangelogRow(text = text(listOf(2740)), kind = ChangeKind.New, platform = ChangelogPlatform.All) }
        onNodeWithTag(CHANGELOG_ROW_TAG).performClick()
        assertEquals(listOf("https://github.com/jakepurple13/OtakuWorld/pull/2740"), opened)
    }

    @Test
    fun manyPrRowOpensSheet() = runComposeUiTest {
        setRowContent { ChangelogRow(text = text(listOf(2740, 2742)), kind = ChangeKind.Fixed, platform = ChangelogPlatform.All) }
        onNodeWithTag(CHANGELOG_ROW_TAG).performClick()
        waitForIdle()
        onNodeWithText("This change has 2 pull requests").assertIsDisplayed()
        onNodeWithText("Pull request #2742").performClick()
        waitForIdle()
        assertEquals(listOf("https://github.com/jakepurple13/OtakuWorld/pull/2742"), opened)
    }

    @Test
    fun noPrRowIsNotClickable() = runComposeUiTest {
        setRowContent { ChangelogRow(text = text(emptyList()), kind = ChangeKind.New, platform = ChangelogPlatform.All) }
        onNodeWithTag(CHANGELOG_ROW_TAG).assertHasNoClickAction()
    }

    @Test
    fun otherEntryHasNoKindTag() = runComposeUiTest {
        setRowContent { ChangelogRow(text = text(emptyList()), kind = ChangeKind.Other, platform = ChangelogPlatform.Android) }
        onNodeWithText("Android").assertIsDisplayed()
        listOf("New", "Improved", "Fixed", "Under the hood", "Removed", "Other").forEach {
            onNodeWithText(it).assertDoesNotExist()
        }
    }
}
