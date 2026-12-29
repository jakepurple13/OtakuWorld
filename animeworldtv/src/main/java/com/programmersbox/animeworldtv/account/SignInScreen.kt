package com.programmersbox.animeworldtv.account

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.setup.SyncAccount
import com.programmersbox.animeworldtv.setup.SyncSignIn
import com.programmersbox.animeworldtv.setup.isProjectAddress
import com.programmersbox.animeworldtv.setup.isProjectKey
import com.programmersbox.animeworldtv.ui.TvTextPanel
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

/** Signing in to sync with the remote. */
@Serializable
data object SignInKey : NavKey

private const val EMPTY = "Not typed yet"

internal enum class SignInField(val title: String, val hint: String, val keyboard: KeyboardType) {
    Address("Project address", "In Supabase: Project Settings, Data API. It looks like https://name.supabase.co.", KeyboardType.Uri),

    // Uri, because no keyboard corrects one
    Key("Project key", "In Supabase: Project Settings, API Keys. The publishable or “anon” key, never the secret one.", KeyboardType.Uri),
    Email("Email address", "Of the account in your sync project, or of the one to create", KeyboardType.Email),
    Password("Password", "Isn't kept on this TV", KeyboardType.Password),
}

internal class SignInActions(
    val check: (url: String, key: String) -> Unit,
    val signIn: (url: String, key: String, email: String, password: String) -> Unit,
    val createAccount: (url: String, key: String, email: String, password: String) -> Unit,
    /** After each change of a field. */
    val onChange: () -> Unit,
)

@Composable
fun SignInScreen(signIn: SyncSignIn = koinInject(), work: AccountWork = koinInject()) {
    val navActions = LocalNavActions.current
    val account = signIn.rememberAccount()
    val state by work.state.collectAsStateWithLifecycle()
    // Not the answer from the last time
    LaunchedEffect(work) { work.forgetLast() }
    LaunchedEffect(account) {
        // Not back: the user can be on another page by then. Below is how the sync is.
        if (account is SyncAccount.SignedIn) navActions.remove(SignInKey)
    }
    var saved by remember { mutableStateOf<SavedProject?>(null) }
    LaunchedEffect(signIn) { saved = signIn.savedProject().let { SavedProject(it?.projectUrl.orEmpty(), it?.anonKey.orEmpty()) } }
    val email = (account as? SyncAccount.Expired)?.email
    SignInContent(
        saved = saved?.takeIf { account != null }?.copy(email = email.orEmpty()),
        state = state,
        actions = SignInActions(work::check, work::signIn, work::createAccount, work::forgetLast),
    )
}

/** What the TV still knows of the last sign in. */
internal data class SavedProject(val url: String = "", val key: String = "", val email: String = "")

/** @param saved null until it is known */
@Composable
internal fun SignInContent(saved: SavedProject?, state: AccountWorkState, actions: SignInActions) {
    // Null as long as the user didn't type it
    var typedUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var typedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var typedEmail by rememberSaveable { mutableStateOf<String?>(null) }
    // Never saved, so it is gone with the page
    var password by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<SignInField?>(null) }

    val url = typedUrl ?: saved?.url.orEmpty()
    val key = typedKey ?: saved?.key.orEmpty()
    val email = typedEmail ?: saved?.email.orEmpty()

    fun value(field: SignInField) = when (field) {
        SignInField.Address -> url
        SignInField.Key -> key
        SignInField.Email -> email
        SignInField.Password -> password
    }

    fun set(field: SignInField, text: String): String? {
        val problem = when (field) {
            SignInField.Address -> "This can't be the address of a project".takeUnless { isProjectAddress(text) }
            SignInField.Key -> "This can't be a key: it has only letters, digits, dots, dashes and underscores".takeUnless { isProjectKey(text) }
            SignInField.Email -> "This isn't an email address".takeUnless { '@' in text.drop(1).dropLast(1) && ' ' !in text }
            SignInField.Password -> "Type the password".takeIf { text.isEmpty() }
        }
        if (problem != null) return problem
        when (field) {
            SignInField.Address -> typedUrl = text
            SignInField.Key -> typedKey = text
            SignInField.Email -> typedEmail = text
            SignInField.Password -> password = text
        }
        actions.onChange()
        return null
    }

    fun field(field: SignInField, shown: String = value(field)) = OpenRow(
        key = field.name,
        title = field.title,
        detail = field.hint.takeIf { shown.isEmpty() },
        icon = when (field) {
            SignInField.Address -> Icons.Default.Link
            SignInField.Key -> Icons.Default.Key
            SignInField.Email -> Icons.Default.Email
            SignInField.Password -> Icons.Default.Password
        },
        value = shown.ifEmpty { EMPTY },
    ) { editing = field }

    val hasProject = url.isNotEmpty() && key.isNotEmpty()
    val hasAll = hasProject && email.isNotEmpty() && password.isNotEmpty()

    /** What came of [task], and before that what it needs or does. */
    fun answer(task: AccountTask, before: String, good: String? = null) =
        if (state.last == task) state.problem?.text ?: good else before

    AccountPage(
        title = "Sign in to sync",
        text = "A linked device can type for you: AnimeWorld on it offers that while one of these is open.",
        rows = if (saved == null) emptyList() else listOf(
            field(SignInField.Address),
            field(SignInField.Key, shown = shortKey(key)),
            OpenRow(
                key = "check",
                title = "Test connection",
                detail = answer(
                    AccountTask.Check,
                    before = if (hasProject) "Tries the address and the key. Stores nothing." else "Type the address and the key first",
                    good = "Your sync project answers. Go on with the account.",
                ),
                icon = Icons.Default.NetworkCheck,
                enabled = hasProject,
                busy = state.running == AccountTask.Check,
                announces = state.concerns(AccountTask.Check),
            ) { actions.check(url, key) },
            field(SignInField.Email),
            field(SignInField.Password, shown = if (password.isEmpty()) "" else "••••••••"),
            OpenRow(
                key = "signIn",
                title = "Sign in",
                detail = answer(AccountTask.SignIn, before = if (hasAll) "With an account that exists" else "Fill in all four first"),
                icon = Icons.AutoMirrored.Filled.Login,
                enabled = hasAll,
                busy = state.running == AccountTask.SignIn,
                announces = state.concerns(AccountTask.SignIn),
            ) { actions.signIn(url, key, email, password) },
            OpenRow(
                key = "create",
                title = "Create account",
                detail = answer(AccountTask.CreateAccount, before = if (hasAll) "A new one in your sync project" else "Fill in all four first"),
                icon = Icons.Default.PersonAdd,
                enabled = hasAll,
                busy = state.running == AccountTask.CreateAccount,
                announces = state.concerns(AccountTask.CreateAccount),
            ) { actions.createAccount(url, key, email, password) },
        ),
    ) {
        val field = editing
        TvTextPanel(
            visible = field != null,
            title = field?.title.orEmpty(),
            subtitle = field?.hint,
            initial = field?.let(::value).orEmpty(),
            button = "OK",
            singleLine = true,
            keyboard = field?.keyboard ?: KeyboardType.Text,
            onDone = { text -> field?.let { set(it, text) } },
            onDismiss = { editing = null },
        )
    }
}

private fun AccountWorkState.concerns(task: AccountTask) = running == task || last == task

/** Enough to tell two keys apart. All new ones begin the same. */
private fun shortKey(key: String) = if (key.length <= 16) key else "${key.take(4)}…${key.takeLast(6)}"
