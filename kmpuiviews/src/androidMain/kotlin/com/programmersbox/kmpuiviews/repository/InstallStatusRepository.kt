package com.programmersbox.kmpuiviews.repository

import android.content.Intent
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import java.io.File

class InstallStatusRepository {
    private val statuses = MutableStateFlow<Map<Int, DownloadAndInstallStatus>>(emptyMap())
    private val tempFiles = mutableMapOf<Int, File>()

    /** Android's pages that ask whether to install, until they are answered. */
    private val prompts = mutableMapOf<Int, Intent>()

    fun flowFor(sessionId: Int): Flow<DownloadAndInstallStatus> =
        statuses.mapNotNull { it[sessionId] }.distinctUntilChanged()

    fun update(sessionId: Int, status: DownloadAndInstallStatus) {
        statuses.update { it + (sessionId to status) }
    }

    @Synchronized
    fun registerTempFile(sessionId: Int, file: File) {
        tempFiles[sessionId] = file
    }

    @Synchronized
    fun tempFile(sessionId: Int): File? = tempFiles[sessionId]

    @Synchronized
    fun consumeTempFile(sessionId: Int): File? = tempFiles.remove(sessionId)

    @Synchronized
    fun registerPrompt(sessionId: Int, prompt: Intent) {
        prompts[sessionId] = prompt
    }

    /** The one for the install of a file with the name [fileName], if it still waits for an answer. */
    @Synchronized
    fun prompt(fileName: String): Intent? = tempFiles.entries.firstOrNull { it.value.name == fileName && it.key in prompts }
        ?.let { prompts[it.key] }

    @Synchronized
    fun clear(sessionId: Int) {
        prompts -= sessionId
        statuses.update { it - sessionId }
    }
}
