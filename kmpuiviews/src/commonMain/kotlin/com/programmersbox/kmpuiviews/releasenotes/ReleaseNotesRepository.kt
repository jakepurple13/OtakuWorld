package com.programmersbox.kmpuiviews.releasenotes

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlin.time.Clock

data class ReleaseNotesState(
    val versions: List<ChangelogVersion>? = null,
    val fetchedAtMillis: Long? = null,
    val isRefreshing: Boolean = false,
)

class ReleaseNotesRepository(
    private val store: ReleaseNotesStore,
    private val client: HttpClient = HttpClient(),
    private val clock: Clock = Clock.System,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val _state = MutableStateFlow(ReleaseNotesState())
    val state: StateFlow<ReleaseNotesState> = _state.asStateFlow()

    private val loadMutex = Mutex()

    private val refreshMutex = Mutex()
    private var inFlight: Deferred<Boolean>? = null

    suspend fun loadSaved() {
        loadMutex.withLock { loadSavedLocked() }
    }

    private suspend fun loadSavedLocked() {
        val saved = store.read() ?: return
        val versions = ChangelogParser.parse(saved.markdown)
        if (versions.isEmpty()) return
        // Re-read every call: another process (the Desktop headless task) may have written a newer copy.
        // Never replace data that is at least as new, e.g. from a refresh that finished first.
        _state.update {
            val current = it.fetchedAtMillis
            if (it.versions != null && current != null && current >= saved.fetchedAtMillis) it
            else it.copy(versions = versions, fetchedAtMillis = saved.fetchedAtMillis)
        }
    }

    /** @return true when a new copy was saved. Concurrent callers share one repository-owned fetch. */
    suspend fun refresh(): Boolean {
        val job = refreshMutex.withLock {
            inFlight ?: run {
                _state.update { it.copy(isRefreshing = true) }
                scope.async {
                    try {
                        fetchAndSave()
                    } catch (e: TimeoutCancellationException) {
                        false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    } finally {
                        withContext(NonCancellable) {
                            refreshMutex.withLock { inFlight = null }
                            _state.update { it.copy(isRefreshing = false) }
                        }
                    }
                }.also { inFlight = it }
            }
        }
        return job.await()
    }

    private suspend fun fetchAndSave(): Boolean {
        val body = withTimeout(REQUEST_TIMEOUT_MS) {
            val response = client.get(CHANGELOG_URL)
            if (!response.status.isSuccess()) return@withTimeout null
            response.bodyAsText()
        } ?: return false
        val versions = ChangelogParser.parse(body)
        if (versions.isEmpty()) return false
        val now = clock.now().toEpochMilliseconds()
        store.write(SavedReleaseNotes(body, now))
        _state.update { it.copy(versions = versions, fetchedAtMillis = now) }
        return true
    }

    private companion object {
        const val CHANGELOG_URL =
            "https://raw.githubusercontent.com/jakepurple13/OtakuWorld/develop/CHANGELOG.md"
        const val REQUEST_TIMEOUT_MS = 30_000L
    }
}
