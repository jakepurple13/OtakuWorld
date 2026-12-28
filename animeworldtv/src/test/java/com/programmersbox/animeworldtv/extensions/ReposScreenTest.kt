package com.programmersbox.animeworldtv.extensions

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.datastore.core.DataStore
import androidx.lifecycle.viewModelScope
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.RepoCheck
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CustomRepoStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class ReposScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = Instant.fromEpochSeconds(0)
    private var repos by mutableStateOf<List<Repo>?>(emptyList())
    private val calls = mutableListOf<String>()
    private var linkAnswer = CompletableDeferred<String?>()

    private val actions = ReposActions(
        add = {
            calls += "add $it"
            try {
                linkAnswer.await()
            } catch (e: CancellationException) {
                calls += "stop"
                throw e
            }
        },
        remove = {
            calls += "remove $it"
            repos = repos.orEmpty().filter { repo -> repo.url != it }
        },
        recheck = { calls += "check $it" },
    )

    private fun found(name: String, count: Int) =
        CustomRepoStatus.Found(0, "Aniyomi", name, List(count) { remote("$name $it") }, now)

    private fun show(vararg shown: Repo) {
        repos = shown.toList()
        compose.setContent { TvTheme { ReposContent(repos, setOf("package.Good 1"), listOf("Aniyomi", "CloudStream"), actions) } }
        compose.waitForIdle()
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = control(text).assertIsFocused()
    private fun assertShown(text: String) = compose.onNodeWithText(text, substring = true, useUnmergedTree = true).assertExists()
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun down(times: Int = 1) = compose.press(Key.DirectionDown, times)

    @Test
    fun repos_can_be_removed() {
        show(
            Repo("https://good.example/repo.json", found("Good", 3)),
            Repo("https://bad.example/repo.json?token=secret", CustomRepoStatus.Failed("Timeout", now)),
            Repo("https://odd.example/list", CustomRepoStatus.Unsupported(now)),
            Repo("https://new.example/list", CustomRepoStatus.Checking),
        )
        assertFocused("Good")
        assertShown("Aniyomi · 3 extensions, 1 installed")
        assertShown("Couldn't be loaded: Timeout")
        assertShown("Checking…")
        // A link can have a key in it
        compose.onNodeWithText("secret", substring = true, useUnmergedTree = true).assertDoesNotExist()

        down()
        assertFocused("bad.example/repo.json")
        ok()
        assertFocused("Check again")
        ok()
        assertEquals(listOf("check https://bad.example/repo.json?token=secret"), calls)
        ok()
        down()
        ok()
        compose.onNodeWithText("Remove this repo?").assertExists()
        assertShown("What you installed from it stays")
        assertFocused("Cancel")
        ok()
        assertEquals(1, calls.size)
        assertFocused("bad.example/repo.json")

        ok()
        down()
        ok()
        down()
        assertFocused("Remove")
        ok()
        assertEquals("remove https://bad.example/repo.json?token=secret", calls.last())
        assertFocused("odd.example/list")

        down(2)
        assertFocused("Add a repo link")
        ok()
        field().assertIsFocused()
    }

    @Test
    fun nothing_has_focus_before_the_repos_are_known() {
        repos = null
        compose.setContent { TvTheme { ReposContent(repos, emptySet(), emptyList(), actions) } }
        control("Add a repo link").assertDoesNotExist()
        repos = listOf(Repo("https://good.example/", found("Good", 1)))
        compose.waitForIdle()
        assertFocused("Good")
    }

    @Test
    fun the_link_panel_says_that_a_repo_is_trusted() {
        openLinkPanel()
        compose.onNodeWithText("Adding a repo also trusts the extensions it signs", substring = true).assertExists()
    }

    private fun field() = compose.onNode(hasSetTextAction())

    private fun openLinkPanel() {
        show()
        ok()
        field().assertIsFocused()
    }

    private fun pressDone() {
        field().performImeAction()
        compose.waitForIdle()
    }

    private fun answerLink(error: String?) {
        linkAnswer.complete(error)
        compose.waitForIdle()
    }

    @Test
    fun done_on_the_keyboard_adds_the_link_and_closes_the_panel() {
        openLinkPanel()
        field().performTextInput(" https://repo.example ")
        pressDone()
        assertEquals(listOf("add https://repo.example"), calls)
        control("Checking…").assertExists()

        answerLink(null)

        field().assertDoesNotExist()
        assertFocused("Add a repo link")
    }

    @Test
    fun down_reaches_the_add_button() {
        openLinkPanel()
        field().performTextInput("https://repo.example")
        down()
        assertFocused("Add")
        ok()
        assertEquals(listOf("add https://repo.example"), calls)
        compose.press(Key.DirectionUp)
        field().assertIsFocused()
    }

    @Test
    fun a_bad_link_shows_its_error_in_the_panel_until_it_is_changed() {
        openLinkPanel()
        field().performTextInput("nonsense")
        pressDone()
        answerLink("Only https links are supported.")

        compose.onNodeWithText("Only https links are supported.").assertIsDisplayed()
        field().assertIsFocused()

        linkAnswer = CompletableDeferred()
        field().performTextInput("s")
        compose.onNodeWithText("Only https links are supported.").assertDoesNotExist()
        pressDone()
        assertEquals(2, calls.size)
    }

    @Test
    fun closing_the_panel_stops_the_check_and_the_next_one_starts_empty() {
        openLinkPanel()
        field().performTextInput("https://repo.example")
        pressDone()
        compose.pressBack()
        field().assertDoesNotExist()
        assertEquals(listOf("add https://repo.example", "stop"), calls)

        ok()
        field().assertIsFocused().assert(hasText(""))
    }

    // Android clears the view model of a page that was left
    @Test
    fun a_checked_link_is_saved_although_the_user_has_left() = runBlocking {
        val stored = MutableStateFlow(Settings())
        val isSaving = CompletableDeferred<Unit>()
        val goOn = CompletableDeferred<Unit>()
        val settings = NewSettingsHandling(
            object : DataStore<Settings> {
                override val data = stored
                override suspend fun updateData(transform: suspend (Settings) -> Settings): Settings {
                    isSaving.complete(Unit)
                    goOn.await()
                    return transform(stored.value).also { stored.value = it }
                }
            }
        )
        val catalog = object : KmpExternalCustomApiServicesCatalog {
            override val name = "Aniyomi"
            override val hasRemoteSources = true
            override suspend fun initialize() = Unit
            override fun getSources() = emptyList<KmpSourceInformation>()
            override suspend fun checkRepo(url: String) = RepoCheck.Found("Repo", emptyList())
        }
        val viewModel = ReposViewModel(settings) { listOf(catalog) }
        val adding = launch(Dispatchers.Default) { viewModel.add("https://repo.example") }
        withTimeout(10.seconds) { isSaving.await() }
        viewModel.viewModelScope.cancel()
        adding.cancel()
        goOn.complete(Unit)
        withTimeout(10.seconds) { adding.join() }
        assertEquals(listOf("https://repo.example"), stored.value.customUrls)
    }
}
