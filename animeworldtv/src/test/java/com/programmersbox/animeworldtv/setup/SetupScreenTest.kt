package com.programmersbox.animeworldtv.setup

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTextExactly
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.ui.TvTheme
import org.junit.Assert.assertEquals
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
class SetupScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private var hasInstallPage = true
    private var info by mutableStateOf(SetupProgressInfo(null))
    private var isOpen by mutableStateOf(true)

    private val actions = SetupActions(
        openInstallPage = {
            calls += "install page"
            hasInstallPage
        },
        skip = { calls += "skip $it" },
        tryAgain = { calls += "again $it" },
        showCode = { calls += "code" },
        done = { calls += "done" },
    )

    private fun show(start: SetupProgressInfo = info) {
        info = start
        compose.setContent {
            val pages = rememberSaveableStateHolder()
            // As the setup's pages do
            val now = info.copy(state = info.state?.asOf(info.rows, info.isSkipped))
            TvTheme { if (isOpen) pages.SaveableStateProvider("setup") { SetupContent(now, actions) } }
        }
        compose.waitForIdle()
    }

    private fun update(change: SetupProgressInfo) {
        info = change
        compose.waitForIdle()
    }

    private fun state(
        vararg steps: SetupStep,
        isOver: Boolean = false,
        problem: String? = null,
        repos: Int = 0,
        failedRepos: List<String> = emptyList(),
    ) = SetupState("pixel", 1, steps.toList(), emptyList(), repos, failedRepos, isOver, problem)

    private fun step(kind: SetupKind, status: SetupStatus, detail: String? = null) = SetupStep(kind, status, detail)
    private fun row(name: String, status: InstallStatus, detail: String? = null) = ExtensionInstall("package.$name", name, status, detail)
    private val extensions = step(SetupKind.Extensions, SetupStatus.NeedsYou)

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = control(text).assertIsFocused()
    private fun ok() = compose.press(Key.DirectionCenter)

    // region What it says

    @Test
    fun waits_for_the_phone() {
        show()
        compose.onNodeWithText("Choose on your phone what to send").assertIsDisplayed()
        assertFocused("Show the code again")
        ok()
        compose.press(Key.DirectionRight)
        assertFocused("Go on without it")
        ok()
        assertEquals(listOf("code", "done"), calls)
    }

    @Test
    fun the_steps_show_their_state() {
        show(
            SetupProgressInfo(
                state(
                    step(SetupKind.Backup, SetupStatus.Done),
                    step(SetupKind.Continue, SetupStatus.Failed, "Something went wrong"),
                    step(SetupKind.Extensions, SetupStatus.Running),
                    step(SetupKind.Sync, SetupStatus.Waiting),
                ),
                isReceiving = true,
            )
        )
        compose.onNodeWithText("Setting up this TV").assertIsDisplayed()
        compose.onNodeWithText("Getting everything from your phone. Keep AnimeWorld open there.").assertIsDisplayed()
        control("Your data").assert(hasText("Done"))
        control("Continue watching").assert(hasText("Something went wrong"))
        control("Extensions and repos").assert(hasText("Working on it"))
        control("Your sync account").assert(hasText("Waiting"))
        // Nothing that OK would change
        assertFocused("Your data")
        ok()
        assertEquals(emptyList<String>(), calls)
    }

    // It can take minutes, and nothing else moves meanwhile
    @Test
    fun says_what_it_does() {
        val running = state(step(SetupKind.Extensions, SetupStatus.Running))
        show(SetupProgressInfo(running, isReadingAccount = true))
        compose.onNodeWithText("Checking your sync account").assertIsDisplayed()
        update(SetupProgressInfo(running, listOf(row("a", InstallStatus.Installing))))
        compose.onNodeWithText("Installing your extensions").assertIsDisplayed()
        update(SetupProgressInfo(state(extensions), listOf(row("a", InstallStatus.Confirm))))
        compose.onNodeWithText("Android asks about each extension. Say yes to install it.").assertIsDisplayed()
        update(SetupProgressInfo(state(step(SetupKind.Sync, SetupStatus.Running))))
        compose.onNodeWithText("Signing in to your sync account").assertIsDisplayed()
        update(SetupProgressInfo(state(step(SetupKind.Backup, SetupStatus.Running))))
        compose.onNodeWithText("Adding what your phone sent").assertIsDisplayed()
    }

    @Test
    fun missing_extensions_are_listed() {
        show(
            SetupProgressInfo(
                state(step(SetupKind.Extensions, SetupStatus.Failed), isOver = true),
                listOf(
                    row("Hoshi", InstallStatus.Installed),
                    row("Old", InstallStatus.Missing, NOT_IN_ANY_REPO),
                    row("Silent", InstallStatus.Missing, "Couldn't load Aniyomi"),
                ),
            )
        )
        compose.press(Key.DirectionDown, times = 10)
        compose.onNodeWithText("Not in any repo").assertIsDisplayed()
        // The last one of the page
        assertFocused("Old")
        compose.press(Key.DirectionUp)
        assertFocused("Silent")
        control("Silent").assert(hasText("Couldn't load Aniyomi"))
    }

    // endregion

    // region What needs the user

    @Test
    fun focus_follows_to_what_needs_an_ok() {
        fun rows(vararg status: InstallStatus) = status.mapIndexed { index, it -> row("Item $index", it) }
        val waiting = InstallStatus.Waiting
        show(SetupProgressInfo(state(extensions), rows(waiting, waiting, waiting)))
        assertFocused("Extensions and repos")

        update(SetupProgressInfo(state(extensions), rows(InstallStatus.Confirm, waiting, waiting)))
        assertFocused("Item 0")
        update(SetupProgressInfo(state(extensions), rows(InstallStatus.Installed, waiting, waiting)))
        assertFocused("Item 0")
        update(SetupProgressInfo(state(extensions), rows(InstallStatus.Installed, waiting, InstallStatus.Confirm)))
        assertFocused("Item 2")
    }

    @Test
    fun focus_follows_to_one_far_below() {
        val rows = List(30) { row("Item $it", InstallStatus.Installed) }
        show(SetupProgressInfo(state(extensions), rows))
        update(SetupProgressInfo(state(extensions), rows.dropLast(1) + row("Item 29", InstallStatus.Confirm)))
        assertFocused("Item 29")
        control("Item 29").assertIsDisplayed()
    }

    // As after Android's page has ended the activity
    @Test
    fun coming_back_starts_with_what_needs_an_ok() {
        val rows = List(30) { row("Item $it", InstallStatus.Installed) }
        show(SetupProgressInfo(state(extensions), rows))
        compose.press(Key.DirectionDown)
        isOpen = false
        compose.waitForIdle()
        info = SetupProgressInfo(state(extensions), rows.dropLast(1) + row("Item 29", InstallStatus.Confirm))
        isOpen = true
        compose.waitForIdle()
        assertFocused("Item 29")
    }

    @Test
    fun installs_have_to_be_allowed_first() {
        val confirm = SetupProgressInfo(state(extensions), listOf(row("a", InstallStatus.Confirm)))
        show(confirm.copy(needsPermission = true))
        assertFocused("Allow installs")
        ok()
        assertEquals(listOf("install page"), calls)

        hasInstallPage = false
        ok()
        compose.onNodeWithText("Allow installs first").assertIsDisplayed()
        assertFocused("Close")
        ok()
        assertFocused("Allow installs")

        // Its button goes, and the extension is next
        update(confirm)
        control("Allow installs").assertDoesNotExist()
        assertFocused("a")
    }

    @Test
    fun the_password_is_typed_on_the_phone() {
        show(SetupProgressInfo(state(step(SetupKind.Sync, SetupStatus.NeedsYou, "The password is wrong"))))
        compose.onNodeWithText("Type the password of your sync account on your phone").assertIsDisplayed()
        control("Your sync account").assert(hasText("The password is wrong"))
        assertFocused("Your sync account")
        compose.press(Key.DirectionUp)
        assertFocused("Skip sync")
        ok()
        assertEquals(listOf("skip Sync"), calls)
        update(SetupProgressInfo(state(step(SetupKind.Sync, SetupStatus.Waiting, "Skipped"), step(SetupKind.Extensions, SetupStatus.Running))))
        // Not on "Skip extensions", which took its place
        assertFocused("Your sync account")
    }

    // endregion

    // region Skipping and the end

    @Test
    fun extensions_can_be_skipped_at_any_time() {
        val early = state(step(SetupKind.Backup, SetupStatus.Running), step(SetupKind.Extensions, SetupStatus.Waiting))
        show(SetupProgressInfo(early))
        assertFocused("Your data")
        compose.press(Key.DirectionUp)
        assertFocused("Skip extensions")
        ok()
        assertEquals(listOf("skip Extensions"), calls)
        update(SetupProgressInfo(early, isSkipped = true))
        control("Skip extensions").assertDoesNotExist()
        assertFocused("Your data")
    }

    @Test
    fun ends_on_done() {
        val rows = listOf(row("a", InstallStatus.Installed))
        show(SetupProgressInfo(state(extensions), rows))
        compose.press(Key.DirectionDown)
        assertFocused("a")
        update(SetupProgressInfo(state(step(SetupKind.Extensions, SetupStatus.Done), isOver = true), rows))
        compose.onNodeWithText("This TV is set up").assertIsDisplayed()
        // Not the step, which says so too
        compose.onNode(hasTextExactly("Done") and hasClickAction()).assertIsFocused()
        // Meant for the row that had focus a moment ago
        ok()
        assertEquals(emptyList<String>(), calls)
        compose.passTime(500)
        ok()
        assertEquals(listOf("done"), calls)
    }

    @Test
    fun a_step_that_waits_at_the_end_was_skipped() {
        show(SetupProgressInfo(state(step(SetupKind.Sync, SetupStatus.Waiting), isOver = true)))
        control("Your sync account").assert(hasText("Skipped"))
    }

    // After the end only the extension's row changes
    @Test
    fun trying_again_counts_for_the_step() {
        val over = state(step(SetupKind.Extensions, SetupStatus.Waiting, "Skipped 1 of 2 extensions"), isOver = true)
        fun rows(status: InstallStatus) = listOf(row("a", InstallStatus.Installed), row("b", status, "Skipped".takeIf { status == InstallStatus.Skipped }))
        show(SetupProgressInfo(over, rows(InstallStatus.Skipped)))
        control("Extensions and repos").assert(hasText("Skipped 1 of 2 extensions"))
        assertFocused("Done")
        compose.press(Key.DirectionDown, times = 3)
        assertFocused("b")
        control("b").assert(hasText("Skipped. Press OK to try again"))
        ok()
        assertEquals(listOf("again package.b"), calls)

        update(SetupProgressInfo(over, rows(InstallStatus.Installing)))
        control("Extensions and repos").assert(hasText("Working on it"))
        assertFocused("b")
        update(SetupProgressInfo(over, rows(InstallStatus.Installed)))
        control("Extensions and repos").assert(hasText("Done"))
        assertFocused("b")
    }

    @Test
    fun a_cut_connection() {
        val reason = "The phone left. Try again from the phone."
        show(SetupProgressInfo(state(step(SetupKind.Backup, SetupStatus.Waiting)), isReceiving = true))
        update(SetupProgressInfo(state(step(SetupKind.Backup, SetupStatus.Failed, reason), isOver = true, problem = reason)))
        compose.onNodeWithText(reason).assertIsDisplayed()
        control("Your data").assertDoesNotExist()
        assertFocused("Show the code again")
        ok()
        compose.press(Key.DirectionRight)
        assertFocused("Go on without it")
        ok()
        assertEquals(listOf("code", "done"), calls)

        // The phone tries again
        update(SetupProgressInfo(state(step(SetupKind.Backup, SetupStatus.Waiting)), isReceiving = true))
        assertFocused("Your data")
    }

    // endregion
}
