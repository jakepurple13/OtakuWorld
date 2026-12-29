package com.programmersbox.novel.shared.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.lnreader.LnPluginSetting
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PluginSettingsScreenTest {
    private var shown by mutableStateOf(true)
    private lateinit var fixture: PluginSettingsFixture
    private val viewModels = ViewModelStore()
    private val owner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }
    private val lifecycle get() = owner.lifecycle

    @AfterTest
    fun tearDown() {
        viewModels.clearAndJoin()
    }

    private fun ComposeUiTest.show(vararg settings: LnPluginSetting): FakeSettingsAccess {
        val access = FakeSettingsAccess(*settings)
        fixture = PluginSettingsFixture(access)
        fixture.load()
        val viewModel = runOnUiThread {
            lifecycle.currentState = Lifecycle.State.RESUMED
            fixture.viewModel().also { viewModels.put("vm", it) }
        }
        setContent {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalNavHostPadding provides PaddingValues(0.dp),
                    LocalLifecycleOwner provides owner,
                ) {
                    if (shown) PluginSettingsContent(viewModel.state, viewModel::change)
                }
            }
        }
        return access
    }

    private fun ComposeUiTest.assertSaved(access: FakeSettingsAccess, vararg saves: Pair<String, JsonElement>) {
        waitUntil(timeoutMillis = 5_000) { access.saves.size >= saves.size }
        waitForIdle()
        assertEquals(saves.toList(), access.saves.toList())
    }

    private fun ComposeUiTest.field(label: String) = onNode(hasSetTextAction() and hasText(label))

    private fun ComposeUiTest.shownText(label: String) =
        field(label).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    @Test
    fun `shows the name and each setting with its value`() = runComposeUiTest {
        show(url, adult, sort, genres)
        onNodeWithText("Lantern Library").assertIsDisplayed()
        assertEquals("https://library.example", shownText("Server address"))
        onNodeWithText("Hide adult novels").assertExists()
        onNode(isToggleable()).assertIsOn()
        onNodeWithText("Sort by").assertExists()
        onNodeWithText("Latest update").assertExists()
        onNodeWithText("Genres to include").assertExists()
        onNodeWithText("Fantasy, Mystery").assertExists()
    }

    @Test
    fun `a switch saves at once`() = runComposeUiTest {
        val access = show(adult)
        onNode(isToggleable()).performClick()
        onNode(isToggleable()).assertIsOff()
        assertSaved(access, "adult" to JsonPrimitive(false))
    }

    @Test
    fun `a select saves the choice and stays open until Done`() = runComposeUiTest {
        val access = show(sort)
        onNodeWithText("Sort by").performClick()
        onAllNodes(isSelectable())[0].assertIsSelected()
        onNodeWithText("Rating").performClick()
        onAllNodes(isSelectable())[1].assertIsSelected()
        assertSaved(access, "sort" to JsonPrimitive("top"))
        onNodeWithText("Done").performClick()
        onNodeWithText("Done").assertDoesNotExist()
        onNodeWithText("Rating").assertExists()
    }

    @Test
    fun `a checkbox group saves the values that are checked`() = runComposeUiTest {
        val access = show(genres)
        onNodeWithText("Genres to include").performClick()
        onNodeWithText("Action").performClick()
        assertSaved(access, "genres" to JsonArray(listOf("f", "m", "a").map(::JsonPrimitive)))
        listOf("Action", "Fantasy", "Mystery").forEach {
            onNode(hasText(it) and hasAnyAncestor(isDialog())).performClick()
        }
        waitUntil(timeoutMillis = 5_000) { access.saves.last().second == JsonArray(emptyList()) }
        onNodeWithText("Done").performClick()
        onNodeWithText("None").assertExists()
    }

    @Test
    fun `values that are not options show as they are and are kept`() = runComposeUiTest {
        val access = show(sort.copy(value = "gone"), genres.copy(value = listOf("old", "f")))
        onNodeWithText("gone").assertExists()
        onNodeWithText("Fantasy, old").assertExists()
        onNodeWithText("Genres to include").performClick()
        onNodeWithText("Mystery").performClick()
        assertSaved(access, "genres" to JsonArray(listOf("old", "f", "m").map(::JsonPrimitive)))
    }

    @Test
    fun `a select without a value has no empty line`() = runComposeUiTest {
        show(sort.copy(value = ""))
        onNodeWithText("Sort by").assertExists()
        onAllNodesWithText("", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `text saves when editing ends and not on every key`() = runComposeUiTest {
        val access = show(url)
        field("Server address").performClick()
        field("Server address").performTextReplacement("https://a")
        field("Server address").performTextReplacement("https://a.example")
        waitForIdle()
        assertEquals(emptyList(), access.saves.toList())
        field("Server address").performImeAction()
        assertSaved(access, "url" to JsonPrimitive("https://a.example"))
        assertEquals("https://a.example", shownText("Server address"))
    }

    @Test
    fun `text saves when the screen closes`() = runComposeUiTest {
        val access = show(url)
        field("Server address").performClick()
        field("Server address").performTextReplacement("https://a.example")
        shown = false
        waitForIdle()
        assertSaved(access, "url" to JsonPrimitive("https://a.example"))
    }

    @Test
    fun `text saves when the app goes to the background`() = runComposeUiTest {
        val access = show(url)
        field("Server address").performClick()
        field("Server address").performTextReplacement("https://a.example")
        runOnUiThread { lifecycle.currentState = Lifecycle.State.CREATED }
        assertSaved(access, "url" to JsonPrimitive("https://a.example"))
    }

    @Test
    fun `text that did not change is not saved`() = runComposeUiTest {
        val access = show(url)
        field("Server address").performClick()
        field("Server address").performTextReplacement("other")
        field("Server address").performTextReplacement(url.value)
        shown = false
        waitForIdle()
        assertEquals(emptyList(), access.saves.toList())
    }

    @Test
    fun `an edit stays with its setting when the plugin's settings change`() = runComposeUiTest {
        val access = show(url)
        field("Server address").performClick()
        field("Server address").performTextReplacement("https://a.example")
        access.installed = mapOf(SERVICE to listOf(password, url))
        fixture.load(name = "Lantern 2")
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Lantern 2").fetchSemanticsNodes().isNotEmpty() }
        assertSaved(access, "url" to JsonPrimitive("https://a.example"))
    }

    @Test
    fun `a password is masked until the eye is pressed`() = runComposeUiTest {
        listOf(
            password,
            LnPluginSetting.Text("userPASSWORD", "Secret word", "lantern"),
        ).let { show(*it.toTypedArray(), url) }
        listOf("Password", "Secret word").forEach { assertEquals("•".repeat(7), shownText(it)) }
        assertEquals(url.value, shownText("Server address"))
        onAllNodesWithContentDescription("Show password").onFirst().performClick()
        assertEquals("lantern", shownText("Password"))
        assertEquals("•".repeat(7), shownText("Secret word"))
        onNodeWithContentDescription("Hide password").performClick()
        assertEquals("•".repeat(7), shownText("Password"))
    }

    @Test
    fun `an empty label shows the key and a long one shows in full`() = runComposeUiTest {
        val long = "Address of the server with the port, which has to be reachable from this device ".repeat(4).trim()
        show(adult.copy(label = " "), url.copy(label = long))
        onNodeWithText("adult").assertExists()
        // In the outline, where it is cut, and below the field.
        assertEquals(2, onAllNodesWithText(long, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `an unknown source shows a message`() = runComposeUiTest {
        show()
        onNodeWithText("No settings for this source").assertIsDisplayed()
    }

    @Test
    fun `wide windows keep the content in the middle`() = runComposeUiTest {
        show(url)
        // The test window is 1024 dp wide. The group and its field have 16 dp on each side.
        val bounds = field("Server address").getUnclippedBoundsInRoot()
        assertEquals(720 - 64f, bounds.width.value, 1f)
        assertEquals((1024 - 720) / 2 + 32f, bounds.left.value, 1f)
    }
}
