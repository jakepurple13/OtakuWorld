package com.programmersbox.animeworldtv.setup

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Looper
import androidx.startup.Initializer
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.programmersbox.anime.shared.link.LinkSync
import com.programmersbox.animeworldtv.account.AccountTask
import com.programmersbox.animeworldtv.account.AccountWork
import com.programmersbox.animeworldtv.account.AccountWorkState
import com.programmersbox.favoritesdatabase.BackupPreferenceDao
import com.programmersbox.favoritesdatabase.BackupPreferenceEntity
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.DatabaseBuilder
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.favoritesdatabase.NoteItem
import com.programmersbox.favoritesdatabase.NotesDatabase
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.supabaseintegration.auth.AuthManagerImpl
import com.programmersbox.supabaseintegration.auth.AuthState
import com.programmersbox.supabaseintegration.client.SupabaseClientEngine
import com.programmersbox.supabaseintegration.client.SupabaseClientProvider
import com.programmersbox.supabaseintegration.credentials.CredentialManager
import com.programmersbox.supabaseintegration.credentials.CredentialSignIn
import com.programmersbox.supabaseintegration.credentials.CredentialSignInResult
import com.programmersbox.supabaseintegration.credentials.SupabaseCredentials
import com.programmersbox.supabaseintegration.migration.MigrationManager
import com.programmersbox.supabaseintegration.migration.MigrationPrefs
import com.programmersbox.supabaseintegration.sync.BackupPreferenceRepository
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import com.programmersbox.supabaseintegration.sync.FullSyncHandler
import com.programmersbox.supabaseintegration.sync.SupabaseAppId
import com.programmersbox.supabaseintegration.sync.SyncConfig
import com.programmersbox.supabaseintegration.sync.SyncConfigDataStore
import com.programmersbox.supabaseintegration.sync.SyncConfigRepository
import com.programmersbox.supabaseintegration.sync.SyncConnectedStatus
import com.programmersbox.supabaseintegration.sync.SyncEngineImpl
import com.programmersbox.supabaseintegration.sync.SyncManager
import com.programmersbox.supabaseintegration.sync.SyncState
import com.programmersbox.supabaseintegration.sync.syncprocessor.CustomListInfoSyncProcessor
import com.programmersbox.supabaseintegration.sync.syncprocessor.CustomListItemSyncProcessor
import com.programmersbox.supabaseintegration.sync.syncprocessor.FavoritesSyncer
import com.programmersbox.supabaseintegration.sync.syncprocessor.NotesSyncProcessor
import com.programmersbox.supabaseintegration.sync.syncprocessor.SyncProcessor
import dev.jordond.connectivity.Connectivity
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.RefreshFailureCause
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.PrintStream
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val PROJECT = "https://project.example"
private const val PASSWORD = "hidden-password"
private const val OTHER_ACCOUNT = "This TV is signed in to another sync account and keeps it."
private const val NO_CONNECTION = "Couldn't reach your sync project. Check the TV's internet and try again."
private const val NOT_SYNCED =
    "The TV is signed in, but couldn't sync yet. It tries again, at the latest when the app starts again."
private const val NOT_USABLE = "The address or key of your sync project can't be used on the TV."
private const val NOT_ACCEPTED = "Your sync project didn't accept the TV. Check its address and key on the phone."

/** All of the app's sync with real databases. Only the project is a fake one. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class SyncSignInTest {

    @get:Rule
    val temporary = TemporaryFolder()

    /** The tables of a project, with rows of the account "me". */
    private inner class Project {
        val rows = ConcurrentHashMap<String, List<JsonObject>>()
        val requests = CopyOnWriteArrayList<String>()
        var isOnline = true

        /** Before a request is answered. */
        var before: suspend (String) -> Unit = {}
        var missing = emptySet<String>()
        var isOutdated = false

        /** How often the library asks again when there is no answer. In the app it does so 3 times, after 1, 2 and 4 seconds. */
        var retries = 0

        /** Why it signs in nobody. */
        var refusal: String? = null

        /** What it answers to everything, as one that is paused. */
        var status: HttpStatusCode? = null

        /** Whether a new account is signed in at once. */
        var needsConfirmation = false

        /** Tables that take nothing, with the code they say. */
        var refused = emptyMap<String, String>()

        /** What the answer of [refused] names. */
        var refusedColumn = "Could not find the 'cover_image_url' column of 'custom_list_items' in the schema cache"

        /** Which one [isOutdated] is about. */
        var oldColumn = "app"

        /** Tables that show nothing. */
        var unreadable = emptySet<String>()

        /** From which time on the tables were asked, in order. */
        val since = CopyOnWriteArrayList<Pair<String, Long>>()

        val engine = MockEngine { request ->
            // The app's own sync looks at one row before it does anything
            val method = if (request.url.parameters["limit"] == "1") "CHECK" else request.method.value
            val name = "$method ${request.url.encodedPath.substringAfter("/v1/")}"
            requests += name
            before(name)
            if (!isOnline) throw IOException("offline")
            status?.let { return@MockEngine json("hidden-answer", it) }
            when {
                "/auth/v1/signup" in request.url.encodedPath -> signUp(request)
                "/auth/v1/logout" in request.url.encodedPath -> json("", HttpStatusCode.NoContent)
                "/auth/v1/token" in request.url.encodedPath -> token(request)
                "/rest/v1/" in request.url.encodedPath -> table(request, request.url.encodedPath.substringAfterLast('/'))
                else -> json("{}", HttpStatusCode.NotFound)
            }
        }

        private fun MockRequestHandleScope.json(text: String, status: HttpStatusCode = HttpStatusCode.OK): HttpResponseData =
            respond(text, status, headersOf(HttpHeaders.ContentType, "application/json"))

        private suspend fun MockRequestHandleScope.token(request: HttpRequestData): HttpResponseData {
            providers.forEach { it.clientState.value?.postgrest?.config?.maxRetries = retries }
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
            if (request.headers["apikey"] != "key") return json("""{"message":"Invalid API key"}""", HttpStatusCode.Unauthorized)
            if (body["password"]?.jsonPrimitive?.content != PASSWORD) {
                // As a project could that means harm
                val echo = Json.encodeToString(body.toString())
                return json("""{"code":400,"error_code":"invalid_credentials","msg":$echo}""", HttpStatusCode.BadRequest)
            }
            refusal?.let { return json("""{"code":400,"error_code":"$it","msg":"no"}""", HttpStatusCode.BadRequest) }
            val email = body.getValue("email").jsonPrimitive.content
            return json(
                """{"access_token":"access-of-$email","refresh_token":"refresh","expires_in":3600,"token_type":"bearer",
                    "user":{"id":"$email","aud":"authenticated","email":"$email"}}"""
            )
        }

        private suspend fun MockRequestHandleScope.signUp(request: HttpRequestData): HttpResponseData {
            if (!needsConfirmation) return token(request)
            val email = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject.getValue("email").jsonPrimitive.content
            return json("""{"id":"$email","aud":"authenticated","email":"$email"}""")
        }

        private suspend fun MockRequestHandleScope.table(request: HttpRequestData, table: String): HttpResponseData {
            request.url.parameters["updated_at"]?.let { since += table to it.removePrefix("gt.").toLong() }
            if (request.method == HttpMethod.Get && table in unreadable) return json("""{"code":"42501","message":"no"}""", HttpStatusCode.Forbidden)
            if (table in missing) return json("""{"code":"PGRST205","message":"no table"}""", HttpStatusCode.NotFound)
            if (request.headers["apikey"] != "key") return json("""{"message":"Invalid API key"}""", HttpStatusCode.Unauthorized)
            if (request.method != HttpMethod.Get) refused[table]?.let { return json("""{"code":"$it","message":"$refusedColumn hidden-answer"}""", HttpStatusCode.BadRequest) }
            if (isOutdated) return json("""{"code":"42703","message":"column favorite_items.$oldColumn does not exist"}""", HttpStatusCode.BadRequest)
            val account = request.headers[HttpHeaders.Authorization].orEmpty().substringAfter("access-of-", "")
            fun JsonObject.isMine() = getValue("user_id").jsonPrimitive.content == account
            if (request.method == HttpMethod.Get) {
                val app = request.url.parameters["app"]?.removePrefix("eq.")
                // Like a project with row level security, it doesn't say that something is hidden
                val found = rows[table].orEmpty().filter { it.isMine() && (app == null || it["app"]?.jsonPrimitive?.content == app) }
                return json(JsonArray(found).toString())
            }
            val sent = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonArray.map { it.jsonObject }
            if (account.isEmpty() || sent.any { !it.isMine() }) return json("""{"code":"42501","message":"no"}""", HttpStatusCode.Unauthorized)
            val key = request.url.parameters["on_conflict"]!!.split(',')
            fun JsonObject.key() = key.map { get(it) }
            rows.compute(table) { _, before -> before.orEmpty().filter { row -> sent.none { it.key() == row.key() } } + sent }
            return json("", HttpStatusCode.Created)
        }

        fun favorites() = rows["favorite_items"].orEmpty()
            .associate { it.getValue("url").jsonPrimitive.content to it.getValue("num_chapters").jsonPrimitive.long.toInt() }

        fun add(
            url: String, chapters: Int, updatedAt: Long, account: String = "me@example.com", app: String = "animeworld", isDeleted: Boolean = false,
        ) {
            val row = Json.parseToJsonElement(
                """{"user_id":"$account","app":"$app","url":"$url","title":"Hidden title","description":"","image_url":"","source":"source",
                    "num_chapters":$chapters,"should_check_for_update":true,"updated_at":$updatedAt,"is_deleted":$isDeleted}"""
            ).jsonObject
            rows.compute("favorite_items") { _, before -> before.orEmpty() + row }
        }
    }

    private class Credentials(private val requests: MutableList<String>) : CredentialManager {
        val saved = MutableStateFlow<SupabaseCredentials?>(null)
        override fun hasCredentials() = saved.map { it != null }
        override suspend fun getCredentials() = saved.value
        override suspend fun saveCredentials(credentials: SupabaseCredentials) {
            requests += "save"
            saved.value = credentials
        }

        override suspend fun clearCredentials() {
            requests += "clear"
            saved.value = null
        }
    }

    private class Migration : MigrationPrefs {
        var isDone = false
        override fun isMigrationComplete() = isDone
        override fun markMigrationComplete() {
            isDone = true
        }
    }

    private inline fun <reified T> proxy(crossinline answer: (String) -> Any?) =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> answer(method.name) } as T

    private val context by lazy {
        val root = temporary.newFolder("tv")
        object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun getApplicationContext() = this
            override fun getDatabasePath(name: String) = File(name).takeIf { it.isAbsolute } ?: File(root, name)
        }
    }
    private val databases by lazy { DatabaseBuilder(context) }
    private val itemDatabase by lazy { ItemDatabase.getInstance(databases) }
    private val notesDatabase by lazy { NotesDatabase.getInstance(databases) }
    private val listDatabase by lazy { ListDatabase.getInstance(databases) }
    private val items by lazy { itemDatabase.itemDao() }
    private val notes by lazy { notesDatabase.notesDao() }
    private val lists by lazy { listDatabase.listDao() }

    private val project = Project()
    private val credentials = Credentials(project.requests)
    private val migration = Migration()
    private val stored = CopyOnWriteArrayList<String>()
    private val providers = CopyOnWriteArrayList<SupabaseClientProvider>()
    private val managers = CopyOnWriteArrayList<SyncManager>()
    private var clock = 1_234L
    private val disabled = MutableStateFlow(emptySet<String>())
    private val network = MutableStateFlow<Connectivity.Status>(Connectivity.Status.Connected(false))
    private val config = MutableStateFlow(listOf(0L, 0L, 0L, 0L))

    /** On which threads something was stored at once. What is stored later can be lost with the process. */
    private val commits = CopyOnWriteArrayList<Thread>()
    private val preferences by lazy {
        val stored = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
        object : SharedPreferences by stored {
            override fun edit(): SharedPreferences.Editor {
                val editor = stored.edit()
                return object : SharedPreferences.Editor by editor {
                    override fun commit(): Boolean = editor.commit().also { commits += Thread.currentThread() }
                }
            }
        }
    }

    /** The parts of the app that one process has. */
    private inner class App {
        val clients = SupabaseClientProvider(credentials, SupabaseClientEngine(project.engine)).also { providers += it }
        private val platform = proxy<CredentialSignIn> { error("The TV has no store for passwords") }
        val auth = AuthManagerImpl(clients, proxy<ExceptionDao> { stored += it }, platform)
        private val enabled = BackupPreferenceRepository(
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(BackupPreferenceDao::class.java)) { _, method, args ->
                if (method.name == "getPreference") BackupPreferenceEntity(args[0] as String, args[0] !in disabled.value) else error(method.name)
            } as BackupPreferenceDao
        )
        private val tables = listOf<SyncProcessor<*, *>>(
            FavoritesSyncer(items, enabled),
            NotesSyncProcessor(notes, enabled),
            CustomListInfoSyncProcessor(lists, enabled),
            CustomListItemSyncProcessor(lists, enabled),
        )
        val online = object : ConnectivityMonitor {
            override val isOnline = network
        }
        val notifier = DefaultInAppNotifier()
        fun messages() = notifier.banners.value.map { it.title }
        private val appId = SupabaseAppId("animeworld")
        val engine = PullFirstEngine(
            SyncEngineImpl(clients, auth, online, appId, MigrationManager(tables, migration), tables, logChanges = false),
            clients, appId, tables, migration, now = { clock }, preferences = preferences,
        )
        val manager = SyncManager(engine, auth, online, FullSyncHandler(ApplicationProvider.getApplicationContext()), flowOf(SyncConfig(60_000, 2, 1, 1))).also { managers += it }
        private val settings = SyncConfigRepository(
            SyncConfigDataStore(
                config.map { it[0] }, config.map { it[1].toInt() }, config.map { it[2] }, config.map { it[3] },
                { set(0, it) }, { set(1, it.toLong()) }, { set(2, it) }, { set(3, it) },
            )
        )

        private fun set(index: Int, value: Long) {
            config.value = config.value.toMutableList().also { it[index] = value }
        }

        val signIn = SyncSignIn(credentials, clients, settings, engine, online, SupabaseClientEngine(project.engine))

        /** The library only says this once the app is in front, which it never is here. */
        @OptIn(SupabaseInternal::class)
        suspend fun hasNoSession(): SupabaseClient = clients.clientState.first { it != null }!!
            .also { it.auth.setSessionStatus(SessionStatus.NotAuthenticated()) }
    }

    private fun sync(
        password: String = PASSWORD, email: String = "me@example.com", url: String = PROJECT, key: String = "key",
    ) = LinkSync(url, key, 600_000, 4, 2_000, 60_000, email, password)

    private fun favorite(url: String, chapters: Int, updatedAt: Long, isDirty: Boolean) =
        DbModel("Hidden title", "", url, "", "source", chapters, updatedAt = updatedAt, isDirty = isDirty)

    private suspend fun favoritesHere() = items.getAllFavoritesSync().associate { it.url to it.numChapters }

    private val printed = ByteArrayOutputStream()
    private val out = System.out
    private val err = System.err

    @Before
    fun setUp() {
        val application = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(application)
        // The app's manifest starts them, once for all tests. But each test has another place for its sessions.
        for (name in listOf("com.russhwolf.settings.SettingsInitializer", "io.github.jan.supabase.auth.SupabaseInitializer")) {
            val initializer = Class.forName(name).getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            (initializer as Initializer<*>).create(application)
        }
        System.setOut(PrintStream(printed, true))
        System.setErr(PrintStream(printed, true))
    }

    @After
    fun tearDown() {
        System.setOut(out)
        System.setErr(err)
        managers.forEach { it.stopAndWait() }
        runBlocking { providers.forEach { it.close() } }
        listOf(itemDatabase, notesDatabase, listDatabase).forEach { it.close() }
    }

    // stop() only cancels. What runs at that moment would go on to read a closed database, which fails a later test
    private fun SyncManager.stopAndWait() {
        val scope = SyncManager::class.java.getDeclaredField("scope").apply { isAccessible = true }.get(this) as CoroutineScope
        stop()
        runBlocking { withTimeout(10.seconds) { scope.coroutineContext.job.join() } }
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) { withTimeout(60.seconds, block) }

    private fun firstOf(prefix: String) = project.requests.indexOfFirst { it.startsWith(prefix) }
    private fun lastOf(prefix: String) = project.requests.indexOfLast { it.startsWith(prefix) }

    // region Signing in

    @Test
    fun signs_in_after_the_restore() = test {
        val app = App()
        app.manager.start()
        items.insertFavorite(favorite("restored", 1, updatedAt = 5, isDirty = false))
        assertNull(app.signIn.signIn(sync()))

        assertEquals(SupabaseCredentials(PROJECT, "key"), credentials.saved.value)
        assertEquals("me@example.com", (app.auth.authState.first { it is AuthState.Authenticated } as AuthState.Authenticated).user.email)
        assertEquals(listOf(600_000L, 4L, 2_000L, 60_000L), config.value)
        // Also a row that the phone's account had already
        assertEquals(mapOf("restored" to 1), project.favorites())
        val order = listOf(firstOf("save"), firstOf("POST token"), firstOf("GET favorite_items"), firstOf("POST favorite_items"))
        assertEquals("${project.requests}", order.sorted(), order)
        assertFalse(-1 in order)
    }

    // The app's own sync sends what is here before it asks what is new, and the project doesn't compare the times
    @Test
    fun newer_rows_of_the_account_survive() = test {
        project.add("both", chapters = 12, updatedAt = 100)
        project.add("only there", chapters = 3, updatedAt = 100)
        project.add("both", chapters = 99, updatedAt = 999, app = "mangaworld")
        items.insertFavorite(favorite("both", 5, updatedAt = 50, isDirty = true))
        items.insertFavorite(favorite("newer here", 7, updatedAt = 200, isDirty = true))
        notes.upsertNote(NoteItem("both", "Hidden title", "Hidden note", timestamp = 1, updatedAt = 1))
        val app = App()
        // It reacts to signing in by itself, and here it would have the time to be first
        app.manager.start()
        project.before = { if (it == "GET favorite_items") delay(300.milliseconds) }
        assertNull(app.signIn.signIn(sync()))

        val rows = project.rows.getValue("favorite_items").filter { it.getValue("app").jsonPrimitive.content == "animeworld" }
            .associate { it.getValue("url").jsonPrimitive.content to it.getValue("num_chapters").jsonPrimitive.long }
        assertEquals(mapOf("both" to 12L, "only there" to 3L, "newer here" to 7L), rows)
        assertEquals(mapOf("both" to 12, "only there" to 3, "newer here" to 7), favoritesHere())
        assertEquals(1, project.rows["notes"].orEmpty().size)
        assertTrue("${project.requests}", firstOf("POST favorite_items") > firstOf("GET notes"))
        assertFalse("Hidden" in printed.toString())
    }

    @Test
    fun locked_lists_and_their_titles_reach_the_account() = test {
        lists.createList(CustomListItem("list", "Later", time = 1, useBiometric = true))
        lists.addItem(CustomListInfo("a", "list", "Title", "", "show", "", "source"))
        assertNull(App().signIn.signIn(sync()))
        assertEquals("true", project.rows.getValue("custom_list_items").single().getValue("use_biometric").jsonPrimitive.content)
        assertEquals(1, project.rows.getValue("custom_list_info").size)
    }

    @Test
    fun a_project_without_one_of_the_tables() = test {
        project.missing = setOf("notes")
        items.insertFavorite(favorite("here", 1, updatedAt = 5, isDirty = false))
        assertNull(App().signIn.signIn(sync()))
        assertEquals(mapOf("here" to 1), project.favorites())
    }

    @Test
    fun a_first_sync_that_fails_is_made_up_for() = test {
        project.add("both", chapters = 12, updatedAt = 100)
        items.insertFavorite(favorite("both", 5, updatedAt = 50, isDirty = true))
        project.before = { if (it == "GET custom_list_items") throw IOException("offline") }
        val app = App()
        assertEquals(NOT_SYNCED, app.signIn.signIn(sync()))
        assertEquals(-1, firstOf("POST favorite_items"))
        project.before = {}

        // The app was closed meanwhile. It starts with sending what is new here, also when it never opened a page.
        items.insertFavorite(favorite("both", 6, updatedAt = 60, isDirty = true))
        val next = App()
        next.auth.authState.first { it is AuthState.Authenticated }
        next.manager.triggerSync()
        assertEquals(mapOf("both" to 12), project.favorites())
        assertEquals(mapOf("both" to 12), favoritesHere())
    }

    // Android's install page stops the app. Then the library forgets the session, and asks as nobody, who sees no rows.
    @OptIn(SupabaseInternal::class)
    @Test
    fun a_session_that_ends_in_the_middle_sends_nothing() = test {
        project.add("both", chapters = 12, updatedAt = 100)
        items.insertFavorite(favorite("both", 5, updatedAt = 50, isDirty = true))
        val app = App()
        project.before = {
            if (it == "GET favorite_items") app.clients.clientState.value!!.auth.setSessionStatus(SessionStatus.Initializing)
        }
        assertEquals(NOT_SYNCED, app.signIn.signIn(sync()))
        assertEquals(mapOf("both" to 12), project.favorites())
        assertEquals(-1, firstOf("POST favorite_items"))
    }

    // endregion

    // region After the first sync

    /** Another device has watched more since the TV read the account, and deleted something. */
    private suspend fun App.syncedThenChangedElsewhere() {
        project.add("both", chapters = 1, updatedAt = 10)
        project.add("gone", chapters = 1, updatedAt = 10)
        assertNull(signIn.signIn(sync()))
        project.rows.clear()
        project.add("both", chapters = 12, updatedAt = 100)
        project.add("gone", chapters = 1, updatedAt = 100, isDeleted = true)
    }

    private suspend fun assertChangesSurvived() {
        assertEquals(mapOf("both" to 12, "gone" to 1), project.favorites())
        assertTrue(project.rows.getValue("favorite_items").single { it["url"]!!.jsonPrimitive.content == "gone" }.getValue("is_deleted").jsonPrimitive.boolean)
        assertEquals(mapOf("both" to 12), favoritesHere())
    }

    @Test
    fun older_restored_rows_do_not_replace_newer_ones() = test {
        val app = App()
        app.syncedThenChangedElsewhere()
        app.manager.start()
        app.manager.syncConnectedStatus.first { it == SyncConnectedStatus.Realtime }
        val before = project.requests.count { it.startsWith("POST") }
        app.engine.withoutSending {
            items.insertFavorite(favorite("both", 5, updatedAt = 50, isDirty = true))
            items.insertFavorite(favorite("gone", 5, updatedAt = 50, isDirty = true))
            // The app sends what is new after a second
            val sent = withTimeoutOrNull(1_500.milliseconds) { while (project.requests.count { it.startsWith("POST") } == before) delay(20.milliseconds) }
            assertNull(sent)
        }
        app.signIn.catchUp()
        // What the app does by itself a moment later
        app.engine.pushLocalChanges()
        assertChangesSurvived()
    }

    @Test
    fun an_older_row_that_is_not_marked_is_repaired() = test {
        val app = App()
        app.syncedThenChangedElsewhere()
        app.engine.withoutSending { items.insertFavorite(favorite("both", 5, updatedAt = 50, isDirty = false)) }
        app.signIn.catchUp()
        assertChangesSurvived()
    }

    @Test
    fun a_phone_with_another_account_brought_an_older_row() = test {
        val app = App()
        app.syncedThenChangedElsewhere()
        app.engine.withoutSending { items.insertFavorite(favorite("both", 5, updatedAt = 50, isDirty = true)) }
        assertEquals("This TV is signed in to another sync account and keeps it.", app.signIn.signIn(sync().copy(email = "other@example.com")))
        assertChangesSurvived()
    }

    @Test
    fun a_restore_knows_which_tables_were_read() = test {
        suspend fun App.read(): Set<String> {
            var read: Set<String>? = null
            signIn.withoutSending { read = it }
            return read!!
        }
        val all = setOf("favorite_items", "notes", "custom_list_info", "custom_list_items")
        val app = App()
        assertEquals(emptySet<String>(), app.read())
        // They take longer than the user waits
        project.retries = 3
        project.unreadable = setOf("notes")
        app.signIn.signIn(sync())
        assertEquals(all - "notes", app.read())
        project.unreadable = emptySet()
        assertEquals(all, app.read())
        disabled.value = setOf("favorite_items")
        assertEquals(all - "favorite_items", app.read())
        disabled.value = emptySet()
        app.signIn.catchUp()
        // It was read, but not just now
        project.isOnline = false
        assertEquals(emptySet<String>(), app.read())
        project.isOnline = true
        // The user doesn't wait for a project that says nothing
        val answer = CompletableDeferred<Unit>()
        project.before = { answer.await() }
        assertEquals(emptySet<String>(), app.read())
        // Its own limit is no trouble with the sync
        assertNull(app.engine.outcome.value.problem)
        answer.complete(Unit)
    }

    @Test
    fun a_restore_says_when_it_waits_for_the_sync() = test {
        val app = App()
        var waits = 0
        app.signIn.withoutSending(onWait = { waits++ }) { }
        assertEquals(0, waits)

        app.signIn.signIn(sync())
        val answer = CompletableDeferred<Unit>()
        val isAsked = CompletableDeferred<Unit>()
        project.before = {
            isAsked.complete(Unit)
            answer.await()
        }
        items.insertFavorite(favorite("new", 1, updatedAt = 5, isDirty = true))
        val syncing = launch { app.signIn.catchUp() }
        isAsked.await()
        val hasWaited = CompletableDeferred<Unit>()
        var isRestored = false
        val restoring = launch { app.signIn.withoutSending(onWait = { hasWaited.complete(Unit) }) { isRestored = true } }
        hasWaited.await()
        assertFalse(isRestored)
        answer.complete(Unit)
        joinAll(syncing, restoring)
        assertTrue(isRestored)
    }

    @Test
    fun nothing_is_sent_during_a_restore() = test {
        val app = App()
        app.syncedThenChangedElsewhere()
        val before = project.requests.count { it.startsWith("POST") }
        val pushing = app.engine.withoutSending {
            items.insertFavorite(favorite("both", 5, updatedAt = 50, isDirty = true))
            val pushing = async { app.engine.pushLocalChanges() }
            assertNull(withTimeoutOrNull(300.milliseconds) { pushing.join() })
            assertEquals(before, project.requests.count { it.startsWith("POST") })
            pushing
        }
        pushing.await()
        assertChangesSurvived()
    }

    @Test
    fun a_restore_that_goes_wrong_does_not_stop_the_sync() = test {
        val app = App()
        app.syncedThenChangedElsewhere()
        assertTrue(runCatching { app.engine.withoutSending { throw IOException() } }.isFailure)
        withTimeoutOrNull(50.milliseconds) { app.engine.withoutSending { awaitCancellation() } }
        withTimeout(10.seconds) { app.engine.pushLocalChanges() }
        assertChangesSurvived()
    }

    @Test
    fun signed_out_and_in_again() = test {
        val app = App()
        app.syncedThenChangedElsewhere()
        // The account was signed out everywhere
        app.clients.clientState.value!!.auth.clearSession()
        assertNull(app.signIn.signIn(sync()))
        assertChangesSurvived()
    }

    @OptIn(SupabaseInternal::class)
    @Test
    fun a_session_that_could_not_be_renewed() = test {
        val app = App()
        app.syncedThenChangedElsewhere()
        val failure = SessionStatus.RefreshFailure(RefreshFailureCause.NetworkError(IOException("offline")))
        app.clients.clientState.value!!.auth.setSessionStatus(failure)
        assertNull(app.signIn.signIn(sync()))
        assertChangesSurvived()
    }

    // endregion

    // region It doesn't work

    @Test
    fun an_account_that_cannot_sign_in_yet() = test {
        for ((code, text) in listOf(
            "email_not_confirmed" to "The email address of this account isn't confirmed yet. Look for the message from your sync project.",
            "captcha_failed" to "Your sync project asks for a captcha, which a TV can't show.",
        )) {
            project.refusal = code
            val app = App()
            if (credentials.saved.value != null) app.hasNoSession()
            assertEquals(text, app.signIn.signIn(sync()))
        }
    }

    // Trying again wouldn't help
    @Test
    fun a_project_with_old_tables() = test {
        project.isOutdated = true
        assertEquals(
            "The TV is signed in, but can't use the tables of your sync project. Check them on the phone.",
            App().signIn.signIn(sync()),
        )
    }

    @Test
    fun a_wrong_password() = test {
        val app = App()
        assertEquals("Wrong email or password", app.signIn.signIn(sync(password = "wrong-password")))
        app.hasNoSession()
        assertFalse(app.auth.isLoggedIn())
        assertNull(app.signIn.signIn(sync()))
        assertEquals(1, project.requests.count { it == "save" })
    }

    @Test
    fun no_connection_is_no_wrong_password() = test {
        project.isOnline = false
        assertEquals(NO_CONNECTION, App().signIn.signIn(sync()))
    }

    @Test
    fun a_wrong_key_is_no_wrong_password() = test {
        assertEquals(NOT_ACCEPTED, App().signIn.signIn(sync(key = "another")))
    }

    @Test
    fun projects_that_cannot_be_used() = test {
        val app = App()
        val urls = listOf(
            "", "http://project.example", "project.example", "https://", "https:///path", "https://user:word@project.example",
            "https://project.example?a=b", "https://project.example#a", "https://project.example/rest/v1", "ftp://project.example",
            "https://project.example/a//b", "https://project.example:99999", "https://project example", "https://${"a".repeat(3_000)}.example",
        )
        for (url in urls) assertEquals(url, NOT_USABLE, app.signIn.signIn(sync(url = url)))
        for (key in listOf("", "a b", "a\nb", "a".repeat(10_000))) assertEquals(NOT_USABLE, app.signIn.signIn(sync(key = key)))
        assertNull(credentials.saved.value)
        assertEquals(emptyList<String>(), project.requests.toList())
    }

    @Test
    fun settings_out_of_range_are_brought_into_it() = test {
        App().signIn.signIn(LinkSync(PROJECT, "key", 0, 1_000_000, -5, Long.MAX_VALUE, "me@example.com", PASSWORD))
        val (poll, retries, backoff, longest) = config.value
        assertTrue("$config", poll >= 60_000 && retries in 1..20 && backoff in 1..longest && longest <= 86_400_000)
    }

    // endregion

    // region The TV has an account already

    @Test
    fun the_same_account_again() = test {
        assertNull(App().signIn.signIn(sync()))
        val tokens = project.requests.count { it == "POST token" }
        // After a restart, and the password isn't even looked at
        assertNull(App().signIn.signIn(sync(password = "wrong-password", email = "ME@example.com", url = "$PROJECT/")))
        assertEquals(tokens, project.requests.count { it == "POST token" })
        assertEquals(1, project.requests.count { it == "save" })
    }

    @Test
    fun another_account_is_not_replaced() = test {
        assertNull(App().signIn.signIn(sync()))
        val app = App()
        assertEquals(OTHER_ACCOUNT, app.signIn.signIn(sync(email = "other@example.com")))
        assertEquals(OTHER_ACCOUNT, app.signIn.signIn(sync(url = "https://other.example")))
        assertEquals(SupabaseCredentials(PROJECT, "key"), credentials.saved.value)
        assertEquals("me@example.com", (app.auth.authState.first { it is AuthState.Authenticated } as AuthState.Authenticated).user.email)
    }

    @Test
    fun a_project_without_an_account_is_replaced() = test {
        credentials.saved.value = SupabaseCredentials("https://old.example", "old")
        val app = App()
        val old = app.hasNoSession()
        assertNull(app.signIn.signIn(sync()))
        assertEquals(SupabaseCredentials(PROJECT, "key"), credentials.saved.value)
        assertTrue(app.clients.clientState.value !== old)
        assertEquals("project.example", app.clients.clientState.value!!.supabaseUrl)
    }

    // endregion

    // region With the remote

    private suspend fun SyncSignIn.type(
        url: String = PROJECT, key: String = "key", email: String = "me@example.com", password: String = PASSWORD,
    ) = signIn(url, key, email, password)

    @Test
    fun a_connection_is_tested_without_storing_anything() = test {
        val signIn = App().signIn
        assertNull(signIn.check(" project.example/ ", " key "))
        assertEquals(listOf("CHECK favorite_items"), project.requests.toList())
        assertEquals(SyncProblem.NotUsable, signIn.check("http://project.example", "key"))
        assertEquals(SyncProblem.NotUsable, signIn.check("project.example", "a key"))
        assertEquals(SyncProblem.NotAccepted, signIn.check(PROJECT, "another"))
        project.isOutdated = true
        assertEquals(SyncProblem.Outdated, signIn.check(PROJECT, "key"))
        project.missing = setOf("favorite_items")
        assertEquals(SyncProblem.NoTables, signIn.check(PROJECT, "key"))
        project.isOnline = false
        assertEquals(SyncProblem.NoAnswer, signIn.check(PROJECT, "key"))
        network.value = Connectivity.Status.Disconnected
        assertEquals(SyncProblem.NoNetwork, signIn.check(PROJECT, "key"))
        assertNull(credentials.saved.value)
        assertEquals(listOf(0L, 0L, 0L, 0L), config.value)
    }

    @Test
    fun a_typed_account() = test {
        val app = App()
        assertEquals(SyncAccount.SignedOut, app.signIn.account.first())
        assertNull(app.signIn.type(url = "project.example"))
        assertEquals(SyncAccount.SignedIn("me@example.com"), app.signIn.account.first { it is SyncAccount.SignedIn })
        assertEquals(SupabaseCredentials(PROJECT, "key"), app.signIn.savedProject())
        // Those of a phone stay
        assertEquals(listOf(0L, 0L, 0L, 0L), config.value)
        assertEquals(SyncProblem.OtherAccount, app.signIn.type(email = "other@example.com"))
    }

    @Test
    fun each_error_has_its_kind() = test {
        val app = App()
        for (url in listOf("", "http://project.example", "https://project.example/rest/v1")) {
            assertEquals(url, SyncProblem.NotUsable, app.signIn.type(url = url))
        }
        assertEquals(SyncProblem.NotUsable, app.signIn.type(key = "a key"))
        assertEquals(emptyList<String>(), project.requests.toList())
        assertNull(credentials.saved.value)
        assertEquals(SyncProblem.WrongPassword, app.signIn.type(password = "wrong-password"))
        app.hasNoSession()
        for ((code, problem) in listOf(
            "email_not_confirmed" to SyncProblem.NotConfirmed,
            "captcha_failed" to SyncProblem.Captcha,
        )) {
            project.refusal = code
            assertEquals(problem, app.signIn.type())
        }
        project.status = HttpStatusCode(540, "Paused")
        assertEquals(SyncProblem.NoAnswer, app.signIn.type())
        project.status = HttpStatusCode.TooManyRequests
        assertEquals(SyncProblem.TooOften, app.signIn.type())
        project.status = null
        project.isOnline = false
        assertEquals(SyncProblem.NoAnswer, app.signIn.type())
        network.value = Connectivity.Status.Disconnected
        assertEquals(SyncProblem.NoNetwork, app.signIn.type())
    }

    @Test
    fun a_new_account() = test {
        val app = App()
        project.needsConfirmation = true
        assertEquals(SyncProblem.ConfirmFirst, app.signIn.createAccount(PROJECT, "key", "me@example.com", PASSWORD))
        app.hasNoSession()
        assertFalse(app.auth.isLoggedIn())
        project.needsConfirmation = false
        for ((code, problem) in listOf(
            "user_already_exists" to SyncProblem.AccountExists,
            "weak_password" to SyncProblem.WeakPassword,
            "signup_disabled" to SyncProblem.NoNewAccounts,
            "email_address_invalid" to SyncProblem.BadEmail,
        )) {
            project.refusal = code
            assertEquals(problem, app.signIn.createAccount(PROJECT, "key", "me@example.com", PASSWORD))
        }
        project.refusal = null
        assertNull(app.signIn.createAccount(PROJECT, "key", "me@example.com", PASSWORD))
        assertEquals(SyncAccount.SignedIn("me@example.com"), app.signIn.account.first { it is SyncAccount.SignedIn })
    }

    @OptIn(SupabaseInternal::class)
    @Test
    fun a_session_that_ran_out_is_no_sign_out() = test {
        val app = App()
        assertNull(app.signIn.type())
        val failure = SessionStatus.RefreshFailure(RefreshFailureCause.NetworkError(IOException("offline")))
        app.clients.clientState.value!!.auth.setSessionStatus(failure)
        assertEquals(SyncAccount.Expired("me@example.com"), app.signIn.account.first { it is SyncAccount.Expired })
        assertNull(app.signIn.type())
    }

    @Test
    fun signing_out_keeps_the_data() = test {
        val app = App()
        assertNull(app.signIn.type())
        app.engine.firstSync()
        items.insertFavorite(favorite("here", 1, updatedAt = 5, isDirty = true))
        assertEquals(1, app.signIn.countUnsent())
        // Also without the project
        project.isOnline = false
        app.signIn.signOut()
        assertEquals(SyncAccount.SignedOut, app.signIn.account.first { it !is SyncAccount.SignedIn })
        assertFalse(app.auth.isLoggedIn())
        assertEquals(mapOf("here" to 1), favoritesHere())
        // Nor does the next start sign in
        val next = App()
        next.hasNoSession()
        assertEquals(SyncAccount.SignedOut, next.signIn.account.first())
        project.isOnline = true
        assertNull(next.signIn.type())
        next.engine.firstSync()
        assertEquals(mapOf("here" to 1), project.favorites())
    }

    // endregion

    // region How the sync went

    @Test
    fun the_last_sync_is_a_complete_one() = test {
        val app = App()
        app.engine.pushLocalChanges()
        app.engine.pullRemoteChanges(0)
        assertEquals("Nobody is signed in", SyncOutcome(), app.engine.outcome.value)
        assertNull(app.signIn.type())
        project.isOnline = false
        app.manager.triggerSync()
        assertNull(app.engine.outcome.value.lastSync)
        assertEquals(SyncProblem.NoAnswer, app.engine.outcome.value.problem)
        project.isOnline = true
        app.manager.triggerSync()
        assertEquals(SyncOutcome(lastSync = 1_234), app.engine.outcome.value)
        project.isOnline = false
        app.manager.triggerSync()
        assertEquals(1_234L, app.engine.outcome.value.lastSync)
        assertEquals(SyncProblem.NoAnswer, app.engine.outcome.value.problem)
    }

    @Test
    fun an_old_database_is_told_from_other_errors() = test {
        val app = App()
        assertNull(app.signIn.type())
        project.isOutdated = true
        app.manager.triggerSync()
        assertEquals(SyncProblem.Outdated, app.engine.outcome.value.problem)
        project.isOutdated = false
        app.manager.triggerSync()
        assertEquals(SyncOutcome(lastSync = 1_234), app.engine.outcome.value)
    }

    // The app's own sync would say that all is well
    @Test
    fun a_table_that_takes_nothing_does_not_stop_the_others() = test {
        val app = App()
        assertNull(app.signIn.type())
        app.engine.firstSync()
        items.insertFavorite(favorite("here", 1, updatedAt = 5, isDirty = true))
        notes.upsertNote(NoteItem("here", "Hidden title", "Hidden note", timestamp = 1, updatedAt = 1))
        project.refused = mapOf("favorite_items" to "42501")
        project.add("there", chapters = 3, updatedAt = 100)
        app.manager.triggerSync()
        assertEquals(SyncProblem.TablesRefused, app.engine.outcome.value.problem)
        assertEquals(1, project.rows["notes"].orEmpty().size)
        assertEquals(mapOf("here" to 1, "there" to 3), favoritesHere())
        assertEquals("favorite_items", app.engine.outcome.value.table)
        project.refused = mapOf("favorite_items" to "PGRST204")
        app.manager.triggerSync()
        assertEquals(SyncProblem.OldTables, app.engine.outcome.value.problem)
        project.refusedColumn = "Could not find the 'app' column of 'favorite_items' in the schema cache"
        app.manager.triggerSync()
        assertEquals(SyncProblem.Outdated, app.engine.outcome.value.problem)
        assertFalse("hidden-answer" in printed.toString())
    }

    @Test
    fun a_project_without_any_table() = test {
        val app = App()
        assertNull(app.signIn.type())
        project.missing = setOf("favorite_items", "notes", "custom_list_items", "custom_list_info")
        app.manager.triggerSync()
        assertEquals(SyncProblem.NoTables, app.engine.outcome.value.problem)
    }

    @Test
    fun a_table_that_is_turned_on_later_is_read_first() = test {
        project.add("both", chapters = 12, updatedAt = 100)
        items.insertFavorite(favorite("both", 5, updatedAt = 50, isDirty = true))
        disabled.value = setOf("favorite_items")
        val app = App()
        assertNull(app.signIn.type())
        app.engine.firstSync()
        assertEquals(0, app.signIn.countUnsent())
        app.manager.triggerSync()
        assertEquals(mapOf("both" to 5), favoritesHere())
        disabled.value = emptySet()
        app.manager.triggerSync()
        assertEquals(mapOf("both" to 12), project.favorites())
        assertEquals(mapOf("both" to 12), favoritesHere())
    }

    private fun requests(name: String) = project.requests.count { it == name }

    /** Rows of three tables, which the project doesn't have yet. */
    private suspend fun addHere() {
        items.insertFavorite(favorite("here", 1, updatedAt = 5, isDirty = true))
        notes.upsertNote(NoteItem("here", "Hidden title", "Hidden note", timestamp = 1, updatedAt = 1))
        lists.createList(CustomListItem("list", "Later", time = 1))
    }

    // A project from before lists had covers
    @Test
    fun a_table_that_takes_nothing_from_the_start() = test {
        addHere()
        project.add("there", chapters = 3, updatedAt = 100)
        project.refused = mapOf("custom_list_items" to "PGRST204")
        val app = App()
        assertNull(app.signIn.type())
        app.manager.triggerSync()
        assertEquals(setOf("here", "there"), project.favorites().keys)
        assertEquals(1, project.rows["notes"].orEmpty().size)
        assertEquals(setOf("here", "there"), favoritesHere().keys)
        assertEquals(SyncProblem.OldTables, app.engine.outcome.value.problem)
        assertEquals("custom_list_items", app.engine.outcome.value.table)
        assertNull(app.engine.outcome.value.lastSync)
        // Not once for each try
        assertEquals(2, requests("GET favorite_items"))
        project.refused = emptyMap()
        app.manager.triggerSync()
        assertEquals(1, project.rows["custom_list_items"].orEmpty().size)
        assertEquals(SyncOutcome(lastSync = 1_234), app.engine.outcome.value)
        // Everything only once
        assertEquals(1, project.since.count { it == "favorite_items" to 0L })
    }

    @Test
    fun a_table_that_shows_nothing_from_the_start() = test {
        addHere()
        project.unreadable = setOf("notes")
        val app = App()
        assertNull(app.signIn.type())
        app.manager.triggerSync()
        assertEquals(setOf("here"), project.favorites().keys)
        assertEquals(1, project.rows["custom_list_items"].orEmpty().size)
        // What wasn't read must not be sent
        assertEquals(0, requests("POST notes"))
        assertEquals("notes", app.engine.outcome.value.table)
        assertEquals(SyncProblem.TablesRefused, app.engine.outcome.value.problem)
        // Nobody tries again and again
        assertEquals(2, requests("GET notes"))
        app.engine.pushLocalChanges()
        assertEquals(2, requests("GET notes"))
        assertEquals("notes", app.engine.outcome.value.table)

        project.unreadable = emptySet()
        app.manager.triggerSync()
        assertEquals(1, project.rows["notes"].orEmpty().size)
        assertEquals(SyncOutcome(lastSync = 1_234), app.engine.outcome.value)
    }

    @Test
    fun a_row_that_the_tv_cannot_read_from_the_start() = test {
        addHere()
        val broken = Json.parseToJsonElement("""{"user_id":"me@example.com","app":"animeworld","hidden":"Hidden row"}""").jsonObject
        project.rows["notes"] = listOf(broken)
        val app = App()
        assertNull(app.signIn.type())
        app.manager.triggerSync()
        assertEquals(setOf("here"), project.favorites().keys)
        assertEquals(1, project.rows["custom_list_items"].orEmpty().size)
        assertEquals(listOf(broken), project.rows["notes"])
        assertEquals(SyncProblem.Unreadable, app.engine.outcome.value.problem)
        assertEquals("notes", app.engine.outcome.value.table)
        assertEquals(2, requests("GET notes"))
        assertFalse("Hidden row" in printed.toString())
    }

    // The manager has one time for all tables, and moves it after each sync that says nothing
    @Test
    fun what_a_failed_sync_missed_is_read_with_the_next_one() = test {
        val app = App()
        assertNull(app.signIn.type())
        app.manager.triggerSync()
        clock = 5_000
        project.isOnline = false
        app.manager.triggerSync()
        project.isOnline = true
        project.since.clear()
        clock = 9_000
        app.engine.pullRemoteChanges(since = 8_000, tables = setOf("favorite_items"))
        assertEquals(setOf("favorite_items", "notes", "custom_list_items", "custom_list_info"), project.since.map { it.first }.toSet())
        assertEquals(setOf(1_234L), project.since.map { it.second }.toSet())
        assertEquals(SyncOutcome(lastSync = 9_000), app.engine.outcome.value)
        // And then it is made up for
        project.since.clear()
        app.engine.pullRemoteChanges(since = 9_500, tables = setOf("favorite_items"))
        assertEquals(listOf("favorite_items" to 9_000L), project.since.toList())
    }

    @OptIn(SupabaseInternal::class)
    @Test
    fun what_was_missed_without_a_session_is_read_with_the_next_one() = test {
        val app = App()
        assertNull(app.signIn.type())
        app.manager.triggerSync()
        val auth = app.clients.clientState.value!!.auth
        val session = auth.sessionStatus.value
        auth.setSessionStatus(SessionStatus.Initializing)
        app.manager.triggerSync()
        auth.setSessionStatus(session)
        project.since.clear()
        app.engine.pullRemoteChanges(since = 8_000, tables = setOf("favorite_items"))
        assertEquals(setOf("favorite_items", "notes", "custom_list_items", "custom_list_info"), project.since.map { it.first }.toSet())
        assertEquals(setOf(1_234L), project.since.map { it.second }.toSet())
    }

    @OptIn(SupabaseInternal::class)
    @Test
    fun a_session_that_is_renewed_in_the_middle_is_the_same() = test {
        val app = App()
        assertNull(app.signIn.type())
        project.before = {
            if (it == "GET favorite_items") {
                val auth = app.clients.clientState.value!!.auth
                val status = auth.sessionStatus.value as SessionStatus.Authenticated
                auth.setSessionStatus(SessionStatus.Authenticated(status.session.copy(refreshToken = "renewed")))
            }
        }
        app.engine.firstSync()
        app.engine.pullRemoteChanges(since = 0)
        assertEquals(SyncOutcome(lastSync = 1_234), app.engine.outcome.value)
    }

    // The manager starts over after each time without a session. Another device can have sent older changes meanwhile.
    @Test
    fun starting_over_reads_everything_again() = test {
        val app = App()
        assertNull(app.signIn.type())
        app.manager.triggerSync()
        project.since.clear()
        app.engine.pullRemoteChanges(since = 0)
        assertEquals(setOf(0L), project.since.map { it.second }.toSet())
        project.since.clear()
        app.engine.pullRemoteChanges(since = 2_000)
        assertEquals(setOf(1_234L), project.since.map { it.second }.toSet())
    }

    @Test
    fun another_missing_column_is_not_the_one_of_the_app() = test {
        val app = App()
        assertNull(app.signIn.type())
        project.isOutdated = true
        app.manager.triggerSync()
        assertEquals(SyncProblem.Outdated, app.engine.outcome.value.problem)
        project.oldColumn = "cover_image_url"
        app.manager.triggerSync()
        assertEquals(SyncProblem.OldTables, app.engine.outcome.value.problem)
    }

    @Test
    fun a_table_that_is_off_is_no_sync() = test {
        disabled.value = setOf("notes")
        val app = App()
        assertNull(app.signIn.type())
        app.manager.triggerSync()
        clock = 5_000
        app.engine.pullRemoteChanges(since = 4_000, tables = setOf("notes"))
        assertEquals(SyncOutcome(lastSync = 1_234), app.engine.outcome.value)
    }

    @Test
    fun another_account_after_signing_out() = test {
        project.add("both", chapters = 3, updatedAt = 10)
        project.add("both", chapters = 7, updatedAt = 10, account = "other@example.com")
        val app = App()
        assertNull(app.signIn.type())
        app.manager.triggerSync()
        items.insertFavorite(favorite("here", 1, updatedAt = 5, isDirty = true))
        items.insertFavorite(favorite("both", 3, updatedAt = 100, isDirty = true).copy(isDeleted = true))
        app.signIn.signOut()

        // Also after a restart
        val next = App()
        next.hasNoSession()
        assertNull(next.signIn.type(email = "other@example.com"))
        next.manager.triggerSync()
        fun of(account: String) = project.rows.getValue("favorite_items").filter { it["user_id"]!!.jsonPrimitive.content == account }
        val rows = of("other@example.com").associate { it["url"]!!.jsonPrimitive.content to (it["is_deleted"]?.jsonPrimitive?.boolean == true) }
        // What is on the TV is added, but a deletion was meant for the first account
        assertEquals(mapOf("both" to false, "here" to false), rows)
        assertEquals(mapOf("both" to 7, "here" to 1), favoritesHere())
    }

    @Test
    fun whose_data_it_is_is_stored_at_once_and_off_the_main_thread() = runBlocking {
        val app = App()
        assertNull(app.signIn.type())
        app.engine.firstSync()
        assertTrue(commits.isNotEmpty())
        assertFalse(Looper.getMainLooper().thread in commits)
    }

    @Test
    fun a_deletion_reaches_the_same_account_later() = test {
        project.add("both", chapters = 3, updatedAt = 10)
        val app = App()
        assertNull(app.signIn.type())
        app.manager.triggerSync()
        items.insertFavorite(favorite("both", 3, updatedAt = 100, isDirty = true).copy(isDeleted = true))
        app.signIn.signOut()
        assertNull(app.signIn.type())
        app.manager.triggerSync()
        assertTrue(project.rows.getValue("favorite_items").single()["is_deleted"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun signing_out_waits_for_a_sign_in() = test {
        val app = App()
        val gate = CompletableDeferred<Unit>()
        project.before = { if (it == "POST token") gate.await() }
        val signingIn = async { app.signIn.type() }
        while (requests("POST token") == 0) delay(5.milliseconds)
        val signingOut = async(start = CoroutineStart.UNDISPATCHED) { app.signIn.signOut() }
        assertNull(withTimeoutOrNull(300.milliseconds) { signingOut.join() })
        gate.complete(Unit)
        assertNull(signingIn.await())
        signingOut.await()
        assertEquals(SyncAccount.SignedOut, app.signIn.account.first { it != SyncAccount.Checking })
    }

    @Test
    fun a_change_during_a_sync_gets_another_one() = test {
        disabled.value = setOf("notes", "custom_list_items")
        val app = App()
        assertNull(app.signIn.type())
        app.engine.firstSync()
        val gate = CompletableDeferred<Unit>()
        project.before = { if (it == "GET favorite_items") gate.await() }
        val before = requests("GET favorite_items")
        val work = AccountWork(app.signIn, app.manager, app.online, app.notifier, emptyFlow())
        work.syncNow()
        while (requests("GET favorite_items") == before) delay(5.milliseconds)
        disabled.value = setOf("custom_list_items")
        work.syncChanges()
        disabled.value = emptySet()
        work.syncChanges()
        gate.complete(Unit)
        withTimeout(10.seconds) { while (requests("GET notes") == 0 || requests("GET custom_list_items") == 0) delay(5.milliseconds) }
    }

    @Test
    fun internet_that_comes_back_starts_a_sync() = test {
        val app = App()
        assertNull(app.signIn.type())
        app.engine.firstSync()
        val before = requests("GET favorite_items")
        val restored = MutableSharedFlow<Unit>()
        val work = AccountWork(app.signIn, app.manager, app.online, app.notifier, restored)
        withTimeout(10.seconds) {
            restored.subscriptionCount.first { it == 1 }
            restored.emit(Unit)
            while (requests("GET favorite_items") == before) delay(5.milliseconds)
        }
        work.isSyncing.first { !it }
    }

    // There the manager only looks for changes after its first pause
    @Test
    fun a_sign_in_on_a_metered_network_syncs_at_once() = test {
        network.value = Connectivity.Status.Connected(true)
        val app = App()
        app.manager.start()
        AccountWork(app.signIn, app.manager, app.online, app.notifier, emptyFlow()).signIn(PROJECT, "key", "me@example.com", PASSWORD)
        app.engine.outcome.first { it.lastSync != null }
    }

    /** On its own scope, so that it goes on without the page. */
    @Test
    fun what_the_pages_start_runs_once() = test {
        val app = App()
        val work = AccountWork(app.signIn, app.manager, app.online, app.notifier, emptyFlow())
        app.manager.start()
        val gate = CompletableDeferred<Unit>()
        project.before = { if (it == "POST token" || it == "GET favorite_items") gate.await() }
        repeat(2) { work.signIn(PROJECT, "key", "me@example.com", PASSWORD) }
        work.signOut()
        assertEquals(listOf("Wait until “Sign in” is done"), app.messages())
        assertEquals(AccountWorkState(running = AccountTask.SignIn), work.state.value)
        gate.complete(Unit)
        assertEquals(AccountWorkState(last = AccountTask.SignIn), work.state.first { it.running == null })
        assertEquals(1, project.requests.count { it == "POST token" })
        // Signing in is followed by the first sync
        app.engine.outcome.first { it.lastSync != null }
        app.manager.syncState.first { it is SyncState.Idle }
        delay(200.milliseconds)
        work.isSyncing.first { !it }
        // The manager does it by itself, once: before sending, and for what is new
        assertEquals(2, project.requests.count { it == "GET favorite_items" })

        val second = CompletableDeferred<Unit>()
        val before = project.requests.count { it == "GET favorite_items" }
        project.before = { if (it == "GET favorite_items") second.await() }
        repeat(3) { work.syncNow() }
        assertTrue(work.isSyncing.first { it })
        while (project.requests.count { it == "GET favorite_items" } == before) delay(5.milliseconds)
        // Also when the app itself started it
        app.manager.syncState.first { it is SyncState.Syncing }
        app.notifier.dismissAll()
        work.syncNow()
        assertEquals(listOf("Wait until the sync is done"), app.messages())
        second.complete(Unit)
        work.isSyncing.first { !it }
        assertEquals(before + 1, project.requests.count { it == "GET favorite_items" })

        work.signOut()
        assertEquals(AccountWorkState(last = AccountTask.SignOut), work.state.first { it.running == null && it.last == AccountTask.SignOut })
        assertFalse(app.auth.isLoggedIn())
        project.refusal = "weak_password"
        work.createAccount(PROJECT, "key", "me@example.com", PASSWORD)
        assertEquals(SyncProblem.WeakPassword, work.state.first { it.last == AccountTask.CreateAccount }.problem)
        work.forgetLast()
        assertEquals(AccountWorkState(), work.state.value)
    }

    // endregion

    @Test
    fun the_password_is_gone() = test {
        val app = App()
        app.manager.start()
        app.signIn.signIn(sync(password = "wrong-$PASSWORD"))
        app.hasNoSession()
        app.signIn.signIn(sync(key = "another"))
        app.hasNoSession()
        project.isOnline = false
        app.signIn.signIn(sync())
        app.hasNoSession()
        project.isOnline = true
        assertNull(app.signIn.signIn(sync()))
        app.signIn.signOut()
        app.signIn.type(password = "wrong-$PASSWORD")
        project.refusal = "weak_password"
        app.signIn.createAccount(PROJECT, "key", "me@example.com", PASSWORD)
        project.refusal = null
        assertNull(app.signIn.type())

        // Whatever the project answered
        assertEquals(emptyList<String>(), stored.toList())
        val application = ApplicationProvider.getApplicationContext<Context>()
        val files = listOf(File(application.applicationInfo.dataDir), application.filesDir, temporary.root).flatMap { it.walk().filter(File::isFile) }
        assertTrue("$files", files.any { "shared_prefs" in it.path })
        assertEquals(emptyList<File>(), files.filter { PASSWORD in it.readText(Charsets.ISO_8859_1) })
        assertFalse(PASSWORD in credentials.saved.value.toString())
        assertFalse(PASSWORD in printed.toString())
        val logs = ShadowLog.getLogs().map { "${it.msg} ${it.throwable?.stackTraceToString()}" }
        assertEquals(emptyList<String>(), logs.filter { PASSWORD in it })
    }

    @Test
    fun the_tv_never_asks_the_password_store() = test {
        assertFalse(NoCredentialSignIn.isSupported)
        NoCredentialSignIn.savePassword("me@example.com", PASSWORD, null)
        assertEquals(
            CredentialSignInResult.NoCredentials,
            NoCredentialSignIn.signInWithSavedPassword(null),
        )
    }
}
