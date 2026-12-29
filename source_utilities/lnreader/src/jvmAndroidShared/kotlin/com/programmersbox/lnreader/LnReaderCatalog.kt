package com.programmersbox.lnreader

import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.RepoCheck
import com.programmersbox.lnreader.repo.LN_PACKAGE_PREFIX
import com.programmersbox.lnreader.repo.LnRepoClient
import com.programmersbox.lnreader.repo.lnPackageName
import com.programmersbox.lnreader.repo.sha256Hex
import com.programmersbox.lnreader.runtime.LnPluginCalls
import com.programmersbox.lnreader.runtime.LnPluginException
import com.programmersbox.lnreader.runtime.LnPluginInfo
import com.programmersbox.lnreader.runtime.LnPluginRuntime
import com.programmersbox.lnreader.runtime.LnRuntime
import com.programmersbox.lnreader.runtime.LnStorage
import com.programmersbox.lnreader.runtime.OkHttpLnFetcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The one that the app's other native catalogs send, see `NetworkHelper.DEFAULT_USER_AGENT`. */
private const val USER_AGENT =
    "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Mobile Safari/537.36"

/** Plugins whose code is checked at once. More than one, so that a plugin that hangs does not hold up the others. */
private const val PARALLEL_CHECKS = 4

/** A check that the app did not survive this often is not tried again, because the plugin may be the reason. */
private const val MAX_OPEN_CHECKS = 2

/** How long a finished check waits for the other ones, so that the app loads its sources once for all of them. */
private val RELOAD_WAIT = 1.seconds

/** Settings are often saved in a row, for example while the user types. */
private val INFO_DELAY = 500.milliseconds

/**
 * The installed plugins as sources. This is the only place that decides whether a plugin's code may run: its repo has
 * to be trusted, which only [UntrustedLnReaderApiService.trust] does.
 *
 * A plugin is identified by its repo key and id. Its package name can be forged, so it never decides anything alone.
 */
class LnReaderCatalog internal constructor(
    private val repoClient: LnRepoClient,
    private val store: LnPluginStore,
    private val cacheRoot: File,
    /** Repo keys. */
    private val trustedRepos: suspend () -> Set<String>,
    private val addTrustedRepo: suspend (repoKey: String) -> Unit,
    /** Makes the app call [initialize] and read [getSources] again. */
    private val reloadSources: suspend () -> Unit,
    private val newRuntime: (plugin: InstalledLnPlugin, code: String, storage: LnStorage) -> LnRuntime,
    private val reloadWait: Duration = RELOAD_WAIT,
) : KmpExternalCustomApiServicesCatalog, LnSettingsAccess {

    /** @param client for the requests of the plugins */
    constructor(
        settings: NewSettingsHandling,
        repoClient: LnRepoClient,
        store: LnPluginStore,
        cacheRoot: File,
        client: OkHttpClient,
        reloadSources: suspend () -> Unit,
    ) : this(
        repoClient = repoClient,
        store = store,
        cacheRoot = cacheRoot,
        trustedRepos = { settings.trustedLnReaderRepos.first().toSet() },
        addTrustedRepo = { settings.addTrustedLnReaderRepo(it) },
        reloadSources = reloadSources,
        newRuntime = { plugin, code, storage ->
            LnPluginRuntime(plugin.entry.id, code, OkHttpLnFetcher(client, USER_AGENT), storage)
        },
    )

    private data class Key(val repoKey: String, val id: String)

    /** What the sources of one installed version share, also when they are made again. */
    private class Loaded(@Volatile var plugin: InstalledLnPlugin, val runtime: LnInstalledRuntime) {
        /** Null for a plugin without settings. Its file was read, so it can be used on the main thread. */
        @Volatile
        var storage: LnStorage? = null
        val infoJob = AtomicReference<Job>()

        /** Held while a new info is saved. */
        val infoLock = Mutex()
    }

    /** The calls of the plugin [key], in the version that is installed and trusted when they are made. */
    private inner class CurrentPlugin(private val key: Key, private val name: String) : LnPluginCalls {
        override suspend fun popularNovels(page: Int, latest: Boolean) = runtime().popularNovels(page, latest)
        override suspend fun searchNovels(term: String, page: Int) = runtime().searchNovels(term, page)
        override suspend fun parseNovel(path: String) = runtime().parseNovel(path)
        override suspend fun parsePage(path: String, page: String) = runtime().parsePage(path, page)
        override suspend fun parseChapter(path: String) = runtime().parseChapter(path)

        private suspend fun runtime(): LnRuntime {
            // During an update there is none until the lock is free.
            val loaded = loaded[key] ?: mutex.withLock { loaded[key] }
            if (loaded != null && key.repoKey in trustedRepos()) return loaded.runtime
            throw LnPluginException(
                when {
                    installed().none { it.key == key } -> "$name is not installed any more"
                    key.repoKey !in trustedRepos() -> "$name does not run, because its repo is not trusted: ${key.repoKey}"
                    else -> "$name is not loaded. Look at it in Extensions"
                },
            )
        }
    }

    /** [claimed] is set by whoever gets to run the plugin's code: this [job] when its turn comes, or one that goes first. */
    private class Check(val job: Job, val claimed: AtomicBoolean)

    override val name: String = "LNReader"
    override val hasRemoteSources: Boolean = true

    private val scope = CoroutineScope(
        // A failed check or reload must not take the app down.
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> e.printStackTrace() },
    )

    /** Held while [sources] is made. */
    private val mutex = Mutex()

    /** Changes only under [mutex]. */
    private val loaded = ConcurrentHashMap<Key, Loaded>()
    private val caches = ConcurrentHashMap<Key, LnChapterCache>()

    /** Running checks of plugins that were installed before their repo was trusted. */
    private val checks: ConcurrentMap<Key, Check> = ConcurrentHashMap()
    private val checkLimit = Semaphore(PARALLEL_CHECKS)

    /** Why the result of a check could not be saved. */
    private val unsavedChecks = ConcurrentHashMap<Key, String>()

    /** Changes only under [mutex]. No check starts for these. */
    private val uninstalling = mutableSetOf<Key>()

    /** Holds at most one request, so that all requests during a reload lead to one more. */
    private val reloadRequests = Channel<Unit>(Channel.CONFLATED)

    /** By plugin id. Held during an install or uninstall, because an id can only be installed from one repo. */
    private val idLocks = ConcurrentHashMap<String, Mutex>()

    @Volatile
    private var sources: List<KmpSourceInformation> = emptyList()

    init {
        scope.launch {
            for (request in reloadRequests) {
                withTimeoutOrNull(reloadWait) { checks.values.map { it.job }.joinAll() }
                reloadRequests.tryReceive()
                try {
                    reloadSources()
                } catch (e: Throwable) {
                    // The code of other extensions throws Errors too, and this has to keep running.
                    currentCoroutineContext().ensureActive()
                    e.printStackTrace()
                }
            }
        }
    }

    override suspend fun initialize() = refresh()

    override fun getSources(): List<KmpSourceInformation> = sources

    override suspend fun getRemoteSources(customUrls: List<String>): List<KmpRemoteSources> = repoClient.fetch(customUrls)

    override suspend fun checkRepo(url: String): RepoCheck = repoClient.check(url)

    override suspend fun install(remote: KmpRemoteSources): Boolean {
        val (repoKey, entry) = repoClient.pluginFor(remote.downloadLink) ?: run {
            // Claim our own by throwing, so that the APK installer never receives one.
            check(!remote.packageName.startsWith(LN_PACKAGE_PREFIX)) { "Unknown LNReader plugin link; refresh the repo" }
            return false
        }
        val key = Key(repoKey, entry.id)
        idLock(entry.id).withLock {
            val old = installed().firstOrNull { it.entry.id == entry.id }
            check(old == null || old.repoKey == repoKey) { "Uninstall ${old?.entry?.name} from ${old?.repoKey} first" }
            val verify: (suspend (String) -> LnPluginInfo)? =
                if (repoKey in trustedRepos()) ({ code -> inspect(InstalledLnPlugin(repoKey, entry), code) }) else null
            var finished = false
            try {
                store.install(repoKey, entry, verify)
                finished = true
            } finally {
                // A cancelled install can be recorded all the same.
                withContext(NonCancellable) {
                    val changed = finished || installed().firstOrNull { it.key == key } != old
                    refresh(changed = key.takeIf { changed })
                    if (changed && !finished) requestReload()
                }
            }
        }
        return true
    }

    override suspend fun uninstall(source: KmpSourceInformation): Boolean {
        val id = find(source)?.entry?.id ?: return false
        return idLock(id).withLock {
            val plugin = find(source) ?: return@withLock false
            withContext(NonCancellable) {
                mutex.withLock { uninstalling += plugin.key }
                try {
                    checks[plugin.key]?.job?.cancelAndJoin()
                    mutex.withLock {
                        unsavedChecks -= plugin.key
                        unloadLocked(plugin.key)
                    }
                    store.uninstall(plugin)
                } finally {
                    mutex.withLock { uninstalling -= plugin.key }
                    refresh()
                }
                (caches.remove(plugin.key) ?: newCache(plugin.key)).deleteAll()
            }
            true
        }
    }

    override fun settings(serviceName: String): List<LnPluginSetting>? {
        val plugin = pluginOf(serviceName) ?: return null
        val storage = loaded[plugin.key]?.storage
        val declared = plugin.info?.settings.orEmpty()
        return parsePluginSettings(declared.mapValues { (key, setting) -> withSavedValue(setting, storage?.get(key)) })
    }

    override suspend fun save(serviceName: String, key: String, value: JsonElement) {
        val plugin = requireNotNull(pluginOf(serviceName)) { "$serviceName is not installed" }
        val settings = parsePluginSettings(plugin.info?.settings.orEmpty())
        require(settings.any { it.key == key }) { "${plugin.entry.name} has no setting $key" }
        val loaded = loaded[plugin.key]
        val storage = requireNotNull(loaded?.storage) { "$serviceName is not installed" }
        // Not in the caller's scope, because the screen can be closed before this is done.
        scope.async {
            // The format of `@libs/storage`.
            val item = buildJsonObject {
                put("created", Instant.now().toString())
                put("value", value)
            }
            val old = storage.get(key)
            storage.set(key, item.toString())
            try {
                storage.flush()
            } catch (e: IOException) {
                // The app shows the old value again, so the plugin must not see the new one.
                if (old == null) storage.remove(key) else storage.set(key, old)
                throw e
            }
            loaded.runtime.restart()
            val update = scope.launch {
                delay(INFO_DELAY)
                updateInfo(plugin, loaded)
            }
            loaded.infoJob.getAndSet(update)?.cancel()
        }.await()
    }

    /** Some plugins read their site or image headers from their settings. */
    private suspend fun updateInfo(plugin: InstalledLnPlugin, loaded: Loaded) {
        if (plugin.repoKey !in trustedRepos()) return
        val info = try {
            loaded.runtime.info()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            // The next call shows the error. What is known about the plugin stays.
            println("LnReaderCatalog: ${plugin.entry.name} does not load with its new settings: ${e.message}")
            return
        }
        // Once this is saved, a later refresh sees no change, so the reload must follow even if that one cancels this.
        withContext(NonCancellable) {
            loaded.infoLock.withLock {
                val current = installed().firstOrNull { it.key == plugin.key }
                if (current == null || current.entry != plugin.entry || current.info == info) return@withLock
                store.saveCheck(current, Result.success(info))
                requestReload()
            }
        }
    }

    private fun requestReload() {
        reloadRequests.trySend(Unit)
    }

    /**
     * Makes the sources again from what is installed and trusted. Runs no plugin code itself, but starts missing checks.
     * The one of [urgent] does not queue. The runtime of [changed] is closed first, whatever its version is.
     */
    private suspend fun refresh(urgent: Key? = null, changed: Key? = null) = withContext(Dispatchers.IO) {
        mutex.withLock {
            changed?.let {
                unsavedChecks -= it
                unloadLocked(it)
            }
            // One that still waits for its turn is started again below.
            urgent?.let(checks::get)?.takeIf { it.claimed.compareAndSet(false, true) }?.job?.cancelAndJoin()
            val trusted = trustedRepos()
            val installed = store.installed()
            val usable = installed.filter { it.repoKey in trusted && it.info != null }.associate { it.key to it.entry }
            loaded.filter { (key, loaded) -> usable[key] != loaded.plugin.entry }.keys.forEach { unloadLocked(it) }
            sources = installed.map { toSource(it, it.repoKey in trusted, urgent) }
        }
    }

    private suspend fun unloadLocked(key: Key) = withContext(NonCancellable) {
        loaded.remove(key)?.runtime?.close()
    }

    private fun toSource(plugin: InstalledLnPlugin, trusted: Boolean, urgent: Key?): KmpSourceInformation {
        val failure = unsavedChecks[plugin.key] ?: plugin.loadError ?: CLOSED_MESSAGE.takeIf { plugin.openChecks >= MAX_OPEN_CHECKS }
        val service = when {
            !trusted -> placeholder(plugin, "Untrusted repo: ${plugin.repoKey}", canTrust = true)
            plugin.info != null -> try {
                service(plugin, plugin.info)
            } catch (e: Exception) {
                e.printStackTrace()
                placeholder(plugin, "Failed to load: ${e.message ?: e}")
            }

            plugin.key in checks || plugin.key in uninstalling -> placeholder(plugin, "Checking the plugin", isChecking = true)
            failure != null -> placeholder(plugin, "Failed to load: $failure")
            else -> {
                startCheck(plugin, queue = plugin.key != urgent)
                placeholder(plugin, "Checking the plugin", isChecking = true)
            }
        }
        return KmpSourceInformation(
            apiService = service,
            name = if (service is UntrustedLnReaderApiService) "${service.displayName} (${service.reason})" else service.displayName,
            icon = null,
            packageName = plugin.packageName,
            catalog = this,
            version = plugin.entry.version,
        )
    }

    private fun service(plugin: InstalledLnPlugin, info: LnPluginInfo): KmpApiService {
        val loaded = loaded.getOrPut(plugin.key) {
            Loaded(
                plugin = plugin,
                runtime = LnInstalledRuntime(plugin.entry.name, scope) { newRuntime(plugin, store.code(plugin), store.storage(plugin)) },
            )
        }
        loaded.plugin = plugin
        val newCache = caches.getOrPut(plugin.key) { newCache(plugin.key) }
        val current = { this.loaded[plugin.key]?.plugin ?: plugin }
        val calls = CurrentPlugin(plugin.key, plugin.entry.name)
        // Once the plugin is uninstalled, the old one saves nothing more.
        val cache = { caches[plugin.key] ?: newCache }
        if (parsePluginSettings(info.settings).isEmpty()) return LnReaderApiService(current, calls, cache, USER_AGENT)
        if (loaded.storage == null) loaded.storage = store.storage(plugin).also { it.keys() }
        return ConfigurableLnReaderApiService(current, calls, cache, USER_AGENT)
    }

    private fun placeholder(plugin: InstalledLnPlugin, reason: String, canTrust: Boolean = false, isChecking: Boolean = false) =
        UntrustedLnReaderApiService(plugin, reason, canTrust, isChecking, onTrust = { if (canTrust) trust(plugin) })

    private suspend fun trust(plugin: InstalledLnPlugin) {
        addTrustedRepo(plugin.repoKey)
        refresh(urgent = plugin.key)
        // The app still shows it as untrusted, and the check can take a while.
        requestReload()
        checks[plugin.key]?.job?.join()
        refresh()
    }

    private fun startCheck(plugin: InstalledLnPlugin, queue: Boolean) {
        val claimed = AtomicBoolean(!queue)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (queue) {
                    checkLimit.withPermit { if (claimed.compareAndSet(false, true)) check(plugin) }
                } else {
                    check(plugin)
                }
            } catch (e: Throwable) {
                currentCoroutineContext().ensureActive()
                // Without this, the reload would start the same check again.
                unsavedChecks[plugin.key] = e.message ?: e.toString()
            }
        }
        val check = Check(job, claimed)
        checks[plugin.key] = check
        job.invokeOnCompletion {
            checks.remove(plugin.key, check)
            requestReload()
        }
        job.start()
    }

    private suspend fun check(plugin: InstalledLnPlugin) {
        // The check may have waited for a long time.
        if (plugin.repoKey !in trustedRepos()) return
        try {
            if (!store.beginCheck(plugin)) return
            val result = runCatching { inspect(plugin, store.code(plugin)) }
            currentCoroutineContext().ensureActive()
            store.saveCheck(plugin, result)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { store.cancelCheck(plugin) }
            throw e
        }
    }

    /** Runs [code] in a runtime of its own. Only for plugins of trusted repos. */
    private suspend fun inspect(plugin: InstalledLnPlugin, code: String): LnPluginInfo = withContext(Dispatchers.IO) {
        val runtime = newRuntime(plugin, code, store.storage(plugin))
        try {
            runtime.info()
        } catch (e: CancellationException) {
            // Only a cancelled caller is cancelled. For all others this is a check that failed.
            currentCoroutineContext().ensureActive()
            throw LnPluginException("The check was cut off")
        } finally {
            withContext(NonCancellable) { runtime.close() }
        }
    }

    private suspend fun installed(): List<InstalledLnPlugin> = withContext(Dispatchers.IO) { store.installed() }

    /** The installed plugin that [source] stands for. With only a package name, null when more than one has it. */
    private suspend fun find(source: KmpSourceInformation): InstalledLnPlugin? {
        val key = when (val service = source.apiService) {
            is LnReaderApiService -> service.plugin.key
            is UntrustedLnReaderApiService -> service.plugin.key
            else -> null
        }
        return installed().filter { if (key != null) it.key == key else it.packageName == source.packageName }.singleOrNull()
    }

    private fun pluginOf(serviceName: String): InstalledLnPlugin? =
        sources.mapNotNull { it.apiService as? LnReaderApiService }.singleOrNull { it.serviceName == serviceName }?.plugin

    private fun idLock(id: String) = idLocks.computeIfAbsent(id) { Mutex() }

    private fun newCache(key: Key) = LnChapterCache(File(File(cacheRoot, key.repoKey.sha256Hex()), key.id))

    private val InstalledLnPlugin.key get() = Key(repoKey, entry.id)

    private val InstalledLnPlugin.packageName get() = lnPackageName(repoKey, entry.id)
}

private const val CLOSED_MESSAGE = "The app closed each time the plugin was checked. Uninstall it and install it again."

/** The declared [setting] with the value in [item], which is what `@libs/storage` keeps. An unusable one is ignored. */
private fun withSavedValue(setting: JsonElement, item: String?): JsonElement {
    if (setting !is JsonObject || item == null) return setting
    val saved = try {
        Json.parseToJsonElement(item) as? JsonObject
    } catch (_: SerializationException) {
        null
    }
    val expires = (saved?.get("expires") as? JsonPrimitive)?.longOrNull
    val value = saved?.get("value")?.takeIf { expires == null || System.currentTimeMillis() <= expires } ?: return setting
    val fits = when (setting["type"]) {
        JsonPrimitive("Switch") -> (value as? JsonPrimitive)?.booleanOrNull != null
        JsonPrimitive("CheckboxGroup") -> value is JsonArray
        else -> value is JsonPrimitive && value != JsonNull
    }
    return if (fits) JsonObject(setting + ("value" to value)) else setting
}
