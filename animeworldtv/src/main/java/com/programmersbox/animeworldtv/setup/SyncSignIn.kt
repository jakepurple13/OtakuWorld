package com.programmersbox.animeworldtv.setup

import android.util.Log
import com.programmersbox.anime.shared.link.LinkSync
import com.programmersbox.supabaseintegration.client.SupabaseClientEngine
import com.programmersbox.supabaseintegration.client.SupabaseClientProvider
import com.programmersbox.supabaseintegration.credentials.CredentialManager
import com.programmersbox.supabaseintegration.credentials.CredentialSignIn
import com.programmersbox.supabaseintegration.credentials.CredentialSignInResult
import com.programmersbox.supabaseintegration.credentials.PasskeyRegistrationResult
import com.programmersbox.supabaseintegration.credentials.SupabaseCredentials
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import com.programmersbox.supabaseintegration.sync.SchemaOutdatedException
import com.programmersbox.supabaseintegration.sync.SyncConfig
import com.programmersbox.supabaseintegration.sync.SyncConfigRepository
import dev.jordond.connectivity.Connectivity
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SyncSignIn"

internal const val WRONG_PASSWORD = "Wrong email or password"
private const val OTHER_ACCOUNT = "This TV is signed in to another sync account and keeps it."
private const val NO_CONNECTION = "Couldn't reach your sync project. Check the TV's internet and try again."
private const val NOT_KEPT = "This TV can't keep a sign in safely, so it can't sync."
private const val NOT_USABLE = "The address or key of your sync project can't be used on the TV."
private const val NOT_ACCEPTED = "Your sync project didn't accept the TV. Check its address and key on the phone."
private const val TOO_OFTEN = "Your sync project had too many tries. Wait a while and try again."
private const val NOT_CONFIRMED = "The email address of this account isn't confirmed yet. Look for the message from your sync project."
private const val CAPTCHA = "Your sync project asks for a captcha, which a TV can't show."
private const val NOT_SYNCED = "The TV is signed in, but couldn't sync yet. It tries again, at the latest when the app starts again."
private const val WRONG_TABLES = "The TV is signed in, but can't use the tables of your sync project. Check them on the phone."

/** [SyncProblem.text] tells what to do on the TV, but here the user holds the phone. */
private val SyncProblem.onPhone
    get() = when (this) {
        SyncProblem.WrongPassword -> WRONG_PASSWORD
        SyncProblem.NotConfirmed -> NOT_CONFIRMED
        SyncProblem.Captcha -> CAPTCHA
        SyncProblem.TooOften -> TOO_OFTEN
        SyncProblem.NoAnswer, SyncProblem.NoNetwork -> NO_CONNECTION
        SyncProblem.NotUsable -> NOT_USABLE
        SyncProblem.NotKept -> NOT_KEPT
        SyncProblem.OtherAccount -> OTHER_ACCOUNT
        else -> NOT_ACCEPTED
    }

private const val MAX_TEXT = 2_000
private val SIGN_IN_TIME = 30.seconds
private val SIGN_OUT_TIME = 10.seconds
private val SYNC_TIME = 5.minutes
private val READ_TIME = 3.seconds

/** What [SyncConfig] may have: from a minute to a day between two looks for changes. */
internal val PollMillis = 60_000L..24 * 60 * 60_000L
internal val Tries = 1..20

/**
 * [NoKeyStore] if the real one can't be made, because the key store of this TV can't be read. Nearly everything in the app
 * needs one, and must work without the sync too. So one that can't read what it saved has no credentials.
 */
internal fun credentialManager(create: () -> CredentialManager): CredentialManager = try {
    ReadableCredentials(create())
} catch (e: Exception) {
    Log.e(TAG, "No key store: ${e::class.simpleName}")
    NoKeyStore
}

/** The app's sync reads [saved] where nobody would catch what it throws, which would end the app at each start. */
private class ReadableCredentials(private val saved: CredentialManager) : CredentialManager by saved {
    /** Reading ends when it fails, and saving can make it good again. */
    private val saves = MutableStateFlow(0)

    override fun hasCredentials() = saved.hasCredentials().retryWhen { e, _ ->
        logUnreadable(e)
        val before = saves.value
        emit(false)
        saves.first { it != before }
        true
    }

    override suspend fun getCredentials() = try {
        saved.getCredentials()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logUnreadable(e)
        null
    }

    override suspend fun saveCredentials(credentials: SupabaseCredentials) {
        saved.saveCredentials(credentials)
        saves.update { it + 1 }
    }

    private fun logUnreadable(e: Throwable) = Log.e(TAG, "The saved credentials can't be read: ${e::class.simpleName}")
}

/** Nobody is signed in, and nobody can be. */
internal object NoKeyStore : CredentialManager {
    override fun hasCredentials() = flowOf(false)
    override suspend fun getCredentials() = null
    override suspend fun saveCredentials(credentials: SupabaseCredentials) = error("No key store")
    override suspend fun clearCredentials() = Unit
}

/** Nothing but a host, and a path for those who host it themselves. */
private val PROJECT_URL = Regex("https://[A-Za-z0-9.-]*[A-Za-z0-9](:[0-9]{1,5})?(/[A-Za-z0-9._~-]+)*")
private val PROJECT_KEY = Regex("[A-Za-z0-9._-]+")

/** The library refuses an address with these, which would end the app on each start once it is saved. */
private val API_PATHS = listOf("realtime/v1", "auth/v1", "storage/v1", "rest/v1")

/** Whether this TV has a sync account. */
sealed interface SyncAccount {
    data object SignedOut : SyncAccount

    /** The session is being read or renewed. */
    data object Checking : SyncAccount
    data class SignedIn(val email: String?) : SyncAccount

    /** The session couldn't be renewed. */
    data class Expired(val email: String?) : SyncAccount
}

/** Signs this TV in to a sync account, the one of a phone or one that was typed. */
class SyncSignIn(
    private val credentials: CredentialManager,
    private val clients: SupabaseClientProvider,
    private val config: SyncConfigRepository,
    private val engine: PullFirstEngine,
    private val online: ConnectivityMonitor,
    private val httpEngine: SupabaseClientEngine,
) {
    /** A phone and the remote can both sign in. */
    private val oneAtATime = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    val account: Flow<SyncAccount> = combine(credentials.hasCredentials(), clients.clientState, ::Pair)
        .flatMapLatest { (hasProject, client) ->
            when {
                !hasProject -> flowOf(SyncAccount.SignedOut)
                client == null -> flowOf(SyncAccount.Checking)
                else -> client.auth.sessionStatus.map { status ->
                    when (status) {
                        is SessionStatus.Authenticated -> SyncAccount.SignedIn(status.session.user?.email)
                        is SessionStatus.RefreshFailure -> SyncAccount.Expired(client.session()?.user?.email)
                        is SessionStatus.NotAuthenticated -> SyncAccount.SignedOut
                        is SessionStatus.Initializing -> SyncAccount.Checking
                    }
                }
            }
        }
        .distinctUntilChanged()

    /**
     * Null, or what went wrong. After [WRONG_PASSWORD] it can be called again with another password.
     *
     * Doesn't use the app's `AuthManager` for this: that one keeps what a project answers, which can be anything.
     */
    suspend fun signIn(sync: LinkSync): String? {
        val problem = trying {
            // The password must not be around any longer than this
            open(sync.project(), sync.email, sync.password, sync.config()) { signIn(sync.email, sync.password) }
        }
        if (problem != null) {
            // What was restored has to get along with the account that the TV keeps
            catchUp()
            return problem.onPhone
        }
        return sync { engine.firstSync() }
    }

    /** See [PullFirstEngine.withoutSending]. Reads the account first, as far as that doesn't take long. */
    suspend fun withoutSending(onWait: () -> Unit = {}, restore: suspend (tablesRead: Set<String>) -> Unit) {
        // Forgets what was read, or it would only read the tables that it never has. Another device can have changed them since.
        engine.withoutSending(onWait) { }
        coroutineScope {
            val reading = launch { catchUp() }
            // Not a limit around it, which the engine would take for a project that doesn't answer
            withTimeoutOrNull(READ_TIME) { reading.join() } ?: reading.cancelAndJoin()
        }
        engine.withoutSending(onWait, restore)
    }

    /** After a restore without a sign in. Does nothing if nobody is signed in. */
    suspend fun catchUp() {
        sync { engine.catchUp() }
    }

    private suspend fun sync(action: suspend () -> Unit): String? {
        var isRefused = false
        val problem = trying {
            try {
                withTimeout(SYNC_TIME) { action() }
            } catch (e: Exception) {
                // It will say the same the next time
                isRefused = e is SchemaOutdatedException ||
                    e is PostgrestRestException && e.statusCode in 400..499 && e.statusCode !in listOf(401, 408, 429)
                throw e
            }
            null
        }
        return if (problem == null) null else if (isRefused) WRONG_TABLES else NOT_SYNCED
    }

    // region With the remote

    /** The project that this TV used last, also when it is signed out. */
    suspend fun savedProject(): SupabaseCredentials? = credentials.getCredentials()

    /** Null if the project answers and has what the sync needs. Stores nothing. */
    suspend fun check(url: String, key: String): SyncProblem? = trying {
        val project = typedProject(url, key) ?: return@trying SyncProblem.NotUsable
        val client = createSupabaseClient(project.projectUrl, project.anonKey) {
            this@SyncSignIn.httpEngine.engine?.let { httpEngine = it }
            install(Postgrest)
        }
        try {
            // Without an account it shows no rows, but says if something is missing
            withTimeout(SIGN_IN_TIME) { client.postgrest["favorite_items"].select(Columns.raw("app")) { limit(1) } }
        } catch (e: PostgrestRestException) {
            // The key is right, and the table is only for those who are signed in
            if (e.code != "42501") throw e
        } finally {
            client.close()
        }
        null
    }

    /** Null, or what went wrong. The caller has to start the first sync. */
    suspend fun signIn(url: String, key: String, email: String, password: String): SyncProblem? = trying {
        open(typedProject(url, key), email, password, config = null) { signIn(email, password) }
    }

    /** As [signIn], for a new account. */
    suspend fun createAccount(url: String, key: String, email: String, password: String): SyncProblem? = trying {
        open(typedProject(url, key), email, password, config = null) {
            auth.signUpWith(Email) {
                this.email = email
                this.password = password
            }
            if (auth.currentSessionOrNull() == null) SyncProblem.ConfirmFirst else null
        }
    }

    /** Only on this TV, where all data stays. Works without the project too. */
    suspend fun signOut(): Unit = oneAtATime.withLock {
        val auth = clients.clientState.value?.auth ?: return
        trying {
            withTimeout(SIGN_OUT_TIME) { auth.signOut(SignOutScope.LOCAL) }
            null
        }
        auth.clearSession()
    }

    /** See [PullFirstEngine.countUnsent]. */
    suspend fun countUnsent() = engine.countUnsent()

    // endregion

    /** Null, what [action] says, or why it failed. */
    private suspend fun trying(action: suspend () -> SyncProblem?): SyncProblem? = try {
        action()
    } catch (e: Exception) {
        // Not if only the time ran out
        currentCoroutineContext().ensureActive()
        if (e is CancellationException && e !is TimeoutCancellationException) throw e
        // Without its message, which can hold what the project answered
        Log.w(TAG, "Failed: ${e::class.simpleName}")
        val problem = problemOf(e)
        if (problem == SyncProblem.NoAnswer && online.isOnline.value == Connectivity.Status.Disconnected) SyncProblem.NoNetwork else problem
    }

    private suspend fun SupabaseClient.signIn(email: String, password: String): SyncProblem? {
        auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
        return null
    }

    /**
     * @param project null if it can't be used
     * @param config null leaves the stored one
     * @param enter gets the session
     */
    private suspend fun open(
        project: SupabaseCredentials?,
        email: String,
        password: String,
        config: SyncConfig?,
        enter: suspend SupabaseClient.() -> SyncProblem?,
    ): SyncProblem? = oneAtATime.withLock {
        if (project == null || email.length > MAX_TEXT || password.length > MAX_TEXT) return SyncProblem.NotUsable
        if (credentials == NoKeyStore) return SyncProblem.NotKept
        val before = credentials.getCredentials()
        // The saved ones have no client yet if the app has just started
        val old = before?.let { withTimeout(SIGN_IN_TIME) { clients.clientState.first { it != null } } }
        val session = old?.session()
        if (session != null) {
            val isSame = before.projectUrl.trimEnd('/') == project.projectUrl && session.user?.email.equals(email, ignoreCase = true)
            if (!isSame) return SyncProblem.OtherAccount
            if (old.auth.sessionStatus.value is SessionStatus.Authenticated) return null
        }
        val client = if (old != null && before == project) old else replaceProject(project, old)
        if (config != null) this.config.save(config)
        // What was sent before isn't marked. This may be another account.
        engine.markEverything()
        withTimeout(SIGN_IN_TIME) { client.enter() }
    }

    /** Also the one that couldn't be renewed, for example without a connection. */
    private suspend fun SupabaseClient.session(): UserSession? {
        withTimeoutOrNull(SIGN_IN_TIME) { auth.awaitInitialization() }
        return auth.currentSessionOrNull() ?: try {
            auth.sessionManager.loadSession()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // There is none
            null
        }
    }

    /** The provider makes a client when it hears of new credentials, but not when they only change. */
    private suspend fun replaceProject(project: SupabaseCredentials, old: SupabaseClient?): SupabaseClient = withTimeout(SIGN_IN_TIME) {
        if (old != null) {
            credentials.clearCredentials()
            clients.clientState.first { it == null }
            old.close()
        }
        credentials.saveCredentials(project)
        clients.clientState.first { it != null }!!
    }

    private fun LinkSync.project() = usableProject(projectUrl, anonKey)

    private fun typedProject(url: String, key: String) = usableProject(typedAddress(url), key.trim())

    private fun LinkSync.config(): SyncConfig {
        val longest = maxBackoffMs.coerceIn(1_000, PollMillis.last)
        return SyncConfig(pollIntervalMs.coerceIn(PollMillis), maxRetries.coerceIn(Tries), initialBackoffMs.coerceIn(1_000, longest), longest)
    }
}

/** Nobody types that with a remote if they don't have to. */
private fun typedAddress(text: String) = text.trim().let { if ("://" in it) it else "https://$it" }

/** Whether [text] can be the address of a project. */
internal fun isProjectAddress(text: String) = usableProject(typedAddress(text), anonKey = "key") != null

/** Whether [text] can be the key of a project. */
internal fun isProjectKey(text: String) = usableProject("https://name.supabase.co", text.trim()) != null

/** Null if the library couldn't use it, or shouldn't. */
private fun usableProject(projectUrl: String, anonKey: String): SupabaseCredentials? {
    val url = projectUrl.trim().trimEnd('/')
    val port = url.removePrefix("https://").substringBefore('/').substringAfter(':', "443").toIntOrNull()
    val isUsable = listOf(url, anonKey).all { it.length <= MAX_TEXT } &&
        PROJECT_URL.matches(url) && port in 1..65_535 && API_PATHS.none { it in url } && PROJECT_KEY.matches(anonKey)
    return if (isUsable) SupabaseCredentials(url, anonKey) else null
}

/** A TV has no store for passwords that the user would look into. */
object NoCredentialSignIn : CredentialSignIn {
    override val isSupported = false
    override suspend fun signInWithSavedPassword(context: Any?) = CredentialSignInResult.NoCredentials
    override suspend fun registerPasskey(challengeId: String, creationOptionsJson: String, context: Any?) =
        PasskeyRegistrationResult.Error("Not available on a TV")
}
