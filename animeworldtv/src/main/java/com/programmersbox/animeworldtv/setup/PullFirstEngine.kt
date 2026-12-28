package com.programmersbox.animeworldtv.setup

import android.content.SharedPreferences
import androidx.core.content.edit
import com.programmersbox.supabaseintegration.client.SupabaseClientProvider
import com.programmersbox.supabaseintegration.migration.MigrationPrefs
import com.programmersbox.supabaseintegration.sync.SchemaOutdatedException
import com.programmersbox.supabaseintegration.sync.SupabaseAppId
import com.programmersbox.supabaseintegration.sync.SyncEngine
import com.programmersbox.supabaseintegration.sync.syncprocessor.SyncProcessor
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** @param table the name of the only one that is affected. Null if it isn't about one. */
data class SyncFailure(val problem: SyncProblem, val table: String? = null)

/**
 * How the sync went since the app started, or since the last sign in.
 *
 * @param lastSync when everything was sent and read, in milliseconds. Null before the first time.
 * @param sending what went wrong when it last sent something
 * @param reading what went wrong when it last read something
 */
data class SyncOutcome(val lastSync: Long? = null, val sending: SyncFailure? = null, val reading: SyncFailure? = null) {
    private val failure get() = reading ?: sending
    val problem get() = failure?.problem
    val table get() = failure?.table
}

/**
 * Sends nothing of a table before it has read it, once for each start of the app, each sign in, each restore and each time that
 * the table is turned on. The app's own sync sends first, and the project takes what is sent without comparing the times. A
 * setup puts rows here that can be older than those of the account.
 *
 * It also sends and reads by itself, because [engine] says nothing when a table fails, and nobody would make up for it.
 */
class PullFirstEngine(
    private val engine: SyncEngine,
    private val clients: SupabaseClientProvider,
    private val appId: SupabaseAppId,
    private val tables: List<SyncProcessor<*, *>>,
    private val migration: MigrationPrefs,
    private val preferences: SharedPreferences,
    private val now: () -> Long = System::currentTimeMillis,
) : SyncEngine by engine {
    /** Where the sync is with the tables of an account, by their names. */
    private class Account(val client: SupabaseClient, val user: String) {
        /** When each was last read. Those without a time must not be sent. */
        val readAt = mutableMapOf<String, Long>()

        /** Still to be read, because it failed, or because nobody was signed in. The next time makes up for it. */
        val owed = mutableSetOf<String>()

        /** Those that can't be read. Only a sync of everything tries them again, or each change would load them anew. */
        val refused = mutableMapOf<String, SyncFailure>()

        /** Those that the project doesn't have. */
        val missing = mutableSetOf<String>()

        /** Whether the app's own sync has moved its time since it last started over. */
        var hasMoved = false

        fun forget(table: String) {
            readAt -= table
            owed -= table
            refused -= table
            missing -= table
        }
    }

    /** Held for as long as something is sent or read. */
    private val oneAtATime = Mutex()
    private var account: Account? = null

    private val _outcome = MutableStateFlow(SyncOutcome())
    val outcome: StateFlow<SyncOutcome> = _outcome.asStateFlow()

    private val user get() = (clients.clientState.value?.auth?.sessionStatus?.value as? SessionStatus.Authenticated)?.session?.user?.id

    /** Before signing in, so that the account gets every row that it doesn't have. */
    suspend fun markEverything() = withoutSending {
        // Of another account, maybe
        _outcome.value = SyncOutcome()
        tables.forEach { it.markAllDirty() }
        // It would do the same later
        migration.markMigrationComplete()
    }

    /**
     * For all that writes older rows. Nothing is sent meanwhile, and everything is read again before the next time. The block
     * hears which of the tables that are on were read since the last time.
     *
     * @param onWait runs first if something is being sent or read, which can take minutes
     */
    suspend fun <T> withoutSending(onWait: () -> Unit = {}, block: suspend (tablesRead: Set<String>) -> T): T {
        if (oneAtATime.isLocked) onWait()
        return oneAtATime.withLock {
            val last = account?.takeIf { it.client == clients.clientState.value && it.user == user }
            val tablesRead = enabled().map { it.tableName }.filterTo(mutableSetOf()) { it in last?.readAt.orEmpty() }
            account = null
            block(tablesRead)
        }
    }

    /** Throws if anything goes wrong. */
    suspend fun firstSync() = oneAtATime.withLock { sync(checkNotNull(signedIn())) }

    /** The same, if somebody is signed in. */
    suspend fun catchUp() = oneAtATime.withLock { signedIn()?.let { sync(it) } ?: Unit }

    /** How many changes the project doesn't have yet. */
    suspend fun countUnsent(): Int = enabled().sumOf { it.observeDirtyItems().first() }

    private suspend fun sync(account: Account) {
        // Whoever asks for this wants to know about them
        account.refused.clear()
        account.missing.clear()
        val failure = readNewAndSend(account) ?: return
        throw if (problemOf(failure) == SyncProblem.Outdated) SchemaOutdatedException(failure) else failure
    }

    /** Says nothing when single tables fail: reading comes after this, and works without them. */
    override suspend fun pushLocalChanges() = oneAtATime.withLock {
        // It sends nothing then either
        signedIn()?.let { readNewAndSend(it) }
        Unit
    }

    /**
     * Reads what is new since each table was last read, and also those that missed something. [since] is one time for all of
     * them, and it is moved without knowing whether each was read. It only counts when it starts over, which is after each time
     * without a session.
     */
    override suspend fun pullRemoteChanges(since: Long, tables: Set<String>?) = oneAtATime.withLock {
        val account = signedIn()
        if (account == null) {
            // Whoever asked takes it for done
            this.account?.let { last ->
                last.owed += enabled().map { it.tableName }
                last.hasMoved = true
            }
            return@withLock
        }
        // Until it has moved it is 0 with each try, and what was read a moment ago needn't be read again
        if (since == 0L && account.hasMoved) {
            account.readAt.replaceAll { _, _ -> 0 }
            account.hasMoved = false
        }
        val enabled = enabled()
        val wanted = enabled.filter { tables == null || it.tableName in tables }
        // It can be about a table that is off
        if (wanted.isEmpty()) return@withLock
        account.owed += wanted.map { it.tableName }
        val new = enabled.filter { it.tableName !in account.readAt }
        val reading = noting({ copy(reading = it) }) { read(account, enabled.filter { it.tableName in account.owed }) }
        val sending = noting({ copy(sending = it) }) { send(account, new) }
        note(account, enabled, reading.first, sending.first ?: _outcome.value.sending, hasReadAll = true)
        // The others would only say the same again
        reading.again?.let { throw it }
        account.hasMoved = true
    }

    override suspend fun fullSync() {
        pushLocalChanges()
        pullRemoteChanges(since = 0)
    }

    /** Null if nobody is. */
    private suspend fun signedIn(): Account? {
        val client = clients.clientState.value ?: return null
        val user = user ?: return null
        account?.takeIf { it.client == client && it.user == user }?.let { return it }
        if (preferences.getString(OWNER, null) != user) {
            // They were meant for the rows of whoever was signed in before
            tables.forEach { it.dropDeletions() }
            // Before anything is sent. If only this got lost, the next start would drop what was deleted since.
            withContext(Dispatchers.IO) { preferences.edit(commit = true) { putString(OWNER, user) } }
        }
        return Account(client, user).also { account = it }
    }

    private suspend fun <T> SyncProcessor<T, *>.dropDeletions() = getDirtyItems().filter(::isLocalDeleted).forEach { deleteLocal(it) }

    private suspend fun enabled() = tables.filter { it.isBackupEnabled() }

    /** Returns what went wrong with a table, if anything. */
    private suspend fun readNewAndSend(account: Account): Exception? {
        val enabled = enabled()
        // Those that are off miss what others change from now on
        (tables - enabled.toSet()).forEach { account.forget(it.tableName) }
        val new = enabled.filter { it.tableName !in account.readAt && it.tableName !in account.refused && it.tableName !in account.missing }
        account.owed += new.map { it.tableName }
        val reading = noting({ copy(reading = it) }) { read(account, new) }
        val sending = noting({ copy(sending = it) }) { send(account, enabled) }
        note(account, enabled, if (new.isEmpty()) _outcome.value.reading else reading.first, sending.first, hasReadAll = new.size == enabled.size)
        return reading.error ?: sending.error
    }

    private suspend fun read(account: Account, tables: List<SyncProcessor<*, *>>) = eachOf(tables) {
        val name = it.tableName
        val start = now()
        try {
            it.pull(account.client, account.user, appId.value, account.readAt[name] ?: 0)
            // While the app is in the background there is no session. The project then answers as if it had no rows.
            if (clients.clientState.value != account.client || user != account.user) throw SignedOutException()
        } catch (e: Exception) {
            if (!e.concernsAll && !e.canHelpAgain) {
                account.owed -= name
                if (e.isMissingTable) account.missing += name else account.refused[name] = SyncFailure(problemOf(e), name)
            }
            throw e
        }
        account.forget(name)
        account.readAt[name] = start
    }

    /** Only those that were read. */
    private suspend fun send(account: Account, tables: List<SyncProcessor<*, *>>) =
        eachOf(tables.filter { it.tableName in account.readAt }) { it.push(account.client, account.user, appId.value) }

    /** What went wrong with single tables: the [first] of all with its [error], and one that is worth [again]. */
    private class Failures(val first: SyncFailure?, val error: Exception?, val again: Exception?)

    /** Goes on with the others when something is wrong with one. */
    private inline fun eachOf(tables: List<SyncProcessor<*, *>>, action: (SyncProcessor<*, *>) -> Unit): Failures {
        val errors = mutableListOf<Pair<String, Exception>>()
        tables.forEach {
            try {
                action(it)
            } catch (e: Exception) {
                if (e.concernsAll) throw e
                // The app's own sync skips such a table too
                if (!e.isMissingTable) errors += it.tableName to e
            }
        }
        val first = errors.firstOrNull()
        return Failures(first?.let { (table, e) -> SyncFailure(problemOf(e), table) }, first?.second, errors.find { it.second.canHelpAgain }?.second)
    }

    /** Notes what ends all of [sync]. */
    private inline fun <T> noting(change: SyncOutcome.(SyncFailure) -> SyncOutcome, sync: () -> T): T = try {
        sync()
    } catch (e: Exception) {
        if (e !is SignedOutException && (e !is CancellationException || e is TimeoutCancellationException)) {
            _outcome.update { it.change(SyncFailure(problemOf(e))) }
        }
        throw e
    }

    /** @param hasReadAll whether it asked for all that is new, and not only sent something */
    private fun note(
        account: Account, enabled: List<SyncProcessor<*, *>>, reading: SyncFailure?, sending: SyncFailure?, hasReadAll: Boolean,
    ) = _outcome.update { before ->
        val isEmpty = enabled.isNotEmpty() && enabled.all { it.tableName in account.missing }
        val failure = account.refused.values.firstOrNull() ?: reading ?: SyncFailure(SyncProblem.NoTables).takeIf { isEmpty }
        val isComplete = hasReadAll && enabled.isNotEmpty() && account.owed.isEmpty() && failure == null && sending == null
        SyncOutcome(if (isComplete) now() else before.lastSync, sending, failure)
    }
}

/** Whose rows are on this TV. */
private const val OWNER = "owner"

private class SignedOutException : Exception()

/** The other tables would only fail too. */
private val Exception.concernsAll get() = this is CancellationException || this is IOException || this is SignedOutException

private val Exception.isMissingTable get() = this is PostgrestRestException && code in MISSING_TABLE

/** Whether the project can say something else a moment later. */
private val Exception.canHelpAgain
    get() = this is RestException && (statusCode in listOf(408, 429) || statusCode >= 500 || statusCode == 401 && !isRefusal)

/** Nobody may, as opposed to a session that has run out. */
private val RestException.isRefusal get() = this is PostgrestRestException && code == "42501"
