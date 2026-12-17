package com.programmersbox.kmpuiviews.presentation.releasenotes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ReleaseNotesDetailViewModel(
    private val version: String,
    private val repository: ReleaseNotesRepository,
    private val buildInfo: ReleaseNotesBuildInfo,
) : ViewModel() {

    val detail: StateFlow<VersionDetail?> = repository.state.map { notes ->
        val versions = notes.versions.orEmpty()
        val found = versions.firstOrNull { it.name == version } ?: return@map null
        val entries = found.entries.forApp(ChangelogApp.fromAppName(buildInfo.appName))
        val byKind = entries.groupingBy { it.kind }.eachCount()
        VersionDetail(
            version = found,
            entries = entries,
            tabs = listOf(DetailTab(null, entries.size)) +
                    ChangeKind.entries.filter { it != ChangeKind.Other }.mapNotNull { kind -> byKind[kind]?.let { DetailTab(kind, it) } },
            isInstalled = found.name == installedVersionName(versions, buildInfo.version, buildInfo.isPrerelease),
            counts = kindCounts(entries),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // Covers deep links / process restore where the list screen never loaded the saved copy.
        viewModelScope.launch { repository.loadSaved() }
    }
}
