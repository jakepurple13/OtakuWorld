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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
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

    /** An offer without a version can't be installed or described, so it counts as no offer. */
    private val offered = repository.offered.map { offer -> offer?.takeIf { !it.updateRealVersion.isNullOrBlank() } }

    private val statusForOffer = offered.flatMapLatest { offer ->
        if (offer == null) flowOf(null) else statusStore.statusFor(offer.url())
    }

    private val core = combine(
        offered,
        statusForOffer,
        userCancelled,
        sizes,
        combine(
            repository.isChecking,
            repository.lastCheckedMillis,
            repository.lastCheckFailed,
        ) { checking, last, failed -> CheckInfo(checking || (last == null && !failed), failed) },
    ) { offer, status, cancelled, sizeMap, check ->
        val url = offer?.url()
        Core(
            offer = offer,
            phase = phaseFor(
                status = status,
                hasFile = url != null && downloads.hasDownloadedFile(url),
                upToDate = offer == null,
                userCancelled = cancelled,
                checking = check.checking,
                checkFailed = check.failed,
            ),
            sizeBytes = url?.let { sizeMap[it] },
        )
    }.flowOn(Dispatchers.IO) // hasDownloadedFile touches the disk

    val state: StateFlow<AppUpdateUiState> = combine(
        core,
        repository.isChecking,
        repository.lastCheckedMillis,
        repository.skippedVersion,
        releaseNotesRepository.state,
    ) { core, checking, lastChecked, skippedVersion, notes ->
        val offeredVersion = core.offer?.updateRealVersion
        val notesForUpdate = offeredVersion?.let {
            updateNotes(notes.versions, buildInfo.version, it, ChangelogApp.fromAppName(buildInfo.appName))
        }.orEmpty()
        AppUpdateUiState(
            installedVersion = buildInfo.version,
            offeredVersion = offeredVersion,
            releaseDate = notesForUpdate.firstOrNull { it.name == offeredVersion?.substringBefore('-') }?.date,
            sizeBytes = core.sizeBytes,
            isChecking = checking,
            lastCheckedMillis = lastChecked,
            skipped = offeredVersion != null && offeredVersion == skippedVersion,
            notes = notesForUpdate,
            notesAvailable = notesForUpdate.isNotEmpty(),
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
            phase = UpdatePhase.Checking,
        ),
    )

    init {
        viewModelScope.launch {
            releaseNotesRepository.loadSaved()
            if (offered.first() == null) repository.check()
            // The saved notes can predate the release on offer: fetch them again so its notes show.
            val offeredVersion = offered.first()?.updateRealVersion
            val savedNames = releaseNotesRepository.state.value.versions.orEmpty().map { it.name }
            if (offeredVersion != null && offeredVersion !in savedNames) releaseNotesRepository.refresh()
        }
        viewModelScope.launch {
            offered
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
                offered.filterNotNull().first()
                download()
            }
        }
    }

    private fun current(): Pair<String, String>? {
        val offer = repository.offered.value ?: return null
        val version = offer.updateRealVersion?.takeIf { it.isNotBlank() } ?: return null
        return offer.url() to version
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
        val (_, version) = current() ?: return
        viewModelScope.launch { repository.skip(version) }
    }

    fun undoSkip() {
        viewModelScope.launch { repository.undoSkip() }
    }

    fun remindLater() {
        viewModelScope.launch { repository.snooze() }
    }

    private data class CheckInfo(val checking: Boolean, val failed: Boolean)

    private data class Core(
        val offer: AppUpdate.AppUpdates?,
        val phase: UpdatePhase,
        val sizeBytes: Long?,
    )
}
