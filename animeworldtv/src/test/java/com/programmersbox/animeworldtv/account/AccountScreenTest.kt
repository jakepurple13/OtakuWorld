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
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.programmersbox.animeworldtv.WithNotifier
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.link.LinkedPhone
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.setup.SyncAccount
import com.programmersbox.animeworldtv.setup.SyncFailure
import com.programmersbox.animeworldtv.setup.SyncOutcome
import com.programmersbox.animeworldtv.setup.SyncProblem
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.favoritesdatabase.BackupPreferenceDao
import com.programmersbox.favoritesdatabase.BackupPreferenceEntity
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.supabaseintegration.sync.SyncConfigDataStore
import com.programmersbox.supabaseintegration.sync.SyncConfigRepository
import com.programmersbox.supabaseintegration.sync.SyncConnectedStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class AccountScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() = startSupabase()

    private val calls = mutableListOf<String>()
    private var unsent = 0
    private var ui by mutableStateOf(AccountUi(SyncAccount.SignedOut))
    private val actions = AccountActions(
        showCode = { calls += "code" },
        type = { calls += "type" },
        syncNow = { calls += "sync" },
        openTables = { calls += "tables" },
        countUnsent = { unsent },
        signOut = { calls += "signOut" },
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

    private fun show(state: AccountUi, focused: String) {
        ui = state
        compose.setContent { TvTheme { AccountContent(ui, actions) } }
        waitForFocus(focused)
    }

    private fun signedIn(
        status: SyncConnectedStatus = SyncConnectedStatus.Realtime, outcome: SyncOutcome = SyncOutcome(), isSyncing: Boolean = false,
    ) = AccountUi(SyncAccount.SignedIn("me@example.com"), status, outcome, isSyncing, pollMillis = 300_000)

    @Test
    fun two_ways_to_sign_in() {
        show(AccountUi(SyncAccount.SignedOut), "Sign in with your phone")
        ok()
        goTo("Type it with the remote")
        ok()
        assertEquals(listOf("code", "type"), calls)

        // A phone that is linked needs no code
        ui = AccountUi(SyncAccount.SignedOut, phone = "Pixel 9")
        goTo("Sign in with your phone")
        ok()
        waitForFocus("OK")
        assertTrue(shows("Sign in with Pixel 9"))
        assertTrue(shows("“Set up this TV”"))
        ok()
        waitForFocus("Sign in with your phone")
        assertEquals(listOf("code", "type"), calls)
        ok()
        goTo("Show a code instead")
        ok()
        assertEquals(listOf("code", "type", "code"), calls)
    }

    @Test
    fun nothing_is_asked_before_it_is_known() {
        ui = AccountUi(account = null)
        compose.setContent { TvTheme { AccountContent(ui, actions) } }
        compose.waitForIdle()
        assertFalse(shows("Sign in"))
        ui = signedIn()
        waitForFocus("Sync now")
        assertFalse(shows("Type it with the remote"))
    }

    @Test
    fun a_session_that_ran_out() {
        show(AccountUi(SyncAccount.Expired("me@example.com")), "Sign in again")
        ok()
        assertEquals(listOf("type"), calls)
        row("Sign out").assertExists()
    }

    @Test
    fun status() {
        show(signedIn(), "Sync now")
        assertTrue(shows("me@example.com"))
        assertTrue(shows("Realtime"))
        assertTrue(shows("come and go at once"))
        assertTrue(shows("Not synced since the app started"))
        ok()
        assertEquals(listOf("sync"), calls)

        // Focus stays where it is, and a press gets an answer: AccountWork says to wait
        ui = signedIn(isSyncing = true)
        waitForFocus("Syncing…")
        ok()
        assertEquals(listOf("sync", "sync"), calls)
        ui = signedIn(SyncConnectedStatus.Polling, SyncOutcome(lastSync = System.currentTimeMillis()))
        compose.runUntil { shows("Last sync at ") }
        assertTrue(isFocused("Sync now"))
        assertTrue(shows("Polling"))
        assertTrue(shows("every 5 minutes"))
        ui = signedIn(SyncConnectedStatus.Polling, SyncOutcome(lastSync = 1_000_000_000_000))
        compose.runUntil { shows("Last sync on ") }

        ui = signedIn(SyncConnectedStatus.Offline, SyncOutcome(reading = SyncFailure(SyncProblem.NoAnswer)))
        compose.runUntil { shows("Offline") }
        assertFalse(shows("The last sync didn't work"))
        ok()
        assertEquals(listOf("sync", "sync"), calls)

        ui = signedIn(outcome = SyncOutcome(reading = SyncFailure(SyncProblem.NoAnswer)))
        compose.runUntil { shows("The last sync didn't work") }
        assertTrue(shows(SyncProblem.NoAnswer.text))
        assertTrue(shows("Realtime"))
        assertFalse(shows("come and go at once"))
    }

    @Test
    fun schema_out_of_date() {
        show(signedIn(outcome = SyncOutcome(sending = SyncFailure(SyncProblem.Outdated))), "Sync now")
        goTo("Your sync database needs an update")
        ok()
        compose.runUntil { shows("Update your sync database") }
        assertTrue(shows("https://jakepurple13.github.io/OtakuWorld/sync/#upgrading-from-an-older-version"))
        compose.pressBack()
        waitForFocus("Your sync database needs an update")
        goTo("What syncs")
        ok()
        goTo("Sync now")
        ok()
        assertEquals(listOf("tables", "sync"), calls)
    }

    @Test
    fun how_a_sync_went_is_announced() {
        val live = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        show(signedIn().copy(isSyncing = true), "Sync now")
        row("Sync now").assert(live)
        ui = signedIn(outcome = SyncOutcome(sending = SyncFailure(SyncProblem.NoAnswer)))
        compose.waitForIdle()
        row("Sync now").assert(live).assert(hasText("Not everything was synced", substring = true))
        ui = AccountUi(SyncAccount.SignedOut)
        compose.waitForIdle()
        // Before the answer, or a reader may miss it
        row("Type it with the remote").assert(live)
    }

    @Test
    fun a_single_table_that_does_not_sync() {
        show(signedIn(outcome = SyncOutcome(sending = SyncFailure(SyncProblem.OldTables, "custom_list_items"))), "Sync now")
        goTo("“Lists” didn't sync")
        assertTrue(shows("The tables of your sync project are older than the app"))
        assertFalse(shows("nothing syncs"))
        ok()
        compose.runUntil { shows("https://jakepurple13.github.io/OtakuWorld/sync/#upgrading-from-an-older-version") }
        compose.pressBack()

        ui = signedIn(outcome = SyncOutcome(reading = SyncFailure(SyncProblem.Unreadable, "notes")))
        compose.runUntil { shows("“Notes” didn't sync") }
        assertTrue(shows(SyncProblem.Unreadable.text))
    }

    @Test
    fun a_sign_in_that_failed_after_its_page_was_closed() {
        show(AccountUi(SyncAccount.SignedOut, running = AccountTask.SignIn), "Sign in with your phone")
        row("Type it with the remote").assert(hasText("Signing in…"))
        ui = AccountUi(SyncAccount.SignedOut, failure = SyncProblem.WrongPassword)
        compose.runUntil { shows(SyncProblem.WrongPassword.text) }
        row("Type it with the remote").assert(hasText(SyncProblem.WrongPassword.text))
    }

    /** The page itself, with the app's own parts. */
    @Test
    fun the_page_and_its_parts() {
        val sync = TestSync(TestCredentials())
        val phones = LinkedPhones(TestPreferences().let { store -> { store } })
        runBlocking {
            phones.add(LinkedPhone("a", "Fold", "token", "secret", 0))
            phones.add(LinkedPhone("c", "Mac", "token", "secret", 0, isComputer = true))
            phones.add(LinkedPhone("b", "Pixel 9", "token", "secret", 0))
        }
        val connected = MutableStateFlow(emptySet<String>())
        compose.setContent {
            CompositionLocalProvider(LocalNavActions provides navigation) {
                TvTheme {
                    AccountScreen(sync.signIn, sync.work, sync.engine, sync.manager, sync.config, phones, connected, showCode = { calls += "code" })
                }
            }
        }
        waitForFocus("Sign in with your phone")
        ok()
        assertEquals(listOf("code"), calls)
        // A computer can't set up the TV
        connected.value = setOf("c")
        compose.waitForIdle()
        ok()
        compose.waitForIdle()
        assertEquals(listOf("code", "code"), calls)
        connected.value = setOf("c", "b")
        compose.waitForIdle()
        ok()
        compose.runUntil { shows("Sign in with Pixel 9") }
        compose.pressBack()

        goTo("Type it with the remote")
        ok()
        assertEquals(SignInKey, navigation.backStack.last())
        sync.work.signIn("https://project.example", "key", "me@example.com", "wrong")
        sync.hasNoSession()
        compose.runUntil { shows(SyncProblem.WrongPassword.text) }
        sync.work.signIn("https://project.example", "key", "me@example.com", "right")
        compose.runUntil { shows("Signed in as me@example.com") }
    }

    @Test
    fun sign_out() {
        show(signedIn(), "Sync now")
        goTo("Sign out")
        ok()
        waitForFocus("Cancel")
        assertTrue(shows("Everything on this TV stays, and is added to the account that signs in next"))
        assertFalse(shows("sent yet"))
        ok()
        waitForFocus("Sign out")
        assertEquals(emptyList<String>(), calls)

        unsent = 3
        ok()
        waitForFocus("Cancel")
        assertTrue(shows("3 changes weren't sent yet"))
        compose.press(Key.DirectionDown)
        ok()
        assertEquals(listOf("signOut"), calls)
        ui = AccountUi(SyncAccount.SignedOut)
        waitForFocus("Sign in with your phone")
    }

    // region What syncs

    private val navigation = Navigation3Actions(TvHome)
    private val config = MutableStateFlow(listOf(420_000L, 20L, 1_000L, 30_000L))
    private fun set(index: Int, value: Long) {
        config.value = config.value.toMutableList().also { it[index] = value }
    }

    private val repository = SyncConfigRepository(
        SyncConfigDataStore(
            config.map { it[0] }, config.map { it[1].toInt() }, config.map { it[2] }, config.map { it[3] },
            { set(0, it) }, { set(1, it.toLong()) }, { set(2, it) }, { set(3, it) },
        )
    )

    @Test
    fun what_syncs() {
        val stored = MutableStateFlow(listOf(BackupPreferenceEntity("notes", enabled = false)))
        val dao = proxy<BackupPreferenceDao> { method, args ->
            when (method) {
                "observeAllPreferences" -> stored
                "getPreference" -> stored.value.find { it.tableName == args[0] }
                "upsertPreference" -> {
                    val new = args[0] as BackupPreferenceEntity
                    stored.value = stored.value.filter { it.tableName != new.tableName } + new
                    Unit
                }

                else -> error(method)
            }
        }
        val synced = mutableListOf<Set<String>>()
        compose.setContent {
            CompositionLocalProvider(LocalNavActions provides navigation) {
                TvTheme { SyncTablesScreen(testBackupPreferences(dao), onTurnedOn = { synced += stored.value.filter { it.enabled }.map { it.tableName }.toSet() }) }
            }
        }
        waitForFocus("Favorites")
        row("Watched episodes").assertIsOn()
        assertFalse(shows("Chapter"))
        goTo("Notes")
        row("Notes").assertIsOff()
        ok()
        compose.runUntil { stored.value.single().enabled }
        // It has changes to get
        compose.runUntil { synced == listOf(setOf("notes")) }
        ok()
        compose.runUntil { !stored.value.single().enabled }
        compose.waitForIdle()
        assertEquals(1, synced.size)
        row("Notes").assertIsFocused()

        goTo("Advanced")
        ok()
        assertEquals(SyncAdvancedKey, navigation.backStack.last())
    }

    @Test
    fun the_first_table_when_all_were_off() {
        val stored = MutableStateFlow(listOf("favorite_items", "chapters_watched", "notes").map { BackupPreferenceEntity(it, enabled = false) })
        var synced = 0
        val viewModel = testBackupPreferences(proxy<BackupPreferenceDao> { method, _ -> if (method == "observeAllPreferences") stored else error(method) })
        compose.setContent {
            CompositionLocalProvider(LocalNavActions provides navigation) { TvTheme { SyncTablesScreen(viewModel, onTurnedOn = { synced++ }) } }
        }
        waitForFocus("Favorites")
        assertEquals(0, synced)
        stored.value = stored.value.map { it.copy(enabled = it.tableName == "notes") }
        compose.runUntil { synced == 1 }
    }

    @Test
    fun advanced() {
        compose.setContent { WithNotifier { TvTheme { SyncAdvancedScreen(repository) } } }
        // As a phone can have set it
        waitForFocus("7 minutes")
        compose.press(Key.DirectionRight)
        waitForFocus("10 minutes")
        compose.press(Key.DirectionLeft, times = 2)
        waitForFocus("2 minutes")
        assertEquals(120_000L, config.value[0])

        goTo("Tries")
        compose.press(Key.DirectionRight)
        row("Tries").assert(hasText("20"))
        compose.press(Key.DirectionLeft)
        waitForFocus("19")
        assertEquals(listOf(120_000L, 19L, 1_000L, 30_000L), config.value)
    }

    @Test
    fun steps_stay_in_the_range() {
        assertEquals(60_000L, stepPoll(60_000, up = false))
        assertEquals(86_400_000L, stepPoll(86_400_000, up = true))
        assertEquals(60_000L, stepPoll(5, up = false))
        assertEquals(1, stepTries(1, up = false))
        assertEquals(20, stepTries(20, up = true))
        assertEquals("1 hour 1 minute 30 seconds", durationText(3_690_000))
        assertEquals("24 hours", durationText(86_400_000))
    }

    // endregion
}
