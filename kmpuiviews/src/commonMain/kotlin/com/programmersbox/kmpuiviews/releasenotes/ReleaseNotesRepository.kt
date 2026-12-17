package com.programmersbox.kmpuiviews.releasenotes

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CompletableDeferred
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
) {
    private val _state = MutableStateFlow(ReleaseNotesState())
    val state: StateFlow<ReleaseNotesState> = _state.asStateFlow()

    private val loadMutex = Mutex()
    private var loaded = false

    private val refreshMutex = Mutex()
    private var inFlight: CompletableDeferred<Boolean>? = null

    suspend fun loadSaved() {
        loadMutex.withLock { loadSavedLocked() }
    }

    private suspend fun loadSavedLocked() {
        if (loaded) return
        val saved = store.read() ?: return
        val versions = ChangelogParser.parse(saved.markdown)
        if (versions.isEmpty()) return
        // A refresh that finished first already has newer data.
        _state.update {
            if (it.versions != null) it
            else it.copy(versions = versions, fetchedAtMillis = saved.fetchedAtMillis)
        }
        loaded = true
    }

    /** @return true when a new copy was saved. */
    suspend fun refresh(): Boolean {
        val mine = CompletableDeferred<Boolean>()
        val running = refreshMutex.withLock {
            inFlight ?: run { inFlight = mine; null }
        }
        if (running != null) return running.await()

        _state.update { it.copy(isRefreshing = true) }
        val result = try {
            fetchAndSave()
        } catch (_: TimeoutCancellationException) {
            false
        } catch (e: CancellationException) {
            mine.cancel(e)
            throw e
        } catch (_: Exception) {
            false
        } finally {
            refreshMutex.withLock { inFlight = null }
            _state.update { it.copy(isRefreshing = false) }
        }
        mine.complete(result)
        return result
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
