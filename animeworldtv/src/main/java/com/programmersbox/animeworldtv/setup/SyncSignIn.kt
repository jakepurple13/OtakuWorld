package com.programmersbox.animeworldtv.setup

import android.util.Log
import com.programmersbox.anime.shared.link.LinkSync
import com.programmersbox.supabaseintegration.client.SupabaseClientProvider
import com.programmersbox.supabaseintegration.credentials.CredentialManager
import com.programmersbox.supabaseintegration.credentials.CredentialSignIn
import com.programmersbox.supabaseintegration.credentials.CredentialSignInResult
import com.programmersbox.supabaseintegration.credentials.PasskeyRegistrationResult
import com.programmersbox.supabaseintegration.credentials.SupabaseCredentials
import com.programmersbox.supabaseintegration.sync.SyncConfig
import com.programmersbox.supabaseintegration.sync.SyncConfigRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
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

private const val MAX_TEXT = 2_000
private val SIGN_IN_TIME = 30.seconds
private val SYNC_TIME = 5.minutes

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

/** Signs this TV in to the sync account of a phone. */
class SyncSignIn(
    private val credentials: CredentialManager,
    private val clients: SupabaseClientProvider,
    private val config: SyncConfigRepository,
    private val engine: PullFirstEngine,
) {
    /**
     * Null, or what went wrong. After [WRONG_PASSWORD] it can be called again with another password.
     *
     * Doesn't use the app's `AuthManager` for this: that one keeps what a project answers, which can be anything.
     */
    suspend fun signIn(sync: LinkSync): String? {
        // The password must not be around any longer than this
        val problem = try {
            open(sync)
        } catch (e: Exception) {
            problemOf(e)
        }
        if (problem != null) {
            // What was restored has to get along with the account that the TV keeps
            catchUp()
            return problem
        }
        return sync { engine.firstSync() }
    }

    /** See [PullFirstEngine.withoutSending]. */
    suspend fun withoutSending(restore: suspend () -> Unit) = engine.withoutSending(restore)

    /** After a restore without a sign in. Does nothing if nobody is signed in. */
    suspend fun catchUp() {
        sync { engine.catchUp() }
    }

    private suspend fun sync(action: suspend () -> Unit): String? = try {
        withTimeout(SYNC_TIME) { action() }
        null
    } catch (e: Exception) {
        problemOf(e)
        // It will say the same the next time
        val isRefused = e is PostgrestRestException && e.statusCode in 400..499 && e.statusCode !in listOf(401, 408, 429)
        if (isRefused) WRONG_TABLES else NOT_SYNCED
    }

    /** Returns what went wrong. Without its message, which can hold what the project answered. */
    private suspend fun problemOf(e: Exception): String {
        // Not if only the time ran out
        currentCoroutineContext().ensureActive()
        if (e is CancellationException && e !is TimeoutCancellationException) throw e
        Log.w(TAG, "Failed: ${e::class.simpleName}")
        return when {
            e is AuthRestException && e.error in listOf("invalid_credentials", "invalid_grant") -> WRONG_PASSWORD
            e is AuthRestException && e.error == "email_not_confirmed" -> NOT_CONFIRMED
            e is AuthRestException && e.error == "captcha_failed" -> CAPTCHA
            e is RestException && e.statusCode == 429 -> TOO_OFTEN
            e is RestException && e.statusCode >= 500 -> NO_CONNECTION
            e is IOException || e is TimeoutCancellationException -> NO_CONNECTION
            else -> NOT_ACCEPTED
        }
    }

    private suspend fun open(sync: LinkSync): String? {
        val project = sync.project() ?: return NOT_USABLE
        if (credentials == NoKeyStore) return NOT_KEPT
        val before = credentials.getCredentials()
        // The saved ones have no client yet if the app has just started
        val old = before?.let { withTimeout(SIGN_IN_TIME) { clients.clientState.first { it != null } } }
        val session = old?.session()
        if (session != null) {
            val isSame = before.projectUrl.trimEnd('/') == project.projectUrl && session.user?.email.equals(sync.email, ignoreCase = true)
            if (!isSame) return OTHER_ACCOUNT
            if (old.auth.sessionStatus.value is SessionStatus.Authenticated) return null
        }
        val client = if (old != null && before == project) old else replaceProject(project, old)
        config.save(sync.config())
        // What came from the phone isn't marked, because the phone's account has it. This may be another one.
        engine.markEverything()
        withTimeout(SIGN_IN_TIME) {
            client.auth.signInWith(Email) {
                email = sync.email
                password = sync.password
            }
        }
        return null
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

    private fun LinkSync.project(): SupabaseCredentials? {
        val url = projectUrl.trim().trimEnd('/')
        val port = url.removePrefix("https://").substringBefore('/').substringAfter(':', "443").toIntOrNull()
        val isUsable = listOf(url, anonKey, email, password).all { it.length <= MAX_TEXT } &&
            PROJECT_URL.matches(url) && port in 1..65_535 && API_PATHS.none { it in url } && PROJECT_KEY.matches(anonKey)
        return if (isUsable) SupabaseCredentials(url, anonKey) else null
    }

    private fun LinkSync.config(): SyncConfig {
        val day = 24 * 60 * 60_000L
        val longest = maxBackoffMs.coerceIn(1_000, day)
        return SyncConfig(pollIntervalMs.coerceIn(60_000, day), maxRetries.coerceIn(1, 20), initialBackoffMs.coerceIn(1_000, longest), longest)
    }
}

/** A TV has no store for passwords that the user would look into. */
object NoCredentialSignIn : CredentialSignIn {
    override val isSupported = false
    override suspend fun signInWithSavedPassword(context: Any?) = CredentialSignInResult.NoCredentials
    override suspend fun registerPasskey(challengeId: String, creationOptionsJson: String, context: Any?) =
        PasskeyRegistrationResult.Error("Not available on a TV")
}
