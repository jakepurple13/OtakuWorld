package com.programmersbox.kmpuiviews.domain

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.currentAppVersion
import io.ktor.client.HttpClient
import io.ktor.client.request.head
import io.ktor.http.contentLength
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

private const val SNOOZE_MILLIS = 3 * 24 * 60 * 60 * 1000L

fun shouldPrompt(
    installed: String,
    offered: String?,
    skipped: String,
    snoozedUntil: Long,
    nowMillis: Long,
): Boolean = offered != null &&
        AppUpdate.checkForUpdate(installed, offered) &&
        offered != skipped &&
        nowMillis > snoozedUntil

/** Work queued for a version that is already installed (or older) must not run again after the app updates. */
fun isStaleUpdateWork(installed: String, targetVersion: String?): Boolean =
    targetVersion != null && !AppUpdate.checkForUpdate(installed, targetVersion)

/** The cached APK keeps the same name for every release, so only one newer than the installed app may be installed. */
fun isCachedApkUsable(archiveVersion: String?, installedVersion: String): Boolean =
    archiveVersion != null && AppUpdate.checkForUpdate(installedVersion, archiveVersion)

class AppUpdateRepository(
    private val appUpdateCheck: AppUpdateCheck,
    private val dataStoreHandling: DataStoreHandling,
    private val installedVersion: () -> String = ::currentAppVersion,
    private val clock: Clock = Clock.System,
    private val fetch: suspend () -> AppUpdate.AppUpdates? = { AppUpdate.getUpdate() },
    private val client: HttpClient = HttpClient(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private var inFlight: Deferred<AppUpdate.AppUpdates?>? = null

    private val _offered = MutableStateFlow<AppUpdate.AppUpdates?>(null)
    val offered: StateFlow<AppUpdate.AppUpdates?> = _offered.asStateFlow()

    private val _lastCheckedMillis = MutableStateFlow<Long?>(null)
    val lastCheckedMillis: StateFlow<Long?> = _lastCheckedMillis.asStateFlow()

    private val _lastCheckFailed = MutableStateFlow(false)
    val lastCheckFailed: StateFlow<Boolean> = _lastCheckFailed.asStateFlow()

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    val skippedVersion: Flow<String> = dataStoreHandling.skippedUpdateVersion.asFlow()

    val promptedUpdate: Flow<AppUpdate.AppUpdates?> = combine(
        offered,
        skippedVersion,
        dataStoreHandling.updateSnoozedUntil.asFlow(),
    ) { offered, skipped, snoozedUntil ->
        offered.takeIf {
            shouldPrompt(
                installed = installedVersion(),
                offered = it?.updateRealVersion,
                skipped = skipped,
                snoozedUntil = snoozedUntil,
                nowMillis = clock.now().toEpochMilliseconds(),
            )
        }
    }

    /** Concurrent callers share one fetch. */
    suspend fun check(): AppUpdate.AppUpdates? {
        val call = lock.withLock {
            inFlight ?: scope.async { doCheck() }.also { inFlight = it }
        }
        return try {
            call.await()
        } finally {
            lock.withLock { if (inFlight === call) inFlight = null }
        }
    }

    private suspend fun doCheck(): AppUpdate.AppUpdates? {
        _isChecking.value = true
        try {
            val update = fetch()
            _lastCheckFailed.value = update == null
            if (update == null) return _offered.value
            appUpdateCheck.updateAppCheck.value = update
            _offered.value = update?.takeIf {
                AppUpdate.checkForUpdate(installedVersion(), it.updateRealVersion.orEmpty())
            }
            _lastCheckedMillis.value = clock.now().toEpochMilliseconds()
            return update
        } finally {
            _isChecking.value = false
        }
    }

    suspend fun skip(version: String) = dataStoreHandling.skippedUpdateVersion.set(version)

    suspend fun undoSkip() = dataStoreHandling.skippedUpdateVersion.set("")

    suspend fun snooze() = dataStoreHandling.updateSnoozedUntil.set(clock.now().toEpochMilliseconds() + SNOOZE_MILLIS)

    suspend fun apkSize(url: String): Long? = runCatching { client.head(url).contentLength() }.getOrNull()
}
