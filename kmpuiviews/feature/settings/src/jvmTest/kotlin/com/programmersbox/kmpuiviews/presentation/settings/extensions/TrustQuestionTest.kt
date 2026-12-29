package com.programmersbox.kmpuiviews.presentation.settings.extensions

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpTrustQuestion
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpuiviews.IconLoader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalTestApi::class)
class TrustQuestionTest {
    private var trusts = 0
    private var error = Color.Unspecified

    private class Untrusted(
        override val reason: String = "Untrusted repo",
        override val canTrust: Boolean = true,
        override val trustQuestion: KmpTrustQuestion? = null,
        override val isChecking: Boolean = false,
    ) : KmpUntrustedApiService {
        override val baseUrl = ""
        override val serviceName = "untrusted"
        override suspend fun trust() = Unit
    }

    private var service by mutableStateOf(Untrusted())

    private fun ComposeUiTest.show(untrusted: Untrusted) {
        service = untrusted
        setContent {
            MaterialTheme {
                error = MaterialTheme.colorScheme.error
                InstalledRow(
                    item = InstalledItem(KmpSourceInformation(service, "Lantern", null, "pkg"), "1.0", null, null),
                    isCurrent = false,
                    iconLoader = IconLoader(),
                    onClick = {},
                    onTrust = { trusts++ },
                    onUpdate = {},
                    onContinue = {},
                    onAllowed = {},
                    onSettings = null,
                    onSetCurrent = {},
                    onUninstall = {},
                    count = 1,
                    index = 0,
                )
            }
        }
    }

    private fun ComposeUiTest.inDialog(text: String) = onNode(hasText(text) and hasAnyAncestor(isDialog()))

    private fun ComposeUiTest.colorOf(text: String): Color {
        val results = mutableListOf<TextLayoutResult>()
        onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single().layoutInput.style.color
    }

    @Test
    fun `without a question one tap trusts`() = runComposeUiTest {
        show(Untrusted())
        onNodeWithText("Trust").performClick()
        onNode(isDialog()).assertDoesNotExist()
        assertEquals(1, trusts)
    }

    @Test
    fun `a question comes first and Cancel does nothing`() = runComposeUiTest {
        show(Untrusted(trustQuestion = KmpTrustQuestion("Trust owner/repo?", "It runs code.")))
        onNodeWithText("Trust").performClick()
        onNodeWithText("Trust owner/repo?").assertIsDisplayed()
        onNodeWithText("It runs code.").assertIsDisplayed()
        inDialog("Cancel").performClick()
        onNode(isDialog()).assertDoesNotExist()
        assertEquals(0, trusts)

        onNodeWithText("Trust").performClick()
        inDialog("Trust").performClick()
        onNode(isDialog()).assertDoesNotExist()
        assertEquals(1, trusts)
    }

    @Test
    fun `the answer never goes to another question`() = runComposeUiTest {
        show(Untrusted(trustQuestion = KmpTrustQuestion("Trust owner/repo?", "It runs code.")))
        onNodeWithText("Trust").performClick()
        service = Untrusted(trustQuestion = KmpTrustQuestion("Trust other/repo?", "It runs code."))
        waitForIdle()
        onNode(isDialog()).assertDoesNotExist()
        assertEquals(0, trusts)
    }

    @Test
    fun `a long link leaves room for the text and the buttons`() = runComposeUiTest {
        show(Untrusted(trustQuestion = KmpTrustQuestion("Trust https://a.example/${"path/".repeat(400)}?", "It runs code.")))
        onNodeWithText("Trust").performClick()
        onNodeWithText("It runs code.").assertIsDisplayed()
        inDialog("Cancel").assertIsDisplayed()
        inDialog("Trust").performClick()
        assertEquals(1, trusts)
    }

    @Test
    fun `only a running check is not shown as an error`() = runComposeUiTest {
        show(Untrusted(reason = "Failed to load", canTrust = false))
        assertEquals(error, colorOf("Failed to load"))
        service = Untrusted(reason = "Checking the plugin", canTrust = false, isChecking = true)
        waitForIdle()
        assertNotEquals(error, colorOf("Checking the plugin"))
    }
}
