package com.programmersbox.animeworldtv.setup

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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * How the sync went since the app started, or since the last sign in.
 *
 * @param lastSync when everything was sent and read, in milliseconds. Null before the first time.
 * @param sending what went wrong when it last sent something
 * @param reading what went wrong when it last read something
 */
data class SyncOutcome(val lastSync: Long? = null, val sending: SyncProblem? = null, val reading: SyncProblem? = null) {
    val problem get() = reading ?: sending
}

/**
 * Sends nothing before it has read everything, once for each start of the app, each sign in, each restore and each table that
 * is turned on. The app's own sync sends first, and the project takes what is sent without comparing the times. A setup puts
 * rows here that can be older than those of the account.
 *
 * It also sends and reads by itself, because [engine] says nothing when a table fails.
 */
class PullFirstEngine(
    private val engine: SyncEngine,
    private val clients: SupabaseClientProvider,
    private val appId: SupabaseAppId,
    private val tables: List<SyncProcessor<*, *>>,
    private val migration: MigrationPrefs,
    private val now: () -> Long = System::currentTimeMillis,
) : SyncEngine by engine {
    /** What was read of whom. */
    private class Read(val client: SupabaseClient, val user: String, val tables: Set<String>)

    /** Held for as long as something is sent. */
    private val oneAtATime = Mutex()
    private var read: Read? = null

    private val _outcome = MutableStateFlow(SyncOutcome())
    val outcome: StateFlow<SyncOutcome> = _outcome.asStateFlow()

    private val session get() = clients.clientState.value?.auth?.sessionStatus?.value as? SessionStatus.Authenticated

    /** Before signing in, so that the account gets every row that it doesn't have. */
    suspend fun markEverything() = withoutSending {
        // Of another account, maybe
        _outcome.value = SyncOutcome()
        tables.forEach { it.markAllDirty() }
        // It would do the same later
        migration.markMigrationComplete()
    }

    /** For all that writes older rows. Nothing is sent meanwhile, and everything is read again before the next time. */
    suspend fun <T> withoutSending(block: suspend () -> T): T = oneAtATime.withLock {
        read = null
        block()
    }

    /** Throws if anything goes wrong. */
    suspend fun firstSync() = noted(::afterBoth) { oneAtATime.withLock { readAndSend() } }

    /** The same, if somebody is signed in. */
    suspend fun catchUp() = noted(::afterBoth) { oneAtATime.withLock { session != null && readAndSend() } }

    /** How many changes the project doesn't have yet. */
    suspend fun countUnsent(): Int = tables.filter { it.isBackupEnabled() }.sumOf { it.observeDirtyItems().first() }

    /** Returns false if that was done already. */
    private suspend fun readAndSend(): Boolean {
        val client = checkNotNull(clients.clientState.value)
        val before = checkNotNull(session)
        val user = checkNotNull(before.session.user).id
        val enabled = tables.filter { it.isBackupEnabled() }.map { it.tableName }.toSet()
        val done = read?.takeIf { it.client == client && it.user == user }?.tables.orEmpty()
        val new = tables.filter { it.tableName in enabled - done }
        if (new.isNotEmpty()) {
            eachOf(new) { it.pull(client, user, appId.value, since = 0) }
            // While the app is in the background there is no session. The project then answers as if it had no rows.
            check(session === before) { "Signed out" }
            eachOf(new) { it.push(client, user, appId.value) }
        }
        // Without those that are off, which miss what others change from now on
        read = Read(client, user, enabled)
        return new.isNotEmpty()
    }

    /** Goes on with the others when the project refuses one. Returns how many of them it doesn't have. */
    private inline fun eachOf(tables: List<SyncProcessor<*, *>>, action: (SyncProcessor<*, *>) -> Unit): Int {
        var refusal: PostgrestRestException? = null
        var missing = 0
        tables.forEach {
            try {
                action(it)
            } catch (e: PostgrestRestException) {
                // The app's own sync skips such a table too
                if (e.code in MISSING_TABLE) missing++ else refusal = refusal ?: e
            }
        }
        refusal?.let { throw if (it.code in MISSING_COLUMN) SchemaOutdatedException(it) else it }
        return missing
    }

    override suspend fun pushLocalChanges() {
        var refusal: SyncProblem? = null
        noted({ copy(sending = it ?: refusal) }) {
            oneAtATime.withLock {
                // It sends nothing then either
                val client = clients.clientState.value
                val user = session?.session?.user?.id
                if (client == null || user == null) return@withLock false
                readAndSend()
                try {
                    eachOf(tables) { it.push(client, user, appId.value) }
                } catch (e: RestException) {
                    // Reading comes after this, and works without it
                    refusal = problemOf(e)
                } catch (e: SchemaOutdatedException) {
                    refusal = problemOf(e)
                }
                true
            }
        }
    }

    override suspend fun pullRemoteChanges(since: Long, tables: Set<String>?) {
        val isAll = tables == null
        noted({ problem ->
            when {
                problem != null -> copy(reading = problem)
                // Some tables only make up for what changed since all of them were read
                isAll || (reading == null && lastSync != null) -> copy(reading = null, lastSync = if (sending == null) now() else lastSync)
                else -> this
            }
        }) {
            val client = clients.clientState.value
            val before = session
            val user = before?.session?.user?.id
            if (client == null || user == null) return@noted false
            val wanted = this.tables.filter { (isAll || it.tableName in tables) && it.isBackupEnabled() }
            val missing = eachOf(wanted) { it.pull(client, user, appId.value, since) }
            if (isAll && wanted.isNotEmpty() && missing == wanted.size) throw NoTablesException()
            check(session === before) { "Signed out" }
            true
        }
    }

    override suspend fun fullSync() {
        pushLocalChanges()
        pullRemoteChanges(since = 0)
    }

    private fun afterBoth(before: SyncOutcome, problem: SyncProblem?) =
        if (problem == null) SyncOutcome(lastSync = now()) else before.copy(sending = problem)

    /** @param sync returns false if there was nothing to do */
    private suspend fun noted(change: SyncOutcome.(SyncProblem?) -> SyncOutcome, sync: suspend () -> Boolean) {
        val hasSynced = try {
            sync()
        } catch (e: Exception) {
            if (e !is CancellationException || e is TimeoutCancellationException) _outcome.update { it.change(problemOf(e)) }
            throw e
        }
        if (hasSynced) _outcome.update { it.change(null) }
    }
}

/** The project has none of the tables. */
internal class NoTablesException : Exception()
