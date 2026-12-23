package com.programmersbox.kmpuiviews.domain.aimodel

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow

sealed interface DownloadState {
    data object WaitingForWifi : DownloadState
    data class Running(val done: Long, val total: Long) : DownloadState

    /** The file is complete and being tested. */
    data object Checking : DownloadState

    /** [DownloadError.Network] tries again by itself. The others stay until the user starts again or dismisses it. */
    data class Failed(val reason: DownloadError) : DownloadState
}

enum class DownloadError {
    NoSpace,
    Network,

    /** The server refuses it, so trying again doesn't help. */
    Unavailable,
    BadFile,
    WontLoad,
}

/** Downloads the models in [ModelCatalog] in the background. */
interface ModelDownloads {
    /** Models with nothing going on are left out. That includes ones whose check ended the app. */
    val state: StateFlow<Map<AiModelId, DownloadState>>

    /** Starts now if it was waiting. Without [allowMetered] it waits for Wi-Fi. */
    fun start(id: AiModelId, allowMetered: Boolean)

    /** Starts a waiting download now, on the terms it was started with. */
    fun retry(id: AiModelId)

    /**
     * Stops and deletes what was downloaded so far. The returned job ends once that is done. Without a download
     * going on, a finished file stays.
     */
    fun cancel(id: AiModelId): Job

    /** Clears a [DownloadState.Failed]. */
    fun dismiss(id: AiModelId)
    fun isMetered(): Boolean
}

/** A download job as the system remembers it, also after a restart. */
data class DownloadJob(
    val status: Status,
    val wifiOnly: Boolean = false,
    /** The last run lost its connection. */
    val retrying: Boolean = false,
    val checking: Boolean = false,
    /** Null until the running job reports it. */
    val done: Long? = null,
    val error: DownloadError? = null,
) {
    enum class Status { Waiting, Running, Failed, Ended }

    /** [onDisk] and [total] are the bytes of the partial and the whole file. */
    fun toState(metered: Boolean, online: Boolean, onDisk: Long, total: Long): DownloadState? = when (status) {
        Status.Waiting -> when {
            wifiOnly && metered -> DownloadState.WaitingForWifi
            retrying || !online -> DownloadState.Failed(DownloadError.Network)
            else -> DownloadState.Running(onDisk, total)
        }

        Status.Running -> if (checking) DownloadState.Checking else DownloadState.Running(done ?: onDisk, total)
        // Network would promise another try.
        Status.Failed -> DownloadState.Failed(error ?: DownloadError.Unavailable)
        Status.Ended -> null
    }
}
