package com.programmersbox.animeworldtv.account

import com.programmersbox.animeworldtv.setup.NoKeyStore
import com.programmersbox.animeworldtv.setup.PullFirstEngine
import com.programmersbox.animeworldtv.setup.SyncSignIn
import com.programmersbox.favoritesdatabase.BackupPreferenceDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NotesDao
import com.programmersbox.supabaseintegration.auth.AuthManager
import com.programmersbox.supabaseintegration.auth.AuthState
import com.programmersbox.supabaseintegration.client.SupabaseClientEngine
import com.programmersbox.supabaseintegration.client.SupabaseClientProvider
import com.programmersbox.supabaseintegration.migration.MigrationPrefs
import com.programmersbox.supabaseintegration.sync.BackupPreferenceRepository
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import com.programmersbox.supabaseintegration.sync.SupabaseAppId
import com.programmersbox.supabaseintegration.sync.SyncConfigDataStore
import com.programmersbox.supabaseintegration.sync.SyncConfigRepository
import com.programmersbox.supabaseintegration.sync.SyncEngine
import com.programmersbox.supabaseintegration.sync.syncprocessor.ChaptersWatchedSyncProcessor
import com.programmersbox.supabaseintegration.sync.syncprocessor.FavoritesSyncer
import com.programmersbox.supabaseintegration.sync.syncprocessor.NotesSyncProcessor
import com.programmersbox.supabaseintegration.ui.viewmodel.BackupPreferencesViewModel
import dev.jordond.connectivity.Connectivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import java.lang.reflect.Proxy

internal inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any? = { method, _ -> error(method) }) =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
        answer(method.name, arrayOf(*args.orEmpty()))
    } as T

/** A TV that nobody has signed in. */
internal fun testSignIn(): SyncSignIn {
    val clients = SupabaseClientProvider(NoKeyStore, SupabaseClientEngine(null))
    val config = SyncConfigDataStore(emptyFlow(), emptyFlow(), emptyFlow(), emptyFlow(), {}, {}, {}, {})
    val online = object : ConnectivityMonitor {
        override val isOnline = MutableStateFlow(Connectivity.Status.Disconnected)
    }
    val engine = PullFirstEngine(proxy<SyncEngine>(), clients, SupabaseAppId("animeworld"), emptyList(), proxy<MigrationPrefs>())
    return SyncSignIn(NoKeyStore, clients, SyncConfigRepository(config), engine, online, SupabaseClientEngine(null))
}

/** Three of the tables. */
internal fun testBackupPreferences(dao: BackupPreferenceDao): BackupPreferencesViewModel {
    val preferences = BackupPreferenceRepository(dao)
    return BackupPreferencesViewModel(
        preferences,
        listOf(
            FavoritesSyncer(proxy<ItemDao>(), preferences),
            ChaptersWatchedSyncProcessor(proxy<ItemDao>(), preferences),
            NotesSyncProcessor(proxy<NotesDao>(), preferences),
        ),
        proxy<AuthManager> { method, _ -> if (method == "getAuthState") MutableStateFlow(AuthState.Unauthenticated) else error(method) },
    )
}
