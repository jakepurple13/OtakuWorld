package com.programmersbox.animeworldtv.account

import android.content.Context
import androidx.startup.Initializer
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.programmersbox.animeworldtv.setup.NoKeyStore
import com.programmersbox.animeworldtv.setup.PullFirstEngine
import com.programmersbox.animeworldtv.setup.SyncSignIn
import com.programmersbox.favoritesdatabase.BackupPreferenceDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NotesDao
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.supabaseintegration.auth.AuthManager
import com.programmersbox.supabaseintegration.auth.AuthState
import com.programmersbox.supabaseintegration.auth.SupabaseUser
import com.programmersbox.supabaseintegration.client.SupabaseClientEngine
import com.programmersbox.supabaseintegration.client.SupabaseClientProvider
import com.programmersbox.supabaseintegration.credentials.CredentialManager
import com.programmersbox.supabaseintegration.credentials.SupabaseCredentials
import com.programmersbox.supabaseintegration.migration.MigrationPrefs
import com.programmersbox.supabaseintegration.sync.BackupPreferenceRepository
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import com.programmersbox.supabaseintegration.sync.FullSyncHandler
import com.programmersbox.supabaseintegration.sync.SupabaseAppId
import com.programmersbox.supabaseintegration.sync.SyncConfig
import com.programmersbox.supabaseintegration.sync.SyncConfigDataStore
import com.programmersbox.supabaseintegration.sync.SyncConfigRepository
import com.programmersbox.supabaseintegration.sync.SyncEngine
import com.programmersbox.supabaseintegration.sync.SyncManager
import com.programmersbox.supabaseintegration.sync.syncprocessor.ChaptersWatchedSyncProcessor
import com.programmersbox.supabaseintegration.sync.syncprocessor.FavoritesSyncer
import com.programmersbox.supabaseintegration.sync.syncprocessor.NotesSyncProcessor
import com.programmersbox.supabaseintegration.sync.syncprocessor.SyncProcessor
import com.programmersbox.supabaseintegration.ui.viewmodel.BackupPreferencesViewModel
import dev.jordond.connectivity.Connectivity
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeout
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList

internal inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any? = { method, _ -> error(method) }) =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
        answer(method.name, arrayOf(*args.orEmpty()))
    } as T

/** The app's manifest starts them, but tests have another application. */
internal fun startSupabase() {
    WorkManagerTestInitHelper.initializeTestWorkManager(ApplicationProvider.getApplicationContext())
    for (name in listOf("com.russhwolf.settings.SettingsInitializer", "io.github.jan.supabase.auth.SupabaseInitializer")) {
        val initializer = Class.forName(name).getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        (initializer as Initializer<*>).create(ApplicationProvider.getApplicationContext())
    }
}

/**
 * The sync of a TV. Its project signs in everybody whose password is "right".
 *
 * @param isOnline on a metered network, where nothing syncs by itself but what a page starts
 */
internal class TestSync(
    credentials: CredentialManager = NoKeyStore,
    tables: List<SyncProcessor<*, *>> = emptyList(),
    isOnline: Boolean = false,
) {
    /** For rows: "GET favorite_items". */
    val requests = CopyOnWriteArrayList<String>()

    /** Before a request for rows is answered. */
    var beforeRows: suspend () -> Unit = {}

    /** Before a sign in is answered. */
    var beforeSignIn: suspend () -> Unit = {}

    /** What the project answers when it is asked for rows. */
    var rows = "[]"

    /** The rows that it was sent. */
    val sent = CopyOnWriteArrayList<String>()

    private val closed = CompletableDeferred<Unit>()

    /** What a test wanted to wait for doesn't come anymore once it has ended. */
    private suspend fun untilClosed(wait: suspend () -> Unit) = coroutineScope {
        val waiting = async { wait() }
        select {
            waiting.onAwait {}
            closed.onAwait {}
        }
        waiting.cancel()
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val project = SupabaseClientEngine(MockEngine { request ->
        if ("/rest/v1/" in request.url.encodedPath) {
            requests += "${request.method.value} ${request.url.encodedPath.substringAfterLast('/')}"
            untilClosed(beforeRows)
            if (request.method != HttpMethod.Get) sent += request.body.toByteArray().decodeToString()
            return@MockEngine respond(if (request.method == HttpMethod.Get) rows else "[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        // The library asks again after 1, 2 and 4 seconds when there is no answer. No test is about that.
        clients.clientState.value?.postgrest?.config?.maxRetries = 0
        untilClosed(beforeSignIn)
        val body = request.body.toByteArray().decodeToString()
        val answer = if ("\"right\"" in body) {
            """{"access_token":"a","refresh_token":"b","expires_in":3600,"token_type":"bearer",
                "user":{"id":"me","aud":"authenticated","email":"me@example.com"}}"""
        } else """{"code":400,"error_code":"invalid_credentials","msg":"no"}"""
        val status = if ("\"right\"" in body) HttpStatusCode.OK else HttpStatusCode.BadRequest
        respond(answer, status, headersOf(HttpHeaders.ContentType, "application/json"))
    })
    private val clients: SupabaseClientProvider = SupabaseClientProvider(credentials, project)
    private val stored = MutableStateFlow(60_000L)
    val config = SyncConfigRepository(SyncConfigDataStore(stored, flowOf(5), stored, stored, {}, {}, {}, {}))
    private val authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    private val online = object : ConnectivityMonitor {
        override val isOnline = MutableStateFlow<Connectivity.Status>(if (isOnline) Connectivity.Status.Connected(metered = true) else Connectivity.Status.Disconnected)
    }
    val engine = PullFirstEngine(
        proxy<SyncEngine>(), clients, SupabaseAppId("animeworld"), tables,
        object : MigrationPrefs {
            override fun isMigrationComplete() = true
            override fun markMigrationComplete() = Unit
        },
        context.getSharedPreferences("sync", Context.MODE_PRIVATE),
    )
    val signIn = SyncSignIn(credentials, clients, config, engine, online, project)
    val manager = SyncManager(
        engine,
        proxy<AuthManager> { method, _ -> if (method == "getAuthState") authState else error(method) },
        online, FullSyncHandler(context), flowOf(SyncConfig(60_000, 1, 1, 1)),
    )
    val notifier = DefaultInAppNotifier()
    val work = AccountWork(signIn, manager, online, notifier, emptyFlow())

    /** Afterwards nothing uses the databases of [tables] anymore. Nothing may ask for a sync meanwhile but what runs already. */
    fun close() {
        closed.complete(Unit)
        manager.stop()
        runBlocking {
            withTimeout(10_000) {
                work.state.first { it.running == null }
                // Without a client the engine leaves the tables alone, also if something asks for a sync later
                clients.close()
                engine.withoutSending { }
            }
        }
    }

    /** For a TV that is signed in. */
    fun loseNetwork() {
        online.isOnline.value = Connectivity.Status.Disconnected
        authState.value = AuthState.Authenticated(SupabaseUser("me", "me@example.com", phone = null, displayName = null))
        manager.start()
    }

    /** The library only says this once the app is in front, which it never is here. */
    @OptIn(SupabaseInternal::class)
    fun hasNoSession() = runBlocking {
        withTimeout(10_000) { clients.clientState.first { it != null } }!!.auth.setSessionStatus(SessionStatus.NotAuthenticated())
    }
}

internal class TestCredentials(first: SupabaseCredentials? = null) : CredentialManager {
    val saved = MutableStateFlow(first)
    override fun hasCredentials() = saved.map { it != null }
    override suspend fun getCredentials() = saved.value
    override suspend fun saveCredentials(credentials: SupabaseCredentials) {
        saved.value = credentials
    }

    override suspend fun clearCredentials() {
        saved.value = null
    }
}

/** A TV that nobody has signed in. */
internal fun testSignIn() = TestSync().signIn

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
