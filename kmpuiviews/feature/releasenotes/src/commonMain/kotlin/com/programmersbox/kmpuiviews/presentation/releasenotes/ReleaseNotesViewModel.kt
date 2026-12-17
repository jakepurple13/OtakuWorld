package com.programmersbox.kmpuiviews.presentation.releasenotes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Clock

enum class ReleaseNotesMessage { RefreshFailed }

data class ReleaseNotesListState(
    val cards: List<VersionCard> = emptyList(),
    val checked: CheckedLabel = CheckedLabel.Never,
    val isRefreshing: Boolean = false,
    val isFirstLoad: Boolean = true,
    val loadFailed: Boolean = false,
)

class ReleaseNotesViewModel(
    private val repository: ReleaseNotesRepository,
    private val buildInfo: ReleaseNotesBuildInfo,
    private val clock: Clock = Clock.System,
    /** Re-derives the "checked" label over time; emits once immediately. */
    ticker: Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(60_000)
        }
    },
) : ViewModel() {

    private val isFirstLoad = MutableStateFlow(true)
    private val loadFailed = MutableStateFlow(false)
    private val messageChannel = Channel<ReleaseNotesMessage>(Channel.BUFFERED)

    val messages: Flow<ReleaseNotesMessage> = messageChannel.receiveAsFlow()

    val state: StateFlow<ReleaseNotesListState> = combine(
        repository.state, isFirstLoad, loadFailed, ticker,
    ) { notes, first, failed, _ ->
        val versions = notes.versions.orEmpty()
        val app = ChangelogApp.fromAppName(buildInfo.appName)
        val installed = installedVersionName(versions, buildInfo.version, buildInfo.isPrerelease)
        ReleaseNotesListState(
            cards = versions.map { version ->
                val entries = version.entries.forApp(app)
                VersionCard(
                    name = version.name,
                    date = version.date,
                    isUnreleased = version.isUnreleased,
                    isInstalled = version.name == installed,
                    total = entries.size,
                    counts = kindCounts(entries),
                )
            },
            checked = checkedLabel(notes.fetchedAtMillis, clock.now().toEpochMilliseconds(), notes.isRefreshing),
            isRefreshing = notes.isRefreshing,
            isFirstLoad = first,
            loadFailed = failed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReleaseNotesListState())

    init {
        viewModelScope.launch {
            repository.loadSaved()
            if (repository.state.value.versions == null) {
                loadFailed.value = !repository.refresh()
            }
            isFirstLoad.value = false
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val hadSaved = repository.state.value.versions != null
            val ok = repository.refresh()
            if (ok) loadFailed.value = false
            else if (hadSaved) messageChannel.trySend(ReleaseNotesMessage.RefreshFailed)
            else loadFailed.value = true
        }
    }
}
