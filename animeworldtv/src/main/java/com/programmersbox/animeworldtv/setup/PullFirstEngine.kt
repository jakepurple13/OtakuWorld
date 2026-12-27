package com.programmersbox.animeworldtv.setup

import com.programmersbox.supabaseintegration.client.SupabaseClientProvider
import com.programmersbox.supabaseintegration.migration.MigrationPrefs
import com.programmersbox.supabaseintegration.sync.SupabaseAppId
import com.programmersbox.supabaseintegration.sync.SyncEngine
import com.programmersbox.supabaseintegration.sync.syncprocessor.SyncProcessor
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What a project answers when it was set up before the app had this table. The app's own sync skips it too. */
private val MISSING_TABLE = setOf("PGRST205", "42P01")

/**
 * Sends nothing before it has read everything, once for each start of the app, each sign in and each restore. The app's own
 * sync sends first, and the project takes what is sent without comparing the times. A setup puts rows here that can be older
 * than those of the account.
 */
class PullFirstEngine(
    private val engine: SyncEngine,
    private val clients: SupabaseClientProvider,
    private val appId: SupabaseAppId,
    private val tables: List<SyncProcessor<*, *>>,
    private val migration: MigrationPrefs,
) : SyncEngine by engine {
    /** Held for as long as something is sent. */
    private val oneAtATime = Mutex()
    private var doneFor: Pair<SupabaseClient, String>? = null

    private val session get() = clients.clientState.value?.auth?.sessionStatus?.value as? SessionStatus.Authenticated

    /** Before signing in, so that the account gets every row that it doesn't have. */
    suspend fun markEverything() = withoutSending {
        tables.forEach { it.markAllDirty() }
        // It would do the same later
        migration.markMigrationComplete()
    }

    /** For all that writes older rows. Nothing is sent meanwhile, and everything is read again before the next time. */
    suspend fun <T> withoutSending(block: suspend () -> T): T = oneAtATime.withLock {
        doneFor = null
        block()
    }

    /** Throws if anything goes wrong. */
    suspend fun firstSync() = oneAtATime.withLock { readAndSend() }

    /** The same, if somebody is signed in. */
    suspend fun catchUp() = oneAtATime.withLock { if (session != null) readAndSend() }

    private suspend fun readAndSend() {
        val client = checkNotNull(clients.clientState.value)
        val before = checkNotNull(session)
        val user = checkNotNull(before.session.user).id
        if (doneFor == client to user) return
        eachTable { it.pull(client, user, appId.value, since = 0) }
        // While the app is in the background there is no session. The project then answers as if it had no rows.
        check(session === before) { "Signed out" }
        eachTable { it.push(client, user, appId.value) }
        doneFor = client to user
    }

    private inline fun eachTable(action: (SyncProcessor<*, *>) -> Unit) = tables.forEach {
        try {
            action(it)
        } catch (e: PostgrestRestException) {
            if (e.code !in MISSING_TABLE) throw e
        }
    }

    override suspend fun pushLocalChanges() = oneAtATime.withLock {
        // It sends nothing then either
        if (session == null) return@withLock
        readAndSend()
        engine.pushLocalChanges()
    }

    override suspend fun fullSync() {
        pushLocalChanges()
        pullRemoteChanges(since = 0)
    }
}
