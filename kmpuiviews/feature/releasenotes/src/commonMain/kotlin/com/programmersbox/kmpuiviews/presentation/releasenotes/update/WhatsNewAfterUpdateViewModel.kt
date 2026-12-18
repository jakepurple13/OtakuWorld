package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.presentation.releasenotes.forApp
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ChangelogEntry
import com.programmersbox.kmpuiviews.releasenotes.ChangelogPlatform
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.releasenotes.whatsNewTarget
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WhatsNewState(
    val version: String,
    val groups: List<Pair<ChangeKind, List<ChangelogEntry>>>,
)

/** The short "You're on X" summary: only New and Improved, at most [MAX_ENTRIES] entries. */
class WhatsNewAfterUpdateViewModel(
    private val releaseNotesRepository: ReleaseNotesRepository,
    private val buildInfo: ReleaseNotesBuildInfo,
) : ViewModel() {

    val state: StateFlow<WhatsNewState> = releaseNotesRepository.state
        .map { notes ->
            val target = whatsNewTarget(notes.versions, buildInfo.version)
            val entries = notes.versions.orEmpty()
                .firstOrNull { it.name == target }
                ?.entries
                .orEmpty()
                .forApp(ChangelogApp.fromAppName(buildInfo.appName))
                .filter { it.platform != ChangelogPlatform.Desktop }
            val byKind = entries.distinctBy { it.body.text }.groupBy { it.kind }
            var remaining = MAX_ENTRIES
            WhatsNewState(
                version = buildInfo.version,
                groups = SHOWN_KINDS.mapNotNull { kind ->
                    val shown = byKind[kind].orEmpty().take(remaining)
                    remaining -= shown.size
                    shown.takeIf { it.isNotEmpty() }?.let { kind to it }
                },
            )
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            WhatsNewState(buildInfo.version, emptyList()),
        )

    init {
        viewModelScope.launch { releaseNotesRepository.loadSaved() }
    }

    private companion object {
        const val MAX_ENTRIES = 6
        val SHOWN_KINDS = listOf(ChangeKind.New, ChangeKind.Improved)
    }
}
