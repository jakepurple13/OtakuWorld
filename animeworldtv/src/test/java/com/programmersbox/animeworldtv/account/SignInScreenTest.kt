package com.programmersbox.animeworldtv.account

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.setup.SyncProblem
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.supabaseintegration.credentials.SupabaseCredentials
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val KEY = "sb_publishable_abcdefghijkl"

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class SignInScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val restoration = StateRestorationTester(compose)
    @Before
    fun setUp() = startSupabase()

    private val calls = mutableListOf<List<String>>()
    private var state by mutableStateOf(AccountWorkState())
    private var saved by mutableStateOf<SavedProject?>(SavedProject())
    private val actions = SignInActions(
        check = { url, key -> calls += listOf("check", url, key) },
        signIn = { url, key, email, password -> calls += listOf("signIn", url, key, email, password) },
        createAccount = { url, key, email, password -> calls += listOf("create", url, key, email, password) },
        onChange = { state = AccountWorkState(running = state.running) },
    )

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun isFocused(text: String) = compose.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().isNotEmpty()
    private fun waitForFocus(text: String) = compose.runUntil { isFocused(text) }
    private fun shows(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun goTo(text: String) {
        repeat(10) { if (!isFocused(text)) compose.press(Key.DirectionDown) }
        repeat(10) { if (!isFocused(text)) compose.press(Key.DirectionUp) }
        row(text).assertIsFocused()
    }

    private fun show() {
        restoration.setContent { TvTheme { SignInContent(saved, state, actions) } }
        waitForFocus("Project address")
    }

    /** As the phone does it too: it fills the text field that is open. */
    private fun type(field: String, text: String) {
        goTo(field)
        ok()
        compose.runUntil { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextReplacement(text)
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.waitForIdle()
    }

    private fun typeAll() {
        type("Project address", "name.supabase.co")
        waitForFocus("Project address")
        type("Project key", KEY)
        waitForFocus("Project key")
        type("Email address", "me@example.com")
        waitForFocus("Email address")
        type("Password", " hidden password ")
        waitForFocus("Password")
    }

    @Test
    fun typing_it() {
        show()
        // Nothing to test yet
        goTo("Test connection")
        ok()
        assertEquals(emptyList<List<String>>(), calls)
        typeAll()
        assertFalse(shows("hidden"))
        assertFalse(shows(KEY))

        goTo("Test connection")
        ok()
        assertEquals(listOf("check", "name.supabase.co", KEY), calls.removeLast())
        state = AccountWorkState(running = AccountTask.Check)
        ok()
        assertEquals(emptyList<List<String>>(), calls)
        state = AccountWorkState(last = AccountTask.Check)
        compose.runUntil { shows("Your sync project answers") }
        row("Test connection").assertIsFocused()

        val typed = listOf("name.supabase.co", KEY, "me@example.com", " hidden password ")
        goTo("Sign in")
        ok()
        assertEquals(listOf("signIn") + typed, calls.removeLast())
        // What was typed survives an error
        state = AccountWorkState(last = AccountTask.SignIn, problem = SyncProblem.WrongPassword)
        compose.runUntil { shows(SyncProblem.WrongPassword.text) }
        row("Sign in").assertIsFocused()
        goTo("Create account")
        ok()
        assertEquals(listOf("create") + typed, calls.removeLast())

        // The error belongs to what was typed before
        type("Email address", "you@example.com")
        assertFalse(shows(SyncProblem.WrongPassword.text))
    }

    @Test
    fun each_error_says_what_to_do() {
        show()
        typeAll()
        for ((problem, text) in listOf(
            SyncProblem.WrongPassword to "Wrong email or password",
            SyncProblem.NoNetwork to "The TV has no network. Connect it",
            SyncProblem.NoAnswer to "Supabase pauses projects that nobody uses: open it on supabase.com and restore it",
            SyncProblem.NotConfirmed to "Open the link in the message from your sync project, then sign in",
            SyncProblem.ConfirmFirst to "then choose “Sign in”",
        )) {
            state = AccountWorkState(last = AccountTask.SignIn, problem = problem)
            compose.runUntil { shows(text) }
            row("Email address").assert(hasText("me@example.com"))
        }
    }

    @Test
    fun a_field_says_what_is_wrong_with_it() {
        show()
        type("Project address", "http://name.supabase.co")
        assertTrue(shows("This can't be the address of a project"))
        compose.pressBack()
        type("Email address", "me")
        assertTrue(shows("This isn't an email address"))
        compose.pressBack()
        goTo("Email address")
        row("Email address").assert(hasText("Not typed yet"))
    }

    @Test
    fun the_password_is_never_saved() {
        show()
        typeAll()
        restoration.emulateSavedInstanceStateRestore()
        compose.runUntil { shows("me@example.com") }
        assertTrue(shows("name.supabase.co"))
        row("Password").assert(hasText("Not typed yet"))
    }

    /** The page itself, with the app's own parts. */
    @Test
    fun the_page_closes_once_somebody_is_signed_in() {
        val sync = TestSync(TestCredentials(SupabaseCredentials("https://project.example", "saved-key")))
        val navigation = Navigation3Actions(TvHome).apply {
            navigate(AccountKey)
            navigate(SignInKey)
        }
        sync.hasNoSession()
        // From the last time
        sync.work.signIn("https://project.example", "saved-key", "me@example.com", "wrong")
        runBlocking { withTimeout(10_000) { sync.work.state.first { it.problem == SyncProblem.WrongPassword } } }
        compose.setContent {
            CompositionLocalProvider(LocalNavActions provides navigation) { TvTheme { SignInScreen(sync.signIn, sync.work) } }
        }
        waitForFocus("Project address")
        row("Project address").assert(hasText("https://project.example"))
        row("Project key").assert(hasText("saved-key"))
        compose.runUntil { !shows(SyncProblem.WrongPassword.text) }

        type("Email address", "me@example.com")
        type("Password", "wrong")
        goTo("Sign in")
        ok()
        compose.runUntil { shows(SyncProblem.WrongPassword.text) }
        assertEquals(SignInKey, navigation.backStack.last())
        type("Password", "right")
        goTo("Sign in")
        ok()
        compose.runUntil { navigation.backStack.last() == AccountKey }
    }

    private fun announces(title: String) = row(title).fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion) == LiveRegionMode.Polite

    @Test
    fun answers_are_announced() {
        show()
        typeAll()
        assertFalse(announces("Sign in"))
        state = AccountWorkState(running = AccountTask.SignIn)
        compose.waitForIdle()
        assertTrue(announces("Sign in"))
        state = AccountWorkState(last = AccountTask.SignIn, problem = SyncProblem.WrongPassword)
        compose.waitForIdle()
        assertTrue(announces("Sign in"))
        assertFalse(announces("Test connection"))
        goTo("Create account")
        assertFalse(announces("Create account"))
    }

    @Test
    fun what_the_tv_still_knows() {
        saved = SavedProject("https://name.supabase.co", KEY, "me@example.com")
        show()
        type("Password", "hidden")
        goTo("Sign in")
        ok()
        assertEquals(listOf("signIn", "https://name.supabase.co", KEY, "me@example.com", "hidden"), calls.single())
    }
}
