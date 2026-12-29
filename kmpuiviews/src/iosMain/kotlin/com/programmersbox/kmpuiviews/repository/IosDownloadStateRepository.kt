package com.programmersbox.kmpuiviews.repository

import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update

/** iOS can't install packages. Each request is listed as failed, so nothing waits for a download that never comes. */
class IosDownloadStateRepository : DownloadStateInterface {
    private val state = MutableStateFlow<List<DownloadAndInstallState>>(emptyList())

    override val downloadList: Flow<List<DownloadAndInstallState>> get() = state

    override fun cancelDownload(id: String) = state.update { list -> list.filterNot { it.id == id } }

    override fun install(url: String): Flow<DownloadAndInstallStatus> = flowOf(unavailable)

    override fun downloadAndInstall(url: String) = fail(url)

    override fun downloadThenInstall(url: String) = fail(url)

    private fun fail(url: String) = state.update { list ->
        val name = url.substringBefore('?').trimEnd('/').substringAfterLast('/')
        list.filterNot { it.id == url } + DownloadAndInstallState(url = url, name = name, id = url, status = unavailable)
    }

    private companion object {
        val unavailable = DownloadAndInstallStatus.Error(
            InstallErrorReason.INCOMPATIBLE,
            "iOS can't install extension packages",
        )
    }
}
