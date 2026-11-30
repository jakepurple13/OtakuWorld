package com.programmersbox.kmpuiviews.updates

import dev.nucleusframework.updater.UpdateInfo
import dev.nucleusframework.updater.UpdateLevel
import dev.nucleusframework.updater.UpdateResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

fun UpdateLevel.displayName(): String = when (this) {
    UpdateLevel.MAJOR -> "Major"
    UpdateLevel.MINOR -> "Minor"
    UpdateLevel.PATCH -> "Patch"
    UpdateLevel.PRE_RELEASE -> "Nightly"
}

sealed interface DesktopUpdateState {
    data object Idle : DesktopUpdateState
    data object Checking : DesktopUpdateState
    data object UpToDate : DesktopUpdateState
    data class Available(val version: String, val level: UpdateLevel) : DesktopUpdateState
    data class Downloading(val version: String, val percent: Float, val bytes: Long, val total: Long) :
        DesktopUpdateState

    data class Ready(val version: String) : DesktopUpdateState
    data class Error(val message: String) : DesktopUpdateState
    data object Unsupported : DesktopUpdateState
}

class DesktopUpdater(
    private val engine: UpdaterEngine,
    private val prefs: UpdatePrefs,
    private val scope: CoroutineScope,
    private val checkInterval: Duration = 6.hours,
) {
    private val _state = MutableStateFlow<DesktopUpdateState>(
        if (engine.isSupported()) DesktopUpdateState.Idle else DesktopUpdateState.Unsupported
    )
    val state: StateFlow<DesktopUpdateState> = _state.asStateFlow()

    private val _showLaunchDialog = MutableStateFlow(false)
    val showLaunchDialog: StateFlow<Boolean> = _showLaunchDialog.asStateFlow()

    private val _backgroundReady = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Emits the version once a background download is ready to install. */
    val backgroundReady: SharedFlow<String> = _backgroundReady

    val currentVersion: String get() = engine.currentVersion
    val track: UpdateTrack get() = engine.track

    private var pendingInfo: UpdateInfo? = null
    private var pendingLevel: UpdateLevel = UpdateLevel.PATCH
    private var downloadedFile: File? = null
    private var downloadJob: Job? = null
    private var downloadFromDialog = false

    suspend fun checkOnLaunch() {
        if (!canCheck()) return
        if (!prefs.checkOnLaunch()) return
        runCheck(fromLaunch = true, background = prefs.downloadInBackground())
    }

    /** Bumped by [checkNow] so the periodic count starts over. */
    private val timerReset = MutableStateFlow(0)

    private var timerJob: Job? = null

    /**
     * Checks every [checkInterval] while background downloads are on. Runs until the returned job is cancelled.
     * Calling again while it runs returns the same job, so a recomposed window can't start a second timer.
     */
    fun startBackgroundChecks(): Job = timerJob?.takeIf { it.isActive } ?: scope.launch {
        timerReset.collectLatest {
            while (true) {
                delay(checkInterval)
                if (canCheck() && prefs.checkOnLaunch() && prefs.downloadInBackground()) {
                    runCheck(fromLaunch = false, background = true)
                }
            }
        }
    }.also { timerJob = it }

    fun checkNow() {
        if (!canCheck()) return
        timerReset.update { it + 1 }
        _showLaunchDialog.value = false
        downloadFromDialog = false
        _state.value = DesktopUpdateState.Checking
        scope.launch { runCheck(fromLaunch = false, background = false) }
    }

    private fun canCheck() = when (_state.value) {
        DesktopUpdateState.Unsupported,
        DesktopUpdateState.Checking,
        is DesktopUpdateState.Downloading,
        is DesktopUpdateState.Ready -> false

        else -> true
    }

    private suspend fun runCheck(fromLaunch: Boolean, background: Boolean) {
        _state.value = DesktopUpdateState.Checking
        val result = try {
            engine.check()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = DesktopUpdateState.Error(e.message ?: NETWORK_MESSAGE)
            return
        }
        when (result) {
            is UpdateResult.Available -> {
                pendingInfo = result.info
                pendingLevel = result.level
                _state.value = DesktopUpdateState.Available(result.info.version, result.level)
                val skipped = result.info.version == prefs.skippedVersion()
                when {
                    skipped -> Unit
                    background -> startDownload(background = true)
                    fromLaunch -> _showLaunchDialog.value = true
                }
            }

            UpdateResult.NotAvailable -> _state.value = DesktopUpdateState.UpToDate
            is UpdateResult.Error -> {
                val causes = generateSequence<Throwable>(result.exception) { it.cause }
                _state.value = if (causes.any { it is NoSuchElementException }) {
                    // No release carries this app's update file yet (e.g. stable build before any stable desktop release).
                    DesktopUpdateState.UpToDate
                } else {
                    DesktopUpdateState.Error(causes.last().message?.takeIf { it.isNotBlank() } ?: NETWORK_MESSAGE)
                }
            }
        }
    }

    fun download() = startDownload(background = false)

    private fun startDownload(background: Boolean) {
        val info = pendingInfo ?: return
        if (_state.value !is DesktopUpdateState.Available) return
        downloadFromDialog = !background && _showLaunchDialog.value
        _state.value = DesktopUpdateState.Downloading(info.version, 0f, 0, 0)
        downloadJob = scope.launch {
            try {
                engine.download(info).collect { progress ->
                    val file = progress.file
                    if (file != null) {
                        downloadedFile = file
                        _state.value = DesktopUpdateState.Ready(info.version)
                        if (downloadFromDialog) _showLaunchDialog.value = true
                        if (background) _backgroundReady.emit(info.version)
                    } else {
                        _state.value = DesktopUpdateState.Downloading(
                            info.version,
                            progress.percent.toFloat(),
                            progress.bytesDownloaded,
                            progress.totalBytes,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = DesktopUpdateState.Error(e.message ?: NETWORK_MESSAGE)
            }
        }
    }

    fun cancelDownload() {
        val info = pendingInfo ?: return
        if (_state.value !is DesktopUpdateState.Downloading) return
        downloadJob?.cancel()
        downloadJob = null
        downloadFromDialog = false
        _state.value = DesktopUpdateState.Available(info.version, pendingLevel)
    }

    fun restart() {
        val file = downloadedFile ?: return
        try {
            engine.installAndRestart(file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = DesktopUpdateState.Error(INSTALL_MESSAGE)
        }
    }

    fun skipThisVersion() {
        val version = pendingInfo?.version ?: return
        _showLaunchDialog.value = false
        scope.launch { prefs.setSkippedVersion(version) }
    }

    /** Opens the update dialog for the current state (used by the toolbar chip and the Ready banner). */
    fun showDialog() {
        _showLaunchDialog.value = true
    }

    fun dismissLaunchDialog() {
        _showLaunchDialog.value = false
    }

    fun consumeJustUpdated(): String? = engine.consumeUpdateEvent()?.newVersion

    fun releasePageUrl(): String = engine.foundReleasePage ?: when (engine.track) {
        UpdateTrack.Stable -> "https://github.com/jakepurple13/OtakuWorld/releases/latest"
        UpdateTrack.Nightly -> "https://github.com/jakepurple13/OtakuWorld/releases"
    }

    private companion object {
        const val INSTALL_MESSAGE =
            "Couldn’t install the update. Use Download from GitHub to install it yourself."
        const val NETWORK_MESSAGE = "Couldn’t reach GitHub. Check your connection and retry."
    }
}
