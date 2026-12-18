package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.domain.AppUpdateStatusStore
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateViewModel(
    startDownload: Boolean,
    private val repository: AppUpdateRepository,
    private val releaseNotesRepository: ReleaseNotesRepository,
    private val statusStore: AppUpdateStatusStore,
    private val downloads: DownloadStateInterface,
    private val genericInfo: KmpGenericInfo,
    private val buildInfo: ReleaseNotesBuildInfo,
) : ViewModel() {

    private val userCancelled = MutableStateFlow(false)
    private val sizes = MutableStateFlow<Map<String, Long?>>(emptyMap())

    private fun AppUpdate.AppUpdates.url() = downloadUrl(genericInfo.apkString)

    private val statusForOffer = repository.offered.flatMapLatest { offer ->
        if (offer == null) flowOf(null) else statusStore.statusFor(offer.url())
    }

    private val core = combine(
        repository.offered,
        statusForOffer,
        userCancelled,
        sizes,
    ) { offer, status, cancelled, sizeMap ->
        val url = offer?.url()
        Core(
            offer = offer,
            phase = phaseFor(
                status = status,
                hasFile = url != null && downloads.hasDownloadedFile(url),
                upToDate = offer == null,
                userCancelled = cancelled,
            ),
            sizeBytes = url?.let { sizeMap[it] },
        )
    }

    val state: StateFlow<AppUpdateUiState> = combine(
        core,
        repository.isChecking,
        repository.lastCheckedMillis,
        repository.skippedVersion,
        releaseNotesRepository.state,
    ) { core, checking, lastChecked, skippedVersion, notes ->
        val offeredVersion = core.offer?.updateRealVersion
        val updateNotes = offeredVersion?.let {
            updateNotes(notes.versions, buildInfo.version, it, ChangelogApp.fromAppName(buildInfo.appName))
        }.orEmpty()
        AppUpdateUiState(
            installedVersion = buildInfo.version,
            offeredVersion = offeredVersion,
            releaseDate = updateNotes.firstOrNull { it.name == offeredVersion?.substringBefore('-') }?.date,
            sizeBytes = core.sizeBytes,
            isChecking = checking,
            lastCheckedMillis = lastChecked,
            skipped = offeredVersion != null && offeredVersion == skippedVersion,
            notes = updateNotes,
            notesAvailable = updateNotes.isNotEmpty(),
            phase = core.phase,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        AppUpdateUiState(
            installedVersion = buildInfo.version,
            offeredVersion = null,
            releaseDate = null,
            sizeBytes = null,
            isChecking = false,
            lastCheckedMillis = null,
            skipped = false,
            notes = emptyList(),
            notesAvailable = false,
            phase = UpdatePhase.UpToDate,
        ),
    )

    init {
        viewModelScope.launch {
            releaseNotesRepository.loadSaved()
            if (repository.offered.value == null) repository.check()
        }
        viewModelScope.launch {
            repository.offered
                .filterNotNull()
                .map { it.url() }
                .distinctUntilChanged()
                .collect { url ->
                    if (url !in sizes.value) {
                        val size = repository.apkSize(url)
                        sizes.update { it + (url to size) }
                    }
                }
        }
        if (startDownload) {
            viewModelScope.launch {
                repository.offered.filterNotNull().first()
                download()
            }
        }
    }

    private fun current(): Pair<String, String>? {
        val offer = repository.offered.value ?: return null
        return offer.url() to offer.updateRealVersion.orEmpty()
    }

    fun download() {
        val (url, version) = current() ?: return
        userCancelled.value = false
        downloads.downloadAndInstallAppUpdate(url, version)
    }

    fun cancelDownload() {
        val (url, _) = current() ?: return
        userCancelled.value = true
        downloads.cancelAppUpdate(url)
    }

    fun install() {
        val (url, version) = current() ?: return
        downloads.installAppUpdate(url, version)
    }

    fun check() {
        viewModelScope.launch { repository.check() }
    }

    fun skip() {
        val version = repository.offered.value?.updateRealVersion ?: return
        viewModelScope.launch { repository.skip(version) }
    }

    fun undoSkip() {
        viewModelScope.launch { repository.undoSkip() }
    }

    fun remindLater() {
        viewModelScope.launch { repository.snooze() }
    }

    private data class Core(
        val offer: AppUpdate.AppUpdates?,
        val phase: UpdatePhase,
        val sizeBytes: Long?,
    )
}
