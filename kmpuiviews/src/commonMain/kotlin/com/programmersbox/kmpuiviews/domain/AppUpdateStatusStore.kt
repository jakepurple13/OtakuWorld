package com.programmersbox.kmpuiviews.domain

import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

/** Last known download/install status per update URL, so the Update screen can show it after a restart of the screen. */
class AppUpdateStatusStore {
    private val _statuses = MutableStateFlow<Map<String, DownloadAndInstallStatus>>(emptyMap())
    val statuses: StateFlow<Map<String, DownloadAndInstallStatus>> = _statuses.asStateFlow()

    fun update(url: String, status: DownloadAndInstallStatus) {
        _statuses.value += url to status
    }

    fun clear(url: String) {
        _statuses.value -= url
    }

    fun statusFor(url: String): Flow<DownloadAndInstallStatus?> = statuses.map { it[url] }
}
