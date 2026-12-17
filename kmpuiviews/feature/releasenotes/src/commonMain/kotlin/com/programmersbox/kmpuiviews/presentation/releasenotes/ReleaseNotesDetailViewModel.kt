package com.programmersbox.kmpuiviews.presentation.releasenotes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DetailState {
    data object Loading : DetailState
    data object NotFound : DetailState
    data class Loaded(val detail: VersionDetail) : DetailState
}

class ReleaseNotesDetailViewModel(
    private val version: String,
    private val repository: ReleaseNotesRepository,
    private val buildInfo: ReleaseNotesBuildInfo,
) : ViewModel() {

    /** False until the first load (saved copy, then a fetch when nothing was saved) has finished. */
    private val settled = MutableStateFlow(false)

    val detail: StateFlow<DetailState> = combine(repository.state, settled) { notes, settled ->
        val versions = notes.versions.orEmpty()
        val found = versions.firstOrNull { it.name == version }
        if (found == null) {
            return@combine if (!settled || notes.isRefreshing) DetailState.Loading else DetailState.NotFound
        }
        val entries = found.entries.forApp(ChangelogApp.fromAppName(buildInfo.appName))
        val byKind = entries.groupingBy { it.kind }.eachCount()
        DetailState.Loaded(
            VersionDetail(
                version = found,
                entries = entries,
                tabs = listOf(DetailTab(null, entries.size)) +
                        ChangeKind.entries.filter { it != ChangeKind.Other }.mapNotNull { kind -> byKind[kind]?.let { DetailTab(kind, it) } },
                isInstalled = found.name == installedVersionName(versions, buildInfo.version, buildInfo.isPrerelease),
                counts = kindCounts(entries),
            )
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailState.Loading)

    init {
        // Covers deep links / process restore where the list screen never loaded the saved copy.
        viewModelScope.launch {
            repository.loadSaved()
            if (repository.state.value.versions == null) repository.refresh()
            settled.value = true
        }
    }

    fun retry() {
        viewModelScope.launch { repository.refresh() }
    }
}
