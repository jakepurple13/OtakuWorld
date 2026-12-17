package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.programmersbox.kmpuiviews.workers.WorkerIcon

fun WorkerIcon.imageVector(): ImageVector = when (this) {
    WorkerIcon.Update -> Icons.Default.Update
    WorkerIcon.Extension -> Icons.Default.Extension
    WorkerIcon.AppUpdate -> Icons.Default.SystemUpdate
    WorkerIcon.Cleanup -> Icons.Default.CleaningServices
    WorkerIcon.CloudUp -> Icons.Default.CloudUpload
    WorkerIcon.CloudDown -> Icons.Default.CloudDownload
    WorkerIcon.Sync -> Icons.Default.Sync
    WorkerIcon.Download -> Icons.Default.Download
    WorkerIcon.Install -> Icons.Default.InstallMobile
    WorkerIcon.Overview -> Icons.Default.WbSunny
    WorkerIcon.Reminder -> Icons.Default.NotificationsActive
    WorkerIcon.Backup -> Icons.Default.Backup
    WorkerIcon.Restore -> Icons.Default.Restore
    WorkerIcon.ReleaseNotes -> Icons.Default.Description
    WorkerIcon.Generic -> Icons.Default.Work
}

/** Stable per-worker accent shared by the timeline lane and the card's lane bar. */
@Composable
@ReadOnlyComposable
internal fun workerAccent(workerKey: String): Color {
    val scheme = MaterialTheme.colorScheme
    val palette = listOf(scheme.primary, scheme.tertiary, scheme.secondary)
    return palette[(workerKey.hashCode() % palette.size + palette.size) % palette.size]
}
