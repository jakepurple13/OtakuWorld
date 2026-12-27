package com.programmersbox.animeworldtv.about

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.programmersbox.animeworldtv.data.DataPage
import com.programmersbox.animeworldtv.press
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.releasenotes.ReleaseNotesViewModel
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-notouch")
class ReleaseNotesScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val page by lazy { DataPage(compose) }

    private fun show(changelog: String? = Changelog, client: HttpClient = site(HttpStatusCode.NotFound), content: @Composable (ReleaseNotesViewModel) -> Unit) {
        val notes = testNotes(changelog, client)
        val build = ReleaseNotesBuildInfo("AnimeWorldTV", "34.0.0-noFirebase", isPrerelease = false)
        val koin = koinApplication { modules(module { single { notes }; single { build } }) }
        val viewModel = compose.runOnUiThread { ReleaseNotesViewModel(notes, build) }
        page.show { KoinIsolatedContext(koin) { content(viewModel) } }
    }

    @Test
    fun the_versions() {
        show { ReleaseNotesScreen(it) }
        page.waitForFocus("34.1.0")
        page.waitFor("34.1.0", "3 changes")
        page.waitFor("34.0.0", "1 change", "On this TV")
        assertFalse(page.isShown("Unreleased"))
        // It has nothing for a TV
        assertFalse(page.isShown("33.0.0"))
        page.ok()
        assertEquals(Screen.ReleaseNotesDetail("34.1.0"), page.navigation.backStack.last())
    }

    @Test
    fun whats_new() {
        show { ReleaseNotesDetailScreen("34.1.0", it) }
        page.waitForFocus("Browse replaces Recent")
        page.waitFor("It also searches")
        page.waitFor("Focus stays on its row", "Fixed")
        page.waitFor("Faster downloads", "Improved")
        assertFalse(page.isShown("Windows can be tabs"))
        assertFalse(page.isShown("A page editor"))
    }

    @Test
    fun long_notes_scroll_with_the_remote() {
        val long = "word ".repeat(300).trim()
        val entries = List(40) { "- Change number $it" }.joinToString("\n")
        show("# Changelog\n\n## [34.1.0] - 2026-12-20\n\n## Shared (all apps)\n\n### All Platforms\n\n#### New Features\n\n- $long\n$entries") {
            ReleaseNotesDetailScreen("34.1.0", it)
        }
        page.waitForFocus("word")
        repeat(50) {
            compose.press(Key.DirectionDown)
            assertTrue("press $it", compose.onAllNodes(isFocused()).fetchSemanticsNodes().size == 1)
        }
        page.waitForFocus("Change number 39")
    }

    @Test
    fun a_text_is_cut_between_words() {
        val text = List(400) { "word$it" }.joinToString(" ")
        val parts = text.inParts()
        assertTrue(parts.all { it.length <= PART_LENGTH })
        assertEquals(text, parts.joinToString(" "))
        assertEquals(listOf(1_000), listOf("x".repeat(1_000).inParts().sumOf { it.length }))
    }

    private fun checkLoading(row: String, content: @Composable (ReleaseNotesViewModel) -> Unit) {
        val gate = CompletableDeferred<Unit>()
        val client = HttpClient(MockEngine {
            gate.await()
            respond(Changelog)
        })
        show(changelog = null, client, content)
        page.waitFor("Loading")
        page.waitForFocus("Go back")
        gate.complete(Unit)
        page.waitForFocus(row)
    }

    @Test
    fun while_the_versions_load() = checkLoading("34.1.0") { ReleaseNotesScreen(it) }

    @Test
    fun while_a_version_loads() = checkLoading("Browse replaces Recent") { ReleaseNotesDetailScreen("34.1.0", it) }

    @Test
    fun without_notes() {
        show(changelog = null) { ReleaseNotesScreen(it) }
        page.waitFor("Couldn't load the release notes")
        page.waitForFocus("Try again")
    }

    @Test
    fun a_version_without_notes() {
        show { ReleaseNotesDetailScreen("35.0.0", it) }
        page.waitFor("No notes for this version yet")
        page.waitForFocus("Try again")
    }
}
